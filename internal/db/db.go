// Package db opens Intent's SQLite database, applies its migrations and keeps
// a consistent backup copy beside it.
//
// SQLite runs in WAL mode with a pure-Go driver (no cgo), so the binary stays
// static.
package db

import (
	"context"
	"database/sql"
	"embed"
	"errors"
	"fmt"
	"io/fs"
	"log/slog"
	"os"
	"path/filepath"
	"sort"
	"strconv"
	"strings"
	"time"

	_ "modernc.org/sqlite"
)

//go:embed migrations/*.sql
var migrations embed.FS

// Open opens (creating if needed) the database at path and migrates it.
func Open(ctx context.Context, path string) (*sql.DB, error) {
	if err := os.MkdirAll(filepath.Dir(path), 0o755); err != nil {
		return nil, err
	}
	dsn := "file:" + path +
		"?_pragma=journal_mode(WAL)" +
		"&_pragma=synchronous(NORMAL)" +
		"&_pragma=foreign_keys(1)" +
		"&_pragma=busy_timeout(5000)" +
		"&_txlock=immediate"
	d, err := sql.Open("sqlite", dsn)
	if err != nil {
		return nil, err
	}
	d.SetMaxOpenConns(4)
	d.SetConnMaxIdleTime(5 * time.Minute)
	if err := d.PingContext(ctx); err != nil {
		d.Close()
		return nil, fmt.Errorf("open %s: %w", path, err)
	}
	if err := migrate(ctx, d); err != nil {
		d.Close()
		return nil, err
	}
	return d, nil
}

// migrate applies migrations/NNNN_*.sql above PRAGMA user_version, each in
// its own transaction.
func migrate(ctx context.Context, d *sql.DB) error {
	names, err := fs.Glob(migrations, "migrations/*.sql")
	if err != nil {
		return err
	}
	sort.Strings(names)
	var current int
	if err := d.QueryRowContext(ctx, "PRAGMA user_version").Scan(&current); err != nil {
		return err
	}
	for _, name := range names {
		n, err := strconv.Atoi(strings.SplitN(filepath.Base(name), "_", 2)[0])
		if err != nil {
			return fmt.Errorf("migration %s: name must start with a number", name)
		}
		if n <= current {
			continue
		}
		body, err := migrations.ReadFile(name)
		if err != nil {
			return err
		}
		tx, err := d.BeginTx(ctx, nil)
		if err != nil {
			return err
		}
		if _, err := tx.ExecContext(ctx, string(body)); err != nil {
			tx.Rollback()
			return fmt.Errorf("migration %s: %w", name, err)
		}
		if _, err := tx.ExecContext(ctx, fmt.Sprintf("PRAGMA user_version = %d", n)); err != nil {
			tx.Rollback()
			return err
		}
		if err := tx.Commit(); err != nil {
			return err
		}
		slog.InfoContext(ctx, "database migrated", "version", n)
	}
	return nil
}

// BackupEvery writes a consistent copy of the database to dest now and then
// every interval until ctx ends. Unlike a copy of the live file and its WAL,
// the copy is always valid on its own, so the host's backup of /data can
// take it at any moment.
func BackupEvery(ctx context.Context, d *sql.DB, dest string, interval time.Duration) {
	t := time.NewTicker(interval)
	defer t.Stop()
	for {
		tmp := dest + ".tmp"
		_ = os.Remove(tmp)
		err := os.MkdirAll(filepath.Dir(dest), 0o700)
		if err == nil {
			_, err = d.ExecContext(ctx, "VACUUM INTO ?", tmp)
		}
		if err == nil {
			err = os.Rename(tmp, dest)
		}
		if err != nil && !errors.Is(err, context.Canceled) {
			slog.ErrorContext(ctx, "database backup failed", "dest", dest, "err", err)
		}
		select {
		case <-ctx.Done():
			return
		case <-t.C:
		}
	}
}

// Time is how timestamps are stored: UTC RFC 3339 with fixed nanoseconds,
// so text order is time order.
func Time(t time.Time) string { return t.UTC().Format("2006-01-02T15:04:05.000000000Z") }

// Move copies the database at from to path, if path doesn't exist yet and
// from does, and reports whether it did. Intent kept its database as
// intent.db in a volume of its own; the host's backups (rudnam-infra) expect
// every app's at /data/app.db in its "data" volume. The copy is VACUUM INTO,
// so it holds everything in from's WAL too, and from is left as it was, so
// the release before this one still finds it.
func Move(ctx context.Context, from, path string) (bool, error) {
	if _, err := os.Stat(path); !errors.Is(err, fs.ErrNotExist) {
		return false, err
	}
	if _, err := os.Stat(from); err != nil {
		if errors.Is(err, fs.ErrNotExist) {
			return false, nil
		}
		return false, err
	}
	if err := os.MkdirAll(filepath.Dir(path), 0o755); err != nil {
		return false, err
	}
	old, err := sql.Open("sqlite", "file:"+from+"?_pragma=busy_timeout(5000)")
	if err != nil {
		return false, err
	}
	defer old.Close()
	tmp := path + ".tmp"
	_ = os.Remove(tmp)
	if _, err := old.ExecContext(ctx, "VACUUM INTO ?", tmp); err != nil {
		return false, fmt.Errorf("copy %s: %w", from, err)
	}
	if err := os.Rename(tmp, path); err != nil {
		return false, err
	}
	return true, nil
}
