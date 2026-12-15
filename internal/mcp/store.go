package mcp

import (
	"context"
	"crypto/rand"
	"crypto/sha256"
	"database/sql"
	"encoding/base64"
	"encoding/json"
	"errors"
	"time"

	"github.com/rudnam/morning/internal/db"
)

const (
	tokenPrefix   = "imcp_"
	refreshPrefix = "imcpr_"
	codePrefix    = "imcpa_"
	clientPrefix  = "imcpc_"
	accessTTL     = time.Hour
	refreshTTL    = 90 * 24 * time.Hour
	codeTTL       = 5 * time.Minute
)

var errNotFound = errors.New("not found")

// Store keeps MCP clients, codes and tokens; secrets are stored hashed.
type Store struct{ db *sql.DB }

func NewStore(d *sql.DB) *Store { return &Store{db: d} }

func newSecret(prefix string) string {
	b := make([]byte, 32)
	rand.Read(b)
	return prefix + base64.RawURLEncoding.EncodeToString(b)
}

func hash(s string) []byte {
	h := sha256.Sum256([]byte(s))
	return h[:]
}

// User finds whose access token this is.
func (s *Store) User(ctx context.Context, token string) (int64, error) {
	var id int64
	err := s.db.QueryRowContext(ctx, `SELECT user_id FROM mcp_tokens WHERE token_hash = ? AND expires_at > ?`,
		hash(token), db.Time(time.Now())).Scan(&id)
	if errors.Is(err, sql.ErrNoRows) {
		return 0, errNotFound
	}
	return id, err
}

type Client struct {
	ID           string
	Name         string
	RedirectURIs []string
}

func (s *Store) RegisterClient(ctx context.Context, name string, redirectURIs []string) (string, error) {
	id := newSecret(clientPrefix)[:len(clientPrefix)+22]
	uris, _ := json.Marshal(redirectURIs)
	_, err := s.db.ExecContext(ctx, `INSERT INTO mcp_clients (client_id, name, redirect_uris, created_at) VALUES (?, ?, ?, ?)`,
		id, name, string(uris), db.Time(time.Now()))
	return id, err
}

func (s *Store) Client(ctx context.Context, id string) (Client, error) {
	c := Client{ID: id}
	var uris string
	err := s.db.QueryRowContext(ctx, `SELECT name, redirect_uris FROM mcp_clients WHERE client_id = ?`, id).Scan(&c.Name, &uris)
	if errors.Is(err, sql.ErrNoRows) {
		return Client{}, errNotFound
	}
	if err != nil {
		return Client{}, err
	}
	return c, json.Unmarshal([]byte(uris), &c.RedirectURIs)
}

func (s *Store) CreateCode(ctx context.Context, userID int64, clientID, redirectURI, challenge string) (string, error) {
	now := time.Now()
	if _, err := s.db.ExecContext(ctx, `DELETE FROM mcp_codes WHERE expires_at <= ?`, db.Time(now)); err != nil {
		return "", err
	}
	code := newSecret(codePrefix)
	_, err := s.db.ExecContext(ctx,
		`INSERT INTO mcp_codes (code_hash, client_id, user_id, redirect_uri, challenge, expires_at) VALUES (?, ?, ?, ?, ?, ?)`,
		hash(code), clientID, userID, redirectURI, challenge, db.Time(now.Add(codeTTL)))
	return code, err
}

type grant struct {
	clientID, redirectURI, challenge string
	userID                           int64
}

// TakeCode returns the approval behind code and deletes it.
func (s *Store) TakeCode(ctx context.Context, code string) (grant, error) {
	var g grant
	err := s.db.QueryRowContext(ctx,
		`DELETE FROM mcp_codes WHERE code_hash = ? AND expires_at > ? RETURNING client_id, user_id, redirect_uri, challenge`,
		hash(code), db.Time(time.Now())).Scan(&g.clientID, &g.userID, &g.redirectURI, &g.challenge)
	if errors.Is(err, sql.ErrNoRows) {
		return grant{}, errNotFound
	}
	return g, err
}

type Tokens struct{ Access, Refresh string }

func (s *Store) Connect(ctx context.Context, userID int64, c Client) (Tokens, error) {
	t := Tokens{newSecret(tokenPrefix), newSecret(refreshPrefix)}
	now := time.Now()
	_, err := s.db.ExecContext(ctx,
		`INSERT INTO mcp_tokens (user_id, client_id, name, token_hash, refresh_hash, expires_at, created_at) VALUES (?, ?, ?, ?, ?, ?, ?)`,
		userID, c.ID, c.Name, hash(t.Access), hash(t.Refresh), db.Time(now.Add(accessTTL)), db.Time(now))
	return t, err
}

// Refresh swaps a refresh token for new tokens; the old ones stop working.
// A connection unused for refreshTTL has to sign in again.
func (s *Store) Refresh(ctx context.Context, clientID, refresh string) (Tokens, error) {
	t := Tokens{newSecret(tokenPrefix), newSecret(refreshPrefix)}
	now := time.Now()
	res, err := s.db.ExecContext(ctx,
		`UPDATE mcp_tokens SET token_hash = ?, refresh_hash = ?, expires_at = ?
		 WHERE refresh_hash = ? AND client_id = ? AND expires_at > ?`,
		hash(t.Access), hash(t.Refresh), db.Time(now.Add(accessTTL)), hash(refresh), clientID, db.Time(now.Add(accessTTL-refreshTTL)))
	if err != nil {
		return Tokens{}, err
	}
	if n, _ := res.RowsAffected(); n == 0 {
		return Tokens{}, errNotFound
	}
	return t, nil
}
