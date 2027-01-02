// Package sync keeps a person's mornings, shared settings and running
// pomodoro the same on the phone and the web.
//
// Every write bumps the user's rev and stamps the row with it, so a device
// asks GET /api/sync?after=<the last rev it saw> and gets only what changed.
// Writes merge rather than overwrite, so two devices that were offline can't
// undo each other:
//
//   - A morning's pomodoros are a set keyed by start time, and a finished one
//     beats an unfinished copy. A deleted one leaves its start time behind
//     (Morning.Deleted), so a device that still has it can't bring it back.
//   - A morning's routine ticks are kept per item, each stamped with when it
//     was ticked or unticked; the later change wins.
//   - A morning's journal entry goes to the newest edit; when two devices both
//     edited it unseen by each other, both texts are kept (journal.go).
//   - The label is set once and then kept, as are the times an older phone's
//     alarm rang.
//   - Settings and the running pomodoro (and an older phone's alarm, alarm.go)
//     are each one value with updatedAt; the later one wins. Settings from a
//     device that doesn't know the habits, or all about them, keep what the
//     server has (habit.go).
//   - A pomodoro stopped from elsewhere (stop.go) stays stopped, even if the
//     device running it moves on to the next phase before it hears.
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
	"strings"
	"time"

	"github.com/rudnam/intent/internal/auth"
	"github.com/rudnam/intent/internal/httpx"
)

// Pomodoro is one focus period; times are epoch milliseconds.
type Pomodoro struct {
	Start int64  `json:"start"`
	End   *int64 `json:"end,omitempty"`
	Done  bool   `json:"done,omitempty"`
	Label string `json:"label,omitempty"`
}

// Tick is one routine item on one morning: done or not, and when that was
// last changed (epoch milliseconds).
type Tick struct {
	Done bool  `json:"done"`
	At   int64 `json:"at"`
}

// Morning is the phone's record of one day (days run 04:00 to 04:00).
type Morning struct {
	Day string `json:"day"`
	// AlarmAt and DismissedAt come from phones that still have the alarm.
	AlarmAt     *int64     `json:"alarmAt,omitempty"`
	DismissedAt *int64     `json:"dismissedAt,omitempty"`
	Label       *string    `json:"label,omitempty"`
	Pomodoros   []Pomodoro `json:"pomodoros"`
	// Deleted is the start times of the pomodoros deleted from this day.
	Deleted []int64 `json:"deleted,omitempty"`
	// Routine is the day's ticks, by routine item id.
	Routine map[string]Tick `json:"routine,omitempty"`
	// Skip is whether the day is skipped: no habit is due on it. Nil from a
	// device means no change; otherwise the later one wins, as with ticks.
	Skip *Tick `json:"skip,omitempty"`
	// Journal is the day's entry. Nil from a device means no change.
	Journal *Journal `json:"journal,omitempty"`
}

// RoutineItem is one habit. The id is made on the device that added it and
// never changes, so renaming keeps its ticks. It is due every day, on Days
// (weekdays, 0=Sun..6=Sat), or Times a week (1 to 6) on any days.
type RoutineItem struct {
	ID   string `json:"id"`
	Name string `json:"name"`
	// Part ("morning", "day", "evening") comes from phones before habits.
	Part  string `json:"part,omitempty"`
	Days  []int  `json:"days,omitempty"`
	Times int    `json:"times,omitempty"`
	// Pomodoro: done by finishing a pomodoro labelled with the habit's name (habit.go).
	Pomodoro bool `json:"pomodoro,omitempty"`
	// Was is the habit's former names, which its older pomodoros carry.
	Was []string `json:"was,omitempty"`
}

// Settings are what both devices share about focusing.
type Settings struct {
	Label        string `json:"label"`
	FocusMinutes int    `json:"focusMinutes"`
	BreakMinutes int    `json:"breakMinutes"`
	// Routine is the habits, in order. Nil means the device that sent these
	// settings doesn't know about them.
	Routine *[]RoutineItem `json:"routine,omitempty"`
	// V says what the device knows of a habit; see habitsVersion.
	V int `json:"v,omitempty"`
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
	Device string `json:"device"`
	// Run is when the session's first pomodoro started, the same until Stop.
	// Zero from a device that doesn't know it.
	Run int64 `json:"run,omitempty"`
	// Stopped is the last Run stopped from elsewhere; the server keeps it.
	Stopped   int64 `json:"stopped,omitempty"`
	UpdatedAt int64 `json:"updatedAt"`
}

// Merge combines what the server has with what a device sends.
func Merge(have, in Morning) Morning {
	out := have
	out.Journal = mergeJournal(have.Journal, in.Journal)
	if len(in.Routine) > 0 {
		out.Routine = make(map[string]Tick, len(have.Routine)+len(in.Routine))
		for id, t := range have.Routine {
			out.Routine[id] = t
		}
		for id, t := range in.Routine {
			if t.At > out.Routine[id].At {
				out.Routine[id] = t
			}
		}
	}
	if in.Skip != nil && (have.Skip == nil || in.Skip.At > have.Skip.At) {
		out.Skip = in.Skip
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
	out.Deleted = slices.Concat(have.Deleted, in.Deleted)
	slices.Sort(out.Deleted)
	out.Deleted = slices.Compact(out.Deleted)
	byStart := map[int64]Pomodoro{}
	for _, list := range [][]Pomodoro{have.Pomodoros, in.Pomodoros} {
		for _, p := range list {
			if _, gone := slices.BinarySearch(out.Deleted, p.Start); gone {
				continue
			}
			q, ok := byStart[p.Start]
			if !ok {
				byStart[p.Start] = p
			} else if better(p, q) {
				if p.Label == "" && q.Label != "" {
					p.Label = q.Label
				}
				byStart[p.Start] = p
			} else if q.Label == "" && p.Label != "" {
				q.Label = p.Label
				byStart[p.Start] = q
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

// Skipped is whether the person skipped m's day, so nothing was due on it.
func (m *Morning) Skipped() bool { return m != nil && m.Skip != nil && m.Skip.Done }

// bump increments the user's rev inside tx and returns it.
func bump(ctx context.Context, tx *sql.Tx, userID int64) (int64, error) {
	var rev int64
	err := tx.QueryRowContext(ctx, `UPDATE users SET rev = rev + 1 WHERE id = ? RETURNING rev`, userID).Scan(&rev)
	return rev, err
}

// PutMorning merges m into the stored morning of its day and returns it.
// Deleting the pomodoro that is running stops the timer too.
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
	if len(m.Deleted) > 0 {
		if _, _, err := stopFocus(ctx, tx, userID, func(f Focus) bool {
			return f.Phase == "focus" && slices.Contains(m.Deleted, f.StartedAt)
		}); err != nil {
			return Morning{}, err
		}
	}
	return out, tx.Commit()
}

// putDoc stores v as the user's settings, alarm or focus if it is newer than
// the stored one, and returns whichever is kept. keep, if given, carries over
// from the stored value what v leaves out.
func putDoc[T any](ctx context.Context, s *Store, userID int64, kind string, v T, updatedAt func(T) int64, keep func(have, v T) T) (T, error) {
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
		if keep != nil {
			v = keep(have, v)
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
	return putDoc(ctx, s, userID, "settings", v, func(x Settings) int64 { return x.UpdatedAt }, keepRoutine)
}

func (s *Store) PutFocus(ctx context.Context, userID int64, v Focus) (Focus, error) {
	return putDoc(ctx, s, userID, "focus", v, func(x Focus) int64 { return x.UpdatedAt }, keepStopped)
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
	if len(m.Deleted) > 1000 {
		return httpx.Errorf(http.StatusBadRequest, "too many deleted pomodoros")
	}
	if len(m.Routine) > maxRoutine {
		return httpx.Errorf(http.StatusBadRequest, "too many routine ticks")
	}
	for id := range m.Routine {
		if id == "" || len(id) > maxRoutineID {
			return httpx.Errorf(http.StatusBadRequest, "routine ids must be 1 to %d characters", maxRoutineID)
		}
	}
	if err := checkJournal(m.Journal); err != nil {
		return err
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
	if err := checkRoutine(v.Routine); err != nil {
		return err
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

// Limits on the routine: enough for any morning checklist, small enough
// that a bad client can't bloat a row.
const (
	maxRoutine     = 50
	maxRoutineID   = 40
	maxRoutineName = 100
)

func checkRoutine(items *[]RoutineItem) error {
	if items == nil {
		return nil
	}
	if len(*items) > maxRoutine {
		return httpx.Errorf(http.StatusBadRequest, "at most %d routine items", maxRoutine)
	}
	seen := map[string]bool{}
	for i := range *items {
		it := &(*items)[i]
		if it.ID == "" || len(it.ID) > maxRoutineID || seen[it.ID] {
			return httpx.Errorf(http.StatusBadRequest, "each routine item needs its own id of 1 to %d characters", maxRoutineID)
		}
		seen[it.ID] = true
		if n := len(strings.TrimSpace(it.Name)); n == 0 || len(it.Name) > maxRoutineName {
			return httpx.Errorf(http.StatusBadRequest, "routine item names must be 1 to %d characters", maxRoutineName)
		}
		switch it.Part {
		case "", "morning", "day", "evening":
		default:
			return httpx.Errorf(http.StatusBadRequest, "routine part must be morning, day, evening or empty")
		}
		if len(it.Days) > 0 {
			days := make([]int, 0, len(it.Days))
			for _, d := range it.Days {
				if d < 0 || d > 6 {
					return httpx.Errorf(http.StatusBadRequest, "routine days must be 0 (Sunday) to 6 (Saturday)")
				}
				days = append(days, d)
			}
			slices.Sort(days)
			it.Days = slices.Compact(days)
		}
		if it.Times < 0 || it.Times > 6 {
			return httpx.Errorf(http.StatusBadRequest, "times a week must be 1 to 6")
		}
		if it.Times > 0 {
			it.Days = nil
		}
		if len(it.Was) > maxWas {
			return httpx.Errorf(http.StatusBadRequest, "at most %d former names", maxWas)
		}
		for _, name := range it.Was {
			if len(name) > maxRoutineName {
				return httpx.Errorf(http.StatusBadRequest, "routine item names must be 1 to %d characters", maxRoutineName)
			}
		}
	}
	return nil
}
