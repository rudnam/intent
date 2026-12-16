// Package server puts the features together into one HTTP handler.
package server

import (
	"database/sql"
	"io/fs"
	"net/http"
	"strings"
	"time"

	"github.com/rudnam/intent/internal/auth"
	"github.com/rudnam/intent/internal/httpx"
	"github.com/rudnam/intent/internal/mcp"
	"github.com/rudnam/intent/internal/sync"
)

type Config struct {
	Version string
	Auth    auth.Config
}

// New returns the whole site: the API, /mcp, and the web files.
func New(d *sql.DB, site fs.FS, cfg Config) http.Handler {
	mux := http.NewServeMux()
	a := auth.New(d, cfg.Auth)
	a.Register(mux)
	st := sync.NewStore(d)
	sync.Register(mux, st, a.RequireUser)
	mcp.New(mcp.NewStore(d), st, cfg.Auth.PublicOrigin, cfg.Version).Register(mux, a.RequireUser)
	mux.HandleFunc("GET /healthz", func(w http.ResponseWriter, r *http.Request) {
		httpx.WriteJSON(w, http.StatusOK, map[string]string{"status": "ok", "version": cfg.Version})
	})
	mux.Handle("/api/", http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		httpx.WriteError(w, http.StatusNotFound, "no such endpoint")
	}))
	mux.Handle("/", static(site))
	return headers(mux)
}

// static serves the built site: files as they are (hashed ones and fonts
// cached for a year), / the landing page, and every other address under /app/
// the app, which routes itself.
func static(site fs.FS) http.Handler {
	files := http.FileServerFS(site)
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		p := strings.TrimPrefix(r.URL.Path, "/")
		if p != "" && !strings.HasSuffix(p, "/") {
			if _, err := fs.Stat(site, p); err == nil {
				if strings.HasPrefix(p, "assets/") {
					w.Header().Set("Cache-Control", "public, max-age=31536000, immutable")
				} else if strings.HasPrefix(p, "fonts/") {
					// Not hashed, but they never change: a new font gets a new name.
					w.Header().Set("Cache-Control", "public, max-age=31536000")
				}
				files.ServeHTTP(w, r)
				return
			}
		}
		page := "index.html"
		switch {
		case p == "app" || strings.HasPrefix(p, "app/"):
			page = "app/index.html"
		case p == "ja" || p == "ja/":
			page = "ja/index.html"
		case p != "":
			http.NotFound(w, r)
			return
		default:
			// The landing page in the browser's preferred language.
			w.Header().Set("Vary", "Accept-Language")
			if prefersJapanese(r.Header.Get("Accept-Language")) {
				page = "ja/index.html"
			}
		}
		w.Header().Set("Cache-Control", "no-cache")
		http.ServeFileFS(w, r, site, page)
	})
}

// headers adds the security headers every answer gets.
func headers(next http.Handler) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		h := w.Header()
		h.Set("X-Content-Type-Options", "nosniff")
		h.Set("Referrer-Policy", "same-origin")
		h.Set("X-Frame-Options", "DENY")
		h.Set("Content-Security-Policy", "default-src 'self'; img-src 'self' data:; style-src 'self' 'unsafe-inline'; font-src 'self'; connect-src 'self'; frame-ancestors 'none'; base-uri 'none'; form-action 'self'")
		next.ServeHTTP(w, r)
	})
}

// Timeouts for http.Server.
const (
	ReadTimeout  = 15 * time.Second
	WriteTimeout = 30 * time.Second
)

// prefersJapanese reports whether Japanese is the first language in an
// Accept-Language header, e.g. "ja,en-US;q=0.9".
func prefersJapanese(header string) bool {
	first, _, _ := strings.Cut(header, ",")
	first, _, _ = strings.Cut(first, ";")
	first = strings.ToLower(strings.TrimSpace(first))
	return first == "ja" || strings.HasPrefix(first, "ja-")
}
