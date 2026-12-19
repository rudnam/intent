// Command server runs Intent's web app, sync API and MCP server.
//
// Configuration comes from the environment (README.md, "Server").
// `server healthcheck` asks a running server's /healthz, for the container's
// HEALTHCHECK, which has no shell or curl.
package main

import (
	"context"
	"errors"
	"log/slog"
	"net/http"
	"os"
	"os/signal"
	"path/filepath"
	"strings"
	"syscall"
	"time"

	"github.com/rudnam/intent/internal/auth"
	"github.com/rudnam/intent/internal/db"
	"github.com/rudnam/intent/internal/server"
	"github.com/rudnam/intent/web"
)

var version = "dev"

func env(key, fallback string) string {
	if v := os.Getenv(key); v != "" {
		return v
	}
	return fallback
}

func main() {
	addr := env("ADDR", ":8080")
	if len(os.Args) > 1 && os.Args[1] == "healthcheck" {
		res, err := (&http.Client{Timeout: 3 * time.Second}).Get("http://127.0.0.1" + addr[strings.LastIndex(addr, ":"):] + "/healthz")
		if err != nil || res.StatusCode != http.StatusOK {
			os.Exit(1)
		}
		return
	}
	slog.SetDefault(slog.New(slog.NewJSONHandler(os.Stdout, nil)))
	if err := run(addr); err != nil {
		slog.Error("server stopped", "err", err)
		os.Exit(1)
	}
}

func run(addr string) error {
	ctx, stop := signal.NotifyContext(context.Background(), syscall.SIGINT, syscall.SIGTERM)
	defer stop()

	origin := strings.TrimSuffix(env("PUBLIC_ORIGIN", "http://localhost:8080"), "/")
	var allowed []string
	for _, e := range strings.Split(os.Getenv("ALLOWED_EMAILS"), ",") {
		if e = strings.ToLower(strings.TrimSpace(e)); e != "" {
			allowed = append(allowed, e)
		}
	}
	devEmail := os.Getenv("DEV_SIGNIN_EMAIL")
	if devEmail != "" && !strings.HasPrefix(origin, "http://localhost") {
		return errors.New("DEV_SIGNIN_EMAIL works only with a http://localhost PUBLIC_ORIGIN")
	}

	dataDir := env("DATA_DIR", "data")
	path := filepath.Join(dataDir, "app.db")
	// Earlier releases kept the database as intent.db: in this folder, or,
	// in Docker, in the volume that docker-compose.yml now mounts at MOVE_FROM.
	for _, from := range []string{os.Getenv("MOVE_FROM"), filepath.Join(dataDir, "intent.db")} {
		if from == "" {
			continue
		}
		moved, err := db.Move(ctx, from, path)
		if err != nil {
			return err
		}
		if moved {
			slog.Info("database moved", "from", from, "to", path)
			break
		}
	}
	d, err := db.Open(ctx, path)
	if err != nil {
		return err
	}
	defer d.Close()
	go db.BackupEvery(ctx, d, filepath.Join(dataDir, "backup", "app.db"), time.Hour)

	h := server.New(d, web.Files(), server.Config{
		Version: version,
		Auth: auth.Config{
			PublicOrigin:  origin,
			ClientID:      os.Getenv("GOOGLE_CLIENT_ID"),
			ClientSecret:  os.Getenv("GOOGLE_CLIENT_SECRET"),
			AllowedEmails: allowed,
			AppScheme:     env("APP_SCHEME", "com.rudnam.morning"),
			DevEmail:      devEmail,
		},
	})
	srv := &http.Server{Addr: addr, Handler: h, ReadTimeout: server.ReadTimeout, WriteTimeout: server.WriteTimeout}
	go func() {
		<-ctx.Done()
		shutdown, cancel := context.WithTimeout(context.Background(), 10*time.Second)
		defer cancel()
		srv.Shutdown(shutdown)
	}()
	slog.Info("listening", "addr", addr, "version", version, "origin", origin)
	if err := srv.ListenAndServe(); !errors.Is(err, http.ErrServerClosed) {
		return err
	}
	return nil
}
