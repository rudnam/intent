package db

import (
	"context"
	"path/filepath"
	"testing"
)

func TestMove(t *testing.T) {
	t.Parallel()
	ctx := context.Background()
	dir := t.TempDir()
	from := filepath.Join(dir, "old", "intent.db")
	to := filepath.Join(dir, "data", "app.db")

	// Nothing to move: a new install.
	if moved, err := Move(ctx, from, to); err != nil || moved {
		t.Fatalf("Move without an old database = %v, %v; want false, nil", moved, err)
	}

	old, err := Open(ctx, from)
	if err != nil {
		t.Fatal(err)
	}
	if _, err := old.Exec("CREATE TABLE kept (v TEXT); INSERT INTO kept VALUES ('still here')"); err != nil {
		t.Fatal(err)
	}
	old.Close()

	if moved, err := Move(ctx, from, to); err != nil || !moved {
		t.Fatalf("Move = %v, %v; want true, nil", moved, err)
	}
	d, err := Open(ctx, to)
	if err != nil {
		t.Fatal(err)
	}
	defer d.Close()
	var v string
	if err := d.QueryRow("SELECT v FROM kept").Scan(&v); err != nil || v != "still here" {
		t.Fatalf("moved row = %q, %v", v, err)
	}

	// Once app.db exists, it is never replaced.
	if moved, err := Move(ctx, from, to); err != nil || moved {
		t.Fatalf("second Move = %v, %v; want false, nil", moved, err)
	}
}
