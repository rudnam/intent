package mcp

// Sign-in for MCP clients: the OAuth 2.1 flow the MCP specification asks for,
// so a client such as a Claude connector can connect with just the /mcp
// address.
//
//  1. The client calls /mcp without a token and gets a 401 whose
//     WWW-Authenticate header points at the metadata documents below.
//  2. It registers itself at /oauth/register (dynamic client registration)
//     and gets a client ID. Clients are public: PKCE instead of a secret.
//     One that sends a secret anyway (Gemini) is accepted; it isn't checked.
//  3. It sends the person's browser to /oauth/authorize, which checks the
//     request and hands it to the web app's Connect page (/app/connect),
//     where they sign in if needed and allow or deny the client.
//  4. The browser goes back to the client with a one-time code, which the
//     client exchanges at /oauth/token, with its PKCE verifier, for an access
//     token (an hour) and a refresh token (renewed on every use).

import (
	"crypto/sha256"
	"crypto/subtle"
	"encoding/base64"
	"encoding/json"
	"errors"
	"log/slog"
	"net/http"
	"net/url"
	"slices"
	"strings"
	"unicode/utf8"

	"github.com/rudnam/morning/internal/auth"
	"github.com/rudnam/morning/internal/httpx"
)

const resourceMetadataPath = "/.well-known/oauth-protected-resource/mcp"

func (h *Handler) registerOAuth(mux *http.ServeMux, requireUser func(http.Handler) http.Handler) {
	mux.HandleFunc("GET /.well-known/oauth-protected-resource", h.resourceMetadata)
	mux.HandleFunc("GET "+resourceMetadataPath, h.resourceMetadata)
	mux.HandleFunc("GET /.well-known/oauth-authorization-server", h.serverMetadata)
	mux.HandleFunc("POST /oauth/register", h.registerClient)
	mux.HandleFunc("GET /oauth/authorize", h.authorize)
	mux.HandleFunc("POST /oauth/token", h.token)
	mux.Handle("GET /api/mcp/authorize", requireUser(httpx.Handle(h.describe)))
	mux.Handle("POST /api/mcp/authorize", requireUser(httpx.Handle(h.decide)))
}

func publicJSON(w http.ResponseWriter, v any) {
	w.Header().Set("Access-Control-Allow-Origin", "*")
	httpx.WriteJSON(w, http.StatusOK, v)
}

func (h *Handler) resourceMetadata(w http.ResponseWriter, r *http.Request) {
	publicJSON(w, map[string]any{
		"resource":                 h.origin + "/mcp",
		"resource_name":            "Intent",
		"authorization_servers":    []string{h.origin},
		"bearer_methods_supported": []string{"header"},
	})
}

func (h *Handler) serverMetadata(w http.ResponseWriter, r *http.Request) {
	o := h.origin
	publicJSON(w, map[string]any{
		"issuer":                                o,
		"authorization_endpoint":                o + "/oauth/authorize",
		"token_endpoint":                        o + "/oauth/token",
		"registration_endpoint":                 o + "/oauth/register",
		"response_types_supported":              []string{"code"},
		"grant_types_supported":                 []string{"authorization_code", "refresh_token"},
		"code_challenge_methods_supported":      []string{"S256"},
		"token_endpoint_auth_methods_supported": []string{"none", "client_secret_post", "client_secret_basic"},
		"scopes_supported":                      []string{"intent"},
	})
}

func oauthError(w http.ResponseWriter, status int, code, description string) {
	httpx.WriteJSON(w, status, map[string]string{"error": code, "error_description": description})
}

// validRedirectURI accepts https, http on this machine, and an app's own
// scheme in reverse domain form (RFC 8252).
func validRedirectURI(raw string) bool {
	u, err := url.Parse(raw)
	if err != nil || len(raw) > 2000 || u.Fragment != "" || u.User != nil {
		return false
	}
	switch u.Scheme {
	case "https":
		return u.Host != ""
	case "http":
		host := u.Hostname()
		return host == "localhost" || host == "127.0.0.1" || host == "::1"
	case "":
		return false
	}
	return strings.Contains(u.Scheme, ".")
}

func (h *Handler) registerClient(w http.ResponseWriter, r *http.Request) {
	var in struct {
		ClientName   string   `json:"client_name"`
		RedirectURIs []string `json:"redirect_uris"`
	}
	if err := json.NewDecoder(http.MaxBytesReader(w, r.Body, httpx.MaxBody)).Decode(&in); err != nil {
		oauthError(w, http.StatusBadRequest, "invalid_client_metadata", "send the client's metadata as JSON")
		return
	}
	if len(in.RedirectURIs) == 0 || len(in.RedirectURIs) > 10 {
		oauthError(w, http.StatusBadRequest, "invalid_redirect_uri", "give 1 to 10 redirect_uris")
		return
	}
	for _, u := range in.RedirectURIs {
		if !validRedirectURI(u) {
			oauthError(w, http.StatusBadRequest, "invalid_redirect_uri", "redirect URIs must be https, http on localhost, or an app's own scheme")
			return
		}
	}
	name := strings.TrimSpace(in.ClientName)
	if name == "" {
		name = "MCP client"
	}
	if utf8.RuneCountInString(name) > 60 {
		name = string([]rune(name)[:60])
	}
	id, err := h.store.RegisterClient(r.Context(), name, in.RedirectURIs)
	if err != nil {
		slog.ErrorContext(r.Context(), "mcp client registration", "err", err)
		oauthError(w, http.StatusInternalServerError, "server_error", "internal error")
		return
	}
	httpx.WriteJSON(w, http.StatusCreated, map[string]any{
		"client_id":                  id,
		"client_name":                name,
		"redirect_uris":              in.RedirectURIs,
		"grant_types":                []string{"authorization_code", "refresh_token"},
		"response_types":             []string{"code"},
		"token_endpoint_auth_method": "none",
	})
}

var errBadClient = errors.New("unknown client or redirect URI")

const badLink = "This sign-in link isn't valid. Go back to the app you were connecting and try again."

// checkClient finds the client and checks redirectURI is one it registered.
// With one registered, redirectURI may be left out.
func (h *Handler) checkClient(r *http.Request, clientID, redirectURI string) (Client, string, error) {
	c, err := h.store.Client(r.Context(), clientID)
	if errors.Is(err, errNotFound) {
		return c, "", errBadClient
	}
	if err != nil {
		return c, "", err
	}
	if redirectURI == "" && len(c.RedirectURIs) == 1 {
		redirectURI = c.RedirectURIs[0]
	}
	if !slices.Contains(c.RedirectURIs, redirectURI) {
		return c, "", errBadClient
	}
	return c, redirectURI, nil
}

func withParams(redirectURI string, params url.Values) string {
	u, _ := url.Parse(redirectURI)
	q := u.Query()
	for k, v := range params {
		q[k] = v
	}
	u.RawQuery = q.Encode()
	return u.String()
}

func validChallenge(c string) bool {
	b, err := base64.RawURLEncoding.DecodeString(c)
	return err == nil && len(b) == sha256.Size
}

// authorize checks the client's request and hands it to the Connect page.
func (h *Handler) authorize(w http.ResponseWriter, r *http.Request) {
	q := r.URL.Query()
	_, redirectURI, err := h.checkClient(r, q.Get("client_id"), q.Get("redirect_uri"))
	if errors.Is(err, errBadClient) {
		http.Error(w, badLink, http.StatusBadRequest)
		return
	}
	if err != nil {
		slog.ErrorContext(r.Context(), "mcp authorize", "err", err)
		http.Error(w, "internal error", http.StatusInternalServerError)
		return
	}
	fail := func(code, description string) {
		p := url.Values{"error": {code}, "error_description": {description}}
		if s := q.Get("state"); s != "" {
			p.Set("state", s)
		}
		http.Redirect(w, r, withParams(redirectURI, p), http.StatusFound)
	}
	if q.Get("response_type") != "code" {
		fail("unsupported_response_type", "only response_type=code is supported")
		return
	}
	if q.Get("code_challenge_method") != "S256" || !validChallenge(q.Get("code_challenge")) {
		fail("invalid_request", "PKCE with code_challenge_method=S256 is required")
		return
	}
	next := url.Values{"client_id": {q.Get("client_id")}, "redirect_uri": {redirectURI}, "code_challenge": {q.Get("code_challenge")}}
	if s := q.Get("state"); s != "" {
		next.Set("state", s)
	}
	http.Redirect(w, r, "/app/connect?"+next.Encode(), http.StatusFound)
}

// describe tells the Connect page which app is asking.
func (h *Handler) describe(w http.ResponseWriter, r *http.Request) error {
	q := r.URL.Query()
	c, redirectURI, err := h.checkClient(r, q.Get("client_id"), q.Get("redirect_uri"))
	if errors.Is(err, errBadClient) {
		return httpx.Errorf(http.StatusBadRequest, badLink)
	}
	if err != nil {
		return err
	}
	u, _ := url.Parse(redirectURI)
	back := u.Host
	if back == "" {
		back = u.Scheme
	}
	httpx.WriteJSON(w, http.StatusOK, map[string]string{"client_name": c.Name, "redirect_host": back})
	return nil
}

// decide records the person's answer and says where to send the browser.
func (h *Handler) decide(w http.ResponseWriter, r *http.Request) error {
	var in struct {
		ClientID      string `json:"client_id"`
		RedirectURI   string `json:"redirect_uri"`
		CodeChallenge string `json:"code_challenge"`
		State         string `json:"state"`
		Allow         bool   `json:"allow"`
	}
	if err := httpx.ReadJSON(w, r, &in); err != nil {
		return err
	}
	c, redirectURI, err := h.checkClient(r, in.ClientID, in.RedirectURI)
	if errors.Is(err, errBadClient) {
		return httpx.Errorf(http.StatusBadRequest, badLink)
	}
	if err != nil {
		return err
	}
	p := url.Values{}
	if in.State != "" {
		p.Set("state", in.State)
	}
	if !in.Allow {
		p.Set("error", "access_denied")
		p.Set("error_description", "the user denied access")
	} else {
		if !validChallenge(in.CodeChallenge) {
			return httpx.Errorf(http.StatusBadRequest, badLink)
		}
		code, err := h.store.CreateCode(r.Context(), auth.UserFrom(r.Context()).ID, c.ID, redirectURI, in.CodeChallenge)
		if err != nil {
			return err
		}
		p.Set("code", code)
		p.Set("iss", h.origin)
	}
	httpx.WriteJSON(w, http.StatusOK, map[string]string{"redirect_to": withParams(redirectURI, p)})
	return nil
}

func (h *Handler) token(w http.ResponseWriter, r *http.Request) {
	r.Body = http.MaxBytesReader(w, r.Body, httpx.MaxBody)
	if err := r.ParseForm(); err != nil {
		oauthError(w, http.StatusBadRequest, "invalid_request", "send the request as a form")
		return
	}
	clientID := r.PostForm.Get("client_id")
	if id, _, ok := r.BasicAuth(); ok && clientID == "" {
		clientID = id
	}
	c, err := h.store.Client(r.Context(), clientID)
	if errors.Is(err, errNotFound) {
		oauthError(w, http.StatusUnauthorized, "invalid_client", "unknown client_id")
		return
	}
	if err != nil {
		slog.ErrorContext(r.Context(), "mcp token", "err", err)
		oauthError(w, http.StatusInternalServerError, "server_error", "internal error")
		return
	}
	var t Tokens
	switch r.PostForm.Get("grant_type") {
	case "authorization_code":
		var g grant
		g, err = h.store.TakeCode(r.Context(), r.PostForm.Get("code"))
		if err == nil {
			sum := sha256.Sum256([]byte(r.PostForm.Get("code_verifier")))
			proof := base64.RawURLEncoding.EncodeToString(sum[:])
			redirectURI := r.PostForm.Get("redirect_uri")
			if redirectURI == "" && len(c.RedirectURIs) == 1 {
				redirectURI = c.RedirectURIs[0]
			}
			if g.clientID != c.ID || g.redirectURI != redirectURI || subtle.ConstantTimeCompare([]byte(proof), []byte(g.challenge)) != 1 {
				err = errNotFound
			}
		}
		if err == nil {
			t, err = h.store.Connect(r.Context(), g.userID, c)
		}
	case "refresh_token":
		t, err = h.store.Refresh(r.Context(), c.ID, r.PostForm.Get("refresh_token"))
	default:
		oauthError(w, http.StatusBadRequest, "unsupported_grant_type", "use authorization_code or refresh_token")
		return
	}
	if errors.Is(err, errNotFound) {
		oauthError(w, http.StatusBadRequest, "invalid_grant", "the code or refresh token is invalid, expired or already used")
		return
	}
	if err != nil {
		slog.ErrorContext(r.Context(), "mcp token", "err", err)
		oauthError(w, http.StatusInternalServerError, "server_error", "internal error")
		return
	}
	httpx.WriteJSON(w, http.StatusOK, map[string]any{
		"access_token":  t.Access,
		"token_type":    "Bearer",
		"expires_in":    int(accessTTL.Seconds()),
		"refresh_token": t.Refresh,
	})
}
