package sync

import (
	"context"
	"database/sql"
	"encoding/json"
	"errors"
	"net/http"
	"slices"

	"github.com/rudnam/intent/internal/auth"
	"github.com/rudnam/intent/internal/httpx"
)

// Alarm is the week's alarm, which Intent no longer has. Phones that haven't
// updated still send theirs and stop syncing if the server refuses it, so it
// is stored as before; nothing else reads or sets it. This file, its two
// routes and Changes.Alarm can go once no such phone is left.
type Alarm struct {
	// Alarms holds a time for each weekday, Su to Sa, in minutes after
	// midnight; null when that day has no alarm.
	Alarms []*int `json:"alarms"`
	// Skip is the date (YYYY-MM-DD) whose alarm is skipped once, if any.
	Skip string `json:"skip,omitempty"`
	// Sound is what it rings with: one of Sounds; empty is "phone".
	Sound     string `json:"sound,omitempty"`
	UpdatedAt int64  `json:"updatedAt"`
	// OnPhone says the phone has this version and will ring it. The phone
	// sends its own changes with it set; a change from elsewhere clears it
	// until the phone confirms (POST /api/alarm/received).
	OnPhone bool `json:"onPhone,omitempty"`
}

// Sounds an older phone can ring with.
var Sounds = []string{"phone", "marimba", "bell", "pulse"}

// Valid reports whether a has seven days of times within a day and a known sound.
func (a Alarm) Valid() bool {
	if a.Sound != "" && !slices.Contains(Sounds, a.Sound) {
		return false
	}
	if len(a.Alarms) != 7 {
		return false
	}
	for _, m := range a.Alarms {
		if m != nil && (*m < 0 || *m >= 24*60) {
			return false
		}
	}
	if a.Skip != "" && !dayPattern.MatchString(a.Skip) {
		return false
	}
	return true
}

func (s *Store) PutAlarm(ctx context.Context, userID int64, v Alarm) (Alarm, error) {
	return putDoc(ctx, s, userID, "alarm", v, func(x Alarm) int64 { return x.UpdatedAt }, nil)
}

// AlarmReceived marks the alarm as on the phone, if it is still the version
// stamped updatedAt.
func (s *Store) AlarmReceived(ctx context.Context, userID, updatedAt int64) error {
	tx, err := s.db.BeginTx(ctx, nil)
	if err != nil {
		return err
	}
	defer tx.Rollback()
	var raw string
	err = tx.QueryRowContext(ctx, `SELECT data FROM docs WHERE user_id = ? AND kind = 'alarm'`, userID).Scan(&raw)
	if errors.Is(err, sql.ErrNoRows) {
		return nil
	}
	if err != nil {
		return err
	}
	var a Alarm
	if err := json.Unmarshal([]byte(raw), &a); err != nil {
		return err
	}
	if a.UpdatedAt != updatedAt || a.OnPhone {
		return nil
	}
	a.OnPhone = true
	rev, err := bump(ctx, tx, userID)
	if err != nil {
		return err
	}
	data, _ := json.Marshal(a)
	if _, err := tx.ExecContext(ctx, `UPDATE docs SET data = ?, rev = ? WHERE user_id = ? AND kind = 'alarm'`, string(data), rev, userID); err != nil {
		return err
	}
	return tx.Commit()
}

func (s *Store) putAlarm(w http.ResponseWriter, r *http.Request) error {
	var v Alarm
	if err := httpx.ReadJSON(w, r, &v); err != nil {
		return err
	}
	if !v.Valid() {
		return httpx.Errorf(http.StatusBadRequest, "alarms must be seven times (minutes after midnight) or null, Su to Sa, and sound one of phone, marimba, bell, pulse")
	}
	out, err := s.PutAlarm(r.Context(), auth.UserFrom(r.Context()).ID, v)
	if err != nil {
		return err
	}
	httpx.WriteJSON(w, http.StatusOK, out)
	return nil
}

func (s *Store) alarmReceived(w http.ResponseWriter, r *http.Request) error {
	var in struct {
		UpdatedAt int64 `json:"updatedAt"`
	}
	if err := httpx.ReadJSON(w, r, &in); err != nil {
		return err
	}
	if err := s.AlarmReceived(r.Context(), auth.UserFrom(r.Context()).ID, in.UpdatedAt); err != nil {
		return err
	}
	w.WriteHeader(http.StatusNoContent)
	return nil
}
