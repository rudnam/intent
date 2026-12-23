package sync

import (
	"context"
	"database/sql"
	"encoding/json"
	"errors"
)

// keepStopped is what to store when a device sends its timer: v, unless v
// carries on a run that was stopped from elsewhere; that one stays stopped.
func keepStopped(have, v Focus) Focus {
	if v.Phase != "idle" && v.Run != 0 && v.Run == have.Stopped {
		return have
	}
	v.Stopped = have.Stopped
	return v
}

// StopFocus stops the running timer, whichever device runs it, and returns it
// as it was. ok is false when none is running.
func (s *Store) StopFocus(ctx context.Context, userID int64) (was Focus, ok bool, err error) {
	tx, err := s.db.BeginTx(ctx, nil)
	if err != nil {
		return was, false, err
	}
	defer tx.Rollback()
	was, ok, err = stopFocus(ctx, tx, userID, func(Focus) bool { return true })
	if err != nil {
		return was, false, err
	}
	return was, ok, tx.Commit()
}

// stopFocus stops the running timer inside tx if match says so.
func stopFocus(ctx context.Context, tx *sql.Tx, userID int64, match func(Focus) bool) (was Focus, ok bool, err error) {
	var raw string
	err = tx.QueryRowContext(ctx, `SELECT data FROM docs WHERE user_id = ? AND kind = 'focus'`, userID).Scan(&raw)
	if errors.Is(err, sql.ErrNoRows) {
		return was, false, nil
	}
	if err != nil {
		return was, false, err
	}
	if err := json.Unmarshal([]byte(raw), &was); err != nil {
		return was, false, err
	}
	if was.Phase == "idle" || !match(was) {
		return was, false, nil
	}
	f := was
	f.Phase, f.Paused = "idle", false
	if f.Run != 0 {
		f.Stopped = f.Run
	}
	// Just after the device's own write rather than the server's time, so a
	// device whose clock is behind can still start a new one.
	f.UpdatedAt++
	rev, err := bump(ctx, tx, userID)
	if err != nil {
		return was, false, err
	}
	data, _ := json.Marshal(f)
	_, err = tx.ExecContext(ctx, `UPDATE docs SET data = ?, rev = ? WHERE user_id = ? AND kind = 'focus'`, string(data), rev, userID)
	return was, err == nil, err
}
