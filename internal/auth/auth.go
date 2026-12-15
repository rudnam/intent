// Package auth signs people in with Google and keeps their sessions.
//
// The web app gets a session cookie. The Android app is a native app, so it
// signs in through the phone's browser, like OAuth for native apps (RFC 8252,
// RFC 7636): it keeps a random secret and opens /api/auth/google with the
// secret's hash (app_challenge). When Google sends the browser back, the
// server redirects it to <scheme>://auth?code=…, which Android hands to the
// app, and the app trades the code and its secret for a bearer token at
// /api/auth/app-token. A code another app intercepts is useless without the
// secret.
//
// Google's sign-in is the authorization code flow with PKCE, asking only for
// "openid email". The ID token comes straight from Google's token endpoint
// over TLS in exchange for the client secret, so, as OpenID Connect allows,
// its claims are trusted without checking its signature.
package auth

import (
	"context"
	"crypto/rand"
	"crypto/sha256"
	"crypto/subtle"
	"database/sql"
	"encoding/base64"
	"encoding/json"
	"errors"
	"fmt"
	"log/slog"
	"net/http"
	"net/url"
	"slices"
	"strings"
	"time"

	"github.com/rudnam/morning/internal/db"
	"github.com/rudnam/morning/internal/httpx"
)

type Config struct {
	// PublicOrigin is the site's address, e.g. https://intent.rudnam.com.
	PublicOrigin string
	ClientID     string
	ClientSecret string
	// AllowedEmails, when not empty, are the only Google accounts that may
	// sign in.
	AllowedEmails []string
	// AppScheme is the Android app's URL scheme, e.g. com.rudnam.morning.
	AppScheme string
	// DevEmail, set only for local development and tests, turns on
	// POST /api/auth/dev, which signs in as that address without Google.
	DevEmail string
	// AuthURL and TokenURL default to Google's; tests point them at a fake.
	AuthURL, TokenURL string
}

const (
	sessionCookie = "intent_session"
	googleCookie  = "intent_google"
	webSessionTTL = 180 * 24 * time.Hour
	appSessionTTL = 365 * 24 * time.Hour
	appCodeTTL    = 5 * time.Minute
)

type Handler struct {
	cfg  Config
	db   *sql.DB
	http *http.Client
}

func New(d *sql.DB, cfg Config) *Handler {
	if cfg.AuthURL == "" {
		cfg.AuthURL = "https://accounts.google.com/o/oauth2/v2/auth"
	}
	if cfg.TokenURL == "" {
		cfg.TokenURL = "https://oauth2.googleapis.com/token"
	}
	return &Handler{cfg: cfg, db: d, http: &http.Client{Timeout: 10 * time.Second}}
}

func (h *Handler) Register(mux *http.ServeMux) {
	mux.HandleFunc("GET /api/auth/google", h.googleStart)
	mux.HandleFunc("GET /api/auth/google/callback", h.googleCallback)
	mux.Handle("POST /api/auth/app-token", httpx.Handle(h.appToken))
	mux.Handle("POST /api/auth/signout", httpx.Handle(h.signOut))
	mux.Handle("GET /api/me", h.RequireUser(httpx.Handle(h.me)))
	if h.cfg.DevEmail != "" {
		mux.Handle("POST /api/auth/dev", httpx.Handle(h.devSignIn))
	}
}

// ---------- Who is asking ----------

type ctxKey struct{}

// User is the signed-in person.
type User struct {
	ID    int64  `json:"-"`
	Email string `json:"email"`
}

// UserFrom returns the user RequireUser found.
func UserFrom(ctx context.Context) User { return ctx.Value(ctxKey{}).(User) }

// WithUser is for other packages that find the user their own way (MCP).
func WithUser(ctx context.Context, u User) context.Context {
	return context.WithValue(ctx, ctxKey{}, u)
}

// RequireUser lets through requests with a session, from a cookie or as a
// bearer token. A cookie request that changes something must come from this
// site's own pages (the Origin header), so other sites can't forge one.
func (h *Handler) RequireUser(next http.Handler) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		token, bearer := strings.CutPrefix(r.Header.Get("Authorization"), "Bearer ")
		if !bearer {
			c, err := r.Cookie(sessionCookie)
			if err != nil {
				httpx.WriteError(w, http.StatusUnauthorized, "sign in first")
				return
			}
			token = c.Value
			if r.Method != http.MethodGet && r.Method != http.MethodHead && !h.sameOrigin(r) {
				httpx.WriteError(w, http.StatusForbidden, "cross-site request refused")
				return
			}
		}
		var u User
		err := h.db.QueryRowContext(r.Context(),
			`SELECT u.id, u.email FROM sessions s JOIN users u ON u.id = s.user_id
			 WHERE s.token_hash = ? AND s.expires_at > ?`, hash(token), db.Time(time.Now())).Scan(&u.ID, &u.Email)
		if errors.Is(err, sql.ErrNoRows) {
			httpx.WriteError(w, http.StatusUnauthorized, "sign in first")
			return
		}
		if err != nil {
			slog.ErrorContext(r.Context(), "session lookup", "err", err)
			httpx.WriteError(w, http.StatusInternalServerError, "something went wrong")
			return
		}
		next.ServeHTTP(w, r.WithContext(WithUser(r.Context(), u)))
	})
}

func (h *Handler) sameOrigin(r *http.Request) bool {
	o := r.Header.Get("Origin")
	return o != "" && o == h.cfg.PublicOrigin
}

func (h *Handler) me(w http.ResponseWriter, r *http.Request) error {
	httpx.WriteJSON(w, http.StatusOK, UserFrom(r.Context()))
	return nil
}

func (h *Handler) signOut(w http.ResponseWriter, r *http.Request) error {
	token, bearer := strings.CutPrefix(r.Header.Get("Authorization"), "Bearer ")
	if !bearer {
		if c, err := r.Cookie(sessionCookie); err == nil {
			token = c.Value
		}
		h.setSessionCookie(w, "", -1)
	}
	if token != "" {
		if _, err := h.db.ExecContext(r.Context(), `DELETE FROM sessions WHERE token_hash = ?`, hash(token)); err != nil {
			return err
		}
	}
	w.WriteHeader(http.StatusNoContent)
	return nil
}

// ---------- Google ----------

func (h *Handler) secure() bool { return strings.HasPrefix(h.cfg.PublicOrigin, "https://") }

func (h *Handler) redirectURL() string { return h.cfg.PublicOrigin + "/api/auth/google/callback" }

// googleStart sends the browser to Google, remembering in a short-lived
// cookie what the callback needs to check the answer is for us.
func (h *Handler) googleStart(w http.ResponseWriter, r *http.Request) {
	if h.cfg.ClientID == "" {
		httpx.WriteError(w, http.StatusServiceUnavailable, "Google sign-in isn't set up on this server")
		return
	}
	state, nonce, verifier := random(), random(), random()
	app := r.URL.Query().Get("app_challenge")
	if app != "" && challenge(app) == nil {
		httpx.WriteError(w, http.StatusBadRequest, "bad app_challenge")
		return
	}
	http.SetCookie(w, &http.Cookie{
		Name: googleCookie, Value: state + "." + nonce + "." + verifier + "." + app,
		Path: "/api/auth/google", MaxAge: 600, HttpOnly: true, Secure: h.secure(),
		SameSite: http.SameSiteLaxMode, // sent on the redirect back from Google
	})
	sum := sha256.Sum256([]byte(verifier))
	q := url.Values{
		"client_id":             {h.cfg.ClientID},
		"redirect_uri":          {h.redirectURL()},
		"response_type":         {"code"},
		"scope":                 {"openid email"},
		"state":                 {state},
		"nonce":                 {nonce},
		"code_challenge":        {base64.RawURLEncoding.EncodeToString(sum[:])},
		"code_challenge_method": {"S256"},
		"prompt":                {"select_account"},
	}
	http.Redirect(w, r, h.cfg.AuthURL+"?"+q.Encode(), http.StatusFound)
}

// googleCallback finishes the sign-in and sends the browser back to the web
// app, or to the Android app with a code. On failure the address carries
// signin_error=<reason>; the page knows the wording.
func (h *Handler) googleCallback(w http.ResponseWriter, r *http.Request) {
	c, cookieErr := r.Cookie(googleCookie)
	http.SetCookie(w, &http.Cookie{Name: googleCookie, Path: "/api/auth/google", MaxAge: -1, HttpOnly: true, Secure: h.secure(), SameSite: http.SameSiteLaxMode})
	var parts []string
	if cookieErr == nil {
		parts = strings.Split(c.Value, ".")
	}
	var app []byte
	if len(parts) == 4 && parts[3] != "" {
		app = challenge(parts[3])
	}
	back := func(reason, code string) {
		if app != nil {
			q := url.Values{"code": {code}}
			if reason != "" {
				q = url.Values{"signin_error": {reason}}
			}
			http.Redirect(w, r, h.cfg.AppScheme+"://auth?"+q.Encode(), http.StatusFound)
			return
		}
		target := "/app/"
		if reason != "" {
			target += "?signin_error=" + reason
		}
		http.Redirect(w, r, target, http.StatusFound)
	}
	q := r.URL.Query()
	if len(parts) != 4 || subtle.ConstantTimeCompare([]byte(parts[0]), []byte(q.Get("state"))) != 1 {
		back("expired", "")
		return
	}
	if q.Get("error") != "" || q.Get("code") == "" {
		back("cancelled", "")
		return
	}
	sub, email, err := h.exchange(r.Context(), q.Get("code"), parts[2], parts[1])
	if err != nil {
		slog.ErrorContext(r.Context(), "google sign-in", "err", err)
		back("failed", "")
		return
	}
	if len(h.cfg.AllowedEmails) > 0 && !slices.Contains(h.cfg.AllowedEmails, strings.ToLower(email)) {
		back("not_allowed", "")
		return
	}
	userID, err := h.upsertUser(r.Context(), sub, email)
	if err != nil {
		slog.ErrorContext(r.Context(), "google sign-in", "err", err)
		back("failed", "")
		return
	}
	if app != nil {
		code := random()
		_, err := h.db.ExecContext(r.Context(),
			`INSERT INTO app_codes (code_hash, user_id, challenge, expires_at) VALUES (?, ?, ?, ?)`,
			hash(code), userID, app, db.Time(time.Now().Add(appCodeTTL)))
		if err != nil {
			slog.ErrorContext(r.Context(), "app code", "err", err)
			back("failed", "")
			return
		}
		back("", code)
		return
	}
	token, err := h.newSession(r.Context(), userID, webSessionTTL)
	if err != nil {
		slog.ErrorContext(r.Context(), "session", "err", err)
		back("failed", "")
		return
	}
	h.setSessionCookie(w, token, int(webSessionTTL.Seconds()))
	back("", "")
}

// exchange trades Google's code for its ID token and reads who signed in.
func (h *Handler) exchange(ctx context.Context, code, verifier, nonce string) (sub, email string, err error) {
	form := url.Values{
		"code":          {code},
		"client_id":     {h.cfg.ClientID},
		"client_secret": {h.cfg.ClientSecret},
		"redirect_uri":  {h.redirectURL()},
		"grant_type":    {"authorization_code"},
		"code_verifier": {verifier},
	}
	req, err := http.NewRequestWithContext(ctx, http.MethodPost, h.cfg.TokenURL, strings.NewReader(form.Encode()))
	if err != nil {
		return "", "", err
	}
	req.Header.Set("Content-Type", "application/x-www-form-urlencoded")
	res, err := h.http.Do(req)
	if err != nil {
		return "", "", err
	}
	defer res.Body.Close()
	if res.StatusCode != http.StatusOK {
		return "", "", fmt.Errorf("token endpoint: %s", res.Status)
	}
	var tok struct {
		IDToken string `json:"id_token"`
	}
	if err := json.NewDecoder(res.Body).Decode(&tok); err != nil {
		return "", "", err
	}
	segs := strings.Split(tok.IDToken, ".")
	if len(segs) != 3 {
		return "", "", errors.New("malformed id_token")
	}
	payload, err := base64.RawURLEncoding.DecodeString(segs[1])
	if err != nil {
		return "", "", err
	}
	var claims struct {
		Iss, Aud, Sub, Email, Nonce string
		EmailVerified               bool  `json:"email_verified"`
		Exp                         int64 `json:"exp"`
	}
	if err := json.Unmarshal(payload, &claims); err != nil {
		return "", "", err
	}
	switch {
	case claims.Iss != "https://accounts.google.com" && claims.Iss != "accounts.google.com":
		return "", "", fmt.Errorf("issuer %q", claims.Iss)
	case claims.Aud != h.cfg.ClientID:
		return "", "", errors.New("id_token for another client")
	case claims.Nonce != nonce:
		return "", "", errors.New("nonce mismatch")
	case time.Unix(claims.Exp, 0).Before(time.Now()):
		return "", "", errors.New("id_token expired")
	case !claims.EmailVerified || claims.Sub == "":
		return "", "", errors.New("email not verified")
	}
	return claims.Sub, claims.Email, nil
}

func (h *Handler) upsertUser(ctx context.Context, sub, email string) (int64, error) {
	var id int64
	err := h.db.QueryRowContext(ctx,
		`INSERT INTO users (google_sub, email, created_at) VALUES (?, ?, ?)
		 ON CONFLICT (google_sub) DO UPDATE SET email = excluded.email RETURNING id`,
		sub, email, db.Time(time.Now())).Scan(&id)
	return id, err
}

// appToken trades a code from Google sign-in and the secret behind its
// challenge for a session token. A wrong secret still uses the code up.
func (h *Handler) appToken(w http.ResponseWriter, r *http.Request) error {
	var in struct {
		Code     string `json:"code"`
		Verifier string `json:"verifier"`
	}
	if err := httpx.ReadJSON(w, r, &in); err != nil {
		return err
	}
	var userID int64
	var want []byte
	err := h.db.QueryRowContext(r.Context(),
		`DELETE FROM app_codes WHERE code_hash = ? AND expires_at > ? RETURNING user_id, challenge`,
		hash(in.Code), db.Time(time.Now())).Scan(&userID, &want)
	sum := sha256.Sum256([]byte(in.Verifier))
	if errors.Is(err, sql.ErrNoRows) || err == nil && subtle.ConstantTimeCompare(sum[:], want) != 1 {
		return httpx.Errorf(http.StatusBadRequest, "that sign-in took too long; try again")
	}
	if err != nil {
		return err
	}
	token, err := h.newSession(r.Context(), userID, appSessionTTL)
	if err != nil {
		return err
	}
	var email string
	if err := h.db.QueryRowContext(r.Context(), `SELECT email FROM users WHERE id = ?`, userID).Scan(&email); err != nil {
		return err
	}
	httpx.WriteJSON(w, http.StatusOK, map[string]string{"token": token, "email": email})
	return nil
}

// devSignIn signs in as cfg.DevEmail, for local development and tests only.
func (h *Handler) devSignIn(w http.ResponseWriter, r *http.Request) error {
	id, err := h.upsertUser(r.Context(), "dev:"+h.cfg.DevEmail, h.cfg.DevEmail)
	if err != nil {
		return err
	}
	token, err := h.newSession(r.Context(), id, webSessionTTL)
	if err != nil {
		return err
	}
	h.setSessionCookie(w, token, int(webSessionTTL.Seconds()))
	httpx.WriteJSON(w, http.StatusOK, map[string]string{"token": token, "email": h.cfg.DevEmail})
	return nil
}

// ---------- Sessions ----------

func (h *Handler) newSession(ctx context.Context, userID int64, ttl time.Duration) (string, error) {
	token := random()
	now := time.Now()
	if _, err := h.db.ExecContext(ctx, `DELETE FROM sessions WHERE expires_at <= ?`, db.Time(now)); err != nil {
		return "", err
	}
	_, err := h.db.ExecContext(ctx, `INSERT INTO sessions (token_hash, user_id, expires_at) VALUES (?, ?, ?)`,
		hash(token), userID, db.Time(now.Add(ttl)))
	return token, err
}

func (h *Handler) setSessionCookie(w http.ResponseWriter, token string, maxAge int) {
	http.SetCookie(w, &http.Cookie{
		Name: sessionCookie, Value: token, Path: "/", MaxAge: maxAge,
		HttpOnly: true, Secure: h.secure(), SameSite: http.SameSiteLaxMode,
	})
}

// random returns 256 random bits, base64url.
func random() string {
	b := make([]byte, 32)
	rand.Read(b)
	return base64.RawURLEncoding.EncodeToString(b)
}

func hash(s string) []byte {
	h := sha256.Sum256([]byte(s))
	return h[:]
}

// challenge decodes an app's PKCE challenge, or returns nil.
func challenge(s string) []byte {
	b, err := base64.RawURLEncoding.DecodeString(s)
	if err != nil || len(b) != sha256.Size {
		return nil
	}
	return b
}
