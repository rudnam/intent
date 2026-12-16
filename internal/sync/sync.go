// Package sync keeps a person's mornings, shared settings and running
// pomodoro the same on the phone and the web.
//
// Every write bumps the user's rev and stamps the row with it, so a device
// asks GET /api/sync?after=<the last rev it saw> and gets only what changed.
// Writes merge rather than overwrite, so two devices that were offline can't
// undo each other:
//
//   - A morning's pomodoros are a set keyed by start time; neither device
//     ever deletes one, and a finished one beats an unfinished copy.
//   - The walk (start, end, skipped) is one value stamped with walkAt, the
//     time it was last changed on a device; the later change wins.
//   - The time the alarm rang and the label are set once and then kept.
//   - Settings, the week's alarm (alarm.go) and the running pomodoro are
//     each one value with updatedAt; the later one wins.
package sync

import (
	"context"
	"database/sql"
	"encoding/json"
	"errors"
	"net/http"
	"regexp"
	"slices"
	"strconv"
	"time"

	"github.com/rudnam/intent/internal/auth"
	"github.com/rudnam/intent/internal/httpx"
)

// Pomodoro is one focus period; times are epoch milliseconds.
type Pomodoro struct {
	Start int64  `json:"start"`
	End   *int64 `json:"end,omitempty"`
	Done  bool   `json:"done,omitempty"`
}

// Morning is the phone's record of one day (days run 04:00 to 04:00).
type Morning struct {
	Day         string     `json:"day"`
	AlarmAt     *int64     `json:"alarmAt,omitempty"`
	DismissedAt *int64     `json:"dismissedAt,omitempty"`
	WalkStart   *int64     `json:"walkStart,omitempty"`
	WalkEnd     *int64     `json:"walkEnd,omitempty"`
	WalkSkipped bool       `json:"walkSkipped,omitempty"`
	WalkAt      int64      `json:"walkAt,omitempty"`
	Label       *string    `json:"label,omitempty"`
	Pomodoros   []Pomodoro `json:"pomodoros"`
}

// Settings are what both devices share about focusing. The alarm is its own
// doc (Alarm), so an older phone that doesn't know it keeps working.
type Settings struct {
	Label        string `json:"label"`
	FocusMinutes int    `json:"focusMinutes"`
	BreakMinutes int    `json:"breakMinutes"`
	// TimeZone is the person's IANA zone, e.g. Asia/Tokyo, so the server
	// can tell days and times the way they do (MCP).
	TimeZone  string `json:"timeZone,omitempty"`
	UpdatedAt int64  `json:"updatedAt"`
}

// Focus is the running pomodoro, on whichever device started it. Phase
// "idle" means none is running.
type Focus struct {
	Phase     string `json:"phase"`
	StartedAt int64  `json:"startedAt"`
	EndsAt    int64  `json:"endsAt"`
	Paused    bool   `json:"paused,omitempty"`
	Left      int64  `json:"left,omitempty"`
	Number    int    `json:"number"`
	Length    int64  `json:"length"`
	Label     string `json:"label,omitempty"`
	// Device is "phone" or "web": the one that runs the timer.
	Device    string `json:"device"`
	UpdatedAt int64  `json:"updatedAt"`
}

func hasWalk(m Morning) bool { return m.WalkStart != nil || m.WalkEnd != nil || m.WalkSkipped }

// Merge combines what the server has with what a device sends.
func Merge(have, in Morning) Morning {
	out := have
	// A walk recorded before walks were stamped has WalkAt 0; it still beats no walk.
	if in.WalkAt > have.WalkAt || (in.WalkAt == have.WalkAt && !hasWalk(have) && hasWalk(in)) {
		out.WalkStart, out.WalkEnd, out.WalkSkipped, out.WalkAt = in.WalkStart, in.WalkEnd, in.WalkSkipped, in.WalkAt
	}
	if out.AlarmAt == nil {
		out.AlarmAt = in.AlarmAt
	}
	if out.DismissedAt == nil {
		out.DismissedAt = in.DismissedAt
	}
	if out.Label == nil || *out.Label == "" {
		out.Label = in.Label
	}
	byStart := map[int64]Pomodoro{}
	for _, list := range [][]Pomodoro{have.Pomodoros, in.Pomodoros} {
		for _, p := range list {
			q, ok := byStart[p.Start]
			if !ok || better(p, q) {
				byStart[p.Start] = p
			}
		}
	}
	out.Pomodoros = make([]Pomodoro, 0, len(byStart))
	for _, p := range byStart {
		out.Pomodoros = append(out.Pomodoros, p)
	}
	slices.SortFunc(out.Pomodoros, func(a, b Pomodoro) int { return int(a.Start - b.Start) })
	return out
}

// better: a finished pomodoro beats an unfinished one, and one that ended
// beats one still running.
func better(p, q Pomodoro) bool {
	if p.Done != q.Done {
		return p.Done
	}
	if (p.End == nil) != (q.End == nil) {
		return p.End != nil
	}
	return p.End != nil && *p.End > *q.End
}

// ---------- Store ----------

type Store struct{ db *sql.DB }

func NewStore(d *sql.DB) *Store { return &Store{db: d} }

var dayPattern = regexp.MustCompile(`^\d{4}-\d{2}-\d{2}$`)

// bump increments the user's rev inside tx and returns it.
func bump(ctx context.Context, tx *sql.Tx, userID int64) (int64, error) {
	var rev int64
	err := tx.QueryRowContext(ctx, `UPDATE users SET rev = rev + 1 WHERE id = ? RETURNING rev`, userID).Scan(&rev)
	return rev, err
}

// PutMorning merges m into the stored morning of its day and returns it.
func (s *Store) PutMorning(ctx context.Context, userID int64, m Morning) (Morning, error) {
	tx, err := s.db.BeginTx(ctx, nil)
	if err != nil {
		return Morning{}, err
	}
	defer tx.Rollback()
	have := Morning{Day: m.Day}
	var raw string
	err = tx.QueryRowContext(ctx, `SELECT data FROM mornings WHERE user_id = ? AND day = ?`, userID, m.Day).Scan(&raw)
	switch {
	case err == nil:
		if err := json.Unmarshal([]byte(raw), &have); err != nil {
			return Morning{}, err
		}
	case !errors.Is(err, sql.ErrNoRows):
		return Morning{}, err
	}
	out := Merge(have, m)
	data, _ := json.Marshal(out)
	rev, err := bump(ctx, tx, userID)
	if err != nil {
		return Morning{}, err
	}
	_, err = tx.ExecContext(ctx,
		`INSERT INTO mornings (user_id, day, data, rev) VALUES (?, ?, ?, ?)
		 ON CONFLICT (user_id, day) DO UPDATE SET data = excluded.data, rev = excluded.rev`,
		userID, m.Day, string(data), rev)
	if err != nil {
		return Morning{}, err
	}
	return out, tx.Commit()
}

// putDoc stores v as the user's settings, alarm or focus if it is newer than the
// stored one, and returns whichever is kept.
func putDoc[T any](ctx context.Context, s *Store, userID int64, kind string, v T, updatedAt func(T) int64) (T, error) {
	tx, err := s.db.BeginTx(ctx, nil)
	if err != nil {
		return v, err
	}
	defer tx.Rollback()
	var raw string
	err = tx.QueryRowContext(ctx, `SELECT data FROM docs WHERE user_id = ? AND kind = ?`, userID, kind).Scan(&raw)
	if err == nil {
		var have T
		if err := json.Unmarshal([]byte(raw), &have); err != nil {
			return v, err
		}
		if updatedAt(have) >= updatedAt(v) {
			return have, nil
		}
	} else if !errors.Is(err, sql.ErrNoRows) {
		return v, err
	}
	rev, err := bump(ctx, tx, userID)
	if err != nil {
		return v, err
	}
	data, _ := json.Marshal(v)
	_, err = tx.ExecContext(ctx,
		`INSERT INTO docs (user_id, kind, data, rev) VALUES (?, ?, ?, ?)
		 ON CONFLICT (user_id, kind) DO UPDATE SET data = excluded.data, rev = excluded.rev`,
		userID, kind, string(data), rev)
	if err != nil {
		return v, err
	}
	return v, tx.Commit()
}

// SetZone remembers the zone a device last synced from. It is not part of
// what devices sync (rev 0), so it never shows up in Since.
func (s *Store) SetZone(ctx context.Context, userID int64, tz string) error {
	data, _ := json.Marshal(tz)
	_, err := s.db.ExecContext(ctx,
		`INSERT INTO docs (user_id, kind, data, rev) VALUES (?, 'zone', ?, 0)
		 ON CONFLICT (user_id, kind) DO UPDATE SET data = excluded.data WHERE docs.data <> excluded.data`,
		userID, string(data))
	return err
}

// Zone is the zone the person's devices last synced from, or their settings'.
func (s *Store) Zone(ctx context.Context, userID int64) (string, error) {
	tz, ok, err := Doc[string](ctx, s, userID, "zone")
	if err != nil || ok {
		return tz, err
	}
	set, _, err := Doc[Settings](ctx, s, userID, "settings")
	return set.TimeZone, err
}

func (s *Store) PutSettings(ctx context.Context, userID int64, v Settings) (Settings, error) {
	return putDoc(ctx, s, userID, "settings", v, func(x Settings) int64 { return x.UpdatedAt })
}

func (s *Store) PutFocus(ctx context.Context, userID int64, v Focus) (Focus, error) {
	return putDoc(ctx, s, userID, "focus", v, func(x Focus) int64 { return x.UpdatedAt })
}

// Changes is everything written after a rev.
type Changes struct {
	Rev      int64     `json:"rev"`
	Mornings []Morning `json:"mornings"`
	Settings *Settings `json:"settings,omitempty"`
	Alarm    *Alarm    `json:"alarm,omitempty"`
	Focus    *Focus    `json:"focus,omitempty"`
}

func (s *Store) Since(ctx context.Context, userID, after int64) (Changes, error) {
	c := Changes{Mornings: []Morning{}}
	if err := s.db.QueryRowContext(ctx, `SELECT rev FROM users WHERE id = ?`, userID).Scan(&c.Rev); err != nil {
		return c, err
	}
	rows, err := s.db.QueryContext(ctx, `SELECT data FROM mornings WHERE user_id = ? AND rev > ? ORDER BY day`, userID, after)
	if err != nil {
		return c, err
	}
	defer rows.Close()
	for rows.Next() {
		var raw string
		var m Morning
		if err := rows.Scan(&raw); err != nil {
			return c, err
		}
		if err := json.Unmarshal([]byte(raw), &m); err != nil {
			return c, err
		}
		c.Mornings = append(c.Mornings, m)
	}
	if err := rows.Err(); err != nil {
		return c, err
	}
	docs, err := s.db.QueryContext(ctx, `SELECT kind, data FROM docs WHERE user_id = ? AND rev > ?`, userID, after)
	if err != nil {
		return c, err
	}
	defer docs.Close()
	for docs.Next() {
		var kind, raw string
		if err := docs.Scan(&kind, &raw); err != nil {
			return c, err
		}
		switch kind {
		case "settings":
			c.Settings = &Settings{}
			err = json.Unmarshal([]byte(raw), c.Settings)
		case "alarm":
			c.Alarm = &Alarm{}
			err = json.Unmarshal([]byte(raw), c.Alarm)
		case "focus":
			c.Focus = &Focus{}
			err = json.Unmarshal([]byte(raw), c.Focus)
		}
		if err != nil {
			return c, err
		}
	}
	return c, docs.Err()
}

// Recent returns the mornings from day from on, oldest first.
func (s *Store) Recent(ctx context.Context, userID int64, from string) ([]Morning, error) {
	rows, err := s.db.QueryContext(ctx, `SELECT data FROM mornings WHERE user_id = ? AND day >= ? ORDER BY day`, userID, from)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := []Morning{}
	for rows.Next() {
		var raw string
		var m Morning
		if err := rows.Scan(&raw); err != nil {
			return nil, err
		}
		if err := json.Unmarshal([]byte(raw), &m); err != nil {
			return nil, err
		}
		out = append(out, m)
	}
	return out, rows.Err()
}

// Doc returns the user's settings, alarm or focus; ok is false when there is none.
func Doc[T any](ctx context.Context, s *Store, userID int64, kind string) (v T, ok bool, err error) {
	var raw string
	err = s.db.QueryRowContext(ctx, `SELECT data FROM docs WHERE user_id = ? AND kind = ?`, userID, kind).Scan(&raw)
	if errors.Is(err, sql.ErrNoRows) {
		return v, false, nil
	}
	if err != nil {
		return v, false, err
	}
	return v, true, json.Unmarshal([]byte(raw), &v)
}

// ---------- HTTP ----------

func Register(mux *http.ServeMux, s *Store, requireUser func(http.Handler) http.Handler) {
	mux.Handle("GET /api/sync", requireUser(httpx.Handle(s.getSync)))
	mux.Handle("PUT /api/mornings/{day}", requireUser(httpx.Handle(s.putMorning)))
	mux.Handle("PUT /api/settings", requireUser(httpx.Handle(s.putSettings)))
	mux.Handle("PUT /api/alarm", requireUser(httpx.Handle(s.putAlarm)))
	mux.Handle("POST /api/alarm/received", requireUser(httpx.Handle(s.alarmReceived)))
	mux.Handle("PUT /api/focus", requireUser(httpx.Handle(s.putFocus)))
}

func (s *Store) getSync(w http.ResponseWriter, r *http.Request) error {
	after, _ := strconv.ParseInt(r.URL.Query().Get("after"), 10, 64)
	userID := auth.UserFrom(r.Context()).ID
	// Each device says where it is, so the server can tell times in the
	// person's own zone (the MCP) even if the settings never changed.
	if tz := r.URL.Query().Get("tz"); tz != "" {
		if _, err := time.LoadLocation(tz); err == nil {
			if err := s.SetZone(r.Context(), userID, tz); err != nil {
				return err
			}
		}
	}
	c, err := s.Since(r.Context(), userID, after)
	if err != nil {
		return err
	}
	httpx.WriteJSON(w, http.StatusOK, c)
	return nil
}

func (s *Store) putMorning(w http.ResponseWriter, r *http.Request) error {
	var m Morning
	if err := httpx.ReadJSON(w, r, &m); err != nil {
		return err
	}
	m.Day = r.PathValue("day")
	if !dayPattern.MatchString(m.Day) {
		return httpx.Errorf(http.StatusBadRequest, "day must be YYYY-MM-DD")
	}
	if len(m.Pomodoros) > 200 {
		return httpx.Errorf(http.StatusBadRequest, "too many pomodoros")
	}
	out, err := s.PutMorning(r.Context(), auth.UserFrom(r.Context()).ID, m)
	if err != nil {
		return err
	}
	httpx.WriteJSON(w, http.StatusOK, out)
	return nil
}

func (s *Store) putSettings(w http.ResponseWriter, r *http.Request) error {
	var v Settings
	if err := httpx.ReadJSON(w, r, &v); err != nil {
		return err
	}
	if v.FocusMinutes < 1 || v.FocusMinutes > 180 || v.BreakMinutes < 0 || v.BreakMinutes > 60 || len(v.Label) > 200 {
		return httpx.Errorf(http.StatusBadRequest, "settings out of range")
	}
	if v.TimeZone != "" {
		if _, err := time.LoadLocation(v.TimeZone); err != nil {
			v.TimeZone = ""
		}
	}
	out, err := s.PutSettings(r.Context(), auth.UserFrom(r.Context()).ID, v)
	if err != nil {
		return err
	}
	httpx.WriteJSON(w, http.StatusOK, out)
	return nil
}

func (s *Store) putFocus(w http.ResponseWriter, r *http.Request) error {
	var v Focus
	if err := httpx.ReadJSON(w, r, &v); err != nil {
		return err
	}
	if v.Phase != "idle" && v.Phase != "focus" && v.Phase != "break" {
		return httpx.Errorf(http.StatusBadRequest, "phase must be idle, focus or break")
	}
	out, err := s.PutFocus(r.Context(), auth.UserFrom(r.Context()).ID, v)
	if err != nil {
		return err
	}
	httpx.WriteJSON(w, http.StatusOK, out)
	return nil
}
