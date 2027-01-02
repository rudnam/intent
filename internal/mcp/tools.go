package mcp

import (
	"context"
	"encoding/json"
	"fmt"
	"sort"
	"strings"
	"time"

	"github.com/rudnam/intent/internal/sync"
)

type toolError struct{ msg string }

func (e *toolError) Error() string { return e.msg }

func fail(format string, a ...any) error { return &toolError{fmt.Sprintf(format, a...)} }

type tool struct {
	def map[string]any
	run func(ctx context.Context, h *Handler, userID int64, args json.RawMessage) (any, error)
}

var tools = map[string]tool{}
var toolList []map[string]any

func add(name, title, description string, readOnly bool, props map[string]any, required []string,
	run func(ctx context.Context, h *Handler, userID int64, args json.RawMessage) (any, error)) {
	schema := map[string]any{"type": "object", "properties": props}
	if len(required) > 0 {
		schema["required"] = required
	}
	def := map[string]any{
		"name": name, "title": title, "description": description, "inputSchema": schema,
		"annotations": map[string]any{"readOnlyHint": readOnly, "destructiveHint": name == "delete_pomodoros", "openWorldHint": false},
	}
	tools[name] = tool{def: def, run: run}
	toolList = append(toolList, def)
}

var todayProp = map[string]any{"type": "string", "description": "The user's local date, YYYY-MM-DD (days start at 04:00)."}

func init() {
	add("get_today", "Today's morning",
		"Today's pomodoros, the user's habits (routine) with what's done, and how often this week for habits that are a number of times a week, what the focus is on, and the pomodoro running now on the phone or the web, if any.",
		true, map[string]any{"today": todayProp}, []string{"today"}, getToday)
	add("get_history", "Recent mornings",
		"One entry per day for the last days, newest first: pomodoros, their label and the habits due that day and not done (routine_left). On a skipped day nothing was due. A day with nothing recorded says so. Also the habits missed most on past days, and week by week (Sunday to Saturday) how often each habit that is a number of times a week was done.",
		true, map[string]any{"today": todayProp, "days": map[string]any{"type": "integer", "minimum": 1, "maximum": 90, "description": "How many days back, today included (default 14)."}},
		[]string{"today"}, getHistory)
	add("set_focus_label", "Set what to focus on",
		`Changes what the user's pomodoros are on, e.g. "Full Stack Open". The phone and web pick it up on their next sync.`,
		false, map[string]any{"label": map[string]any{"type": "string", "maxLength": 200}}, []string{"label"}, setLabel)
	add("set_routine_done", "Tick habits",
		"Ticks habits (routine items) as done (or not done, with done false) for a day, by name as get_today lists them. Use it only when the user says they did them. A habit with by_pomodoro ticks itself when a full pomodoro on it ends, and only deleting that pomodoro takes it back.",
		false, map[string]any{
			"today": todayProp,
			"items": map[string]any{"type": "array", "items": map[string]any{"type": "string"}, "minItems": 1, "description": "Habit names."},
			"done":  map[string]any{"type": "boolean", "description": "true to tick (the default), false to untick."},
		}, []string{"today", "items"}, setRoutineDone)
	add("set_day_skipped", "Skip a day",
		"Skips a day, such as one the user spent out or resting: no habit is due on it, so none counts as missed. What they did that day still counts, and a habit that is a number of times a week still asks for as many. With skipped false the day counts again. Use it only when the user asks.",
		false, map[string]any{
			"day":     map[string]any{"type": "string", "description": "The local date to skip, YYYY-MM-DD (days start at 04:00)."},
			"skipped": map[string]any{"type": "boolean", "description": "true to skip it (the default), false to take that back."},
		}, []string{"day"}, setDaySkipped)
	add("stop_pomodoro", "Stop the timer",
		"Stops the pomodoro or break running now, on the phone or the web; a pomodoro cut short stays in the log for the time it ran. The device itself stops once it has synced: a web tab within about a minute, the phone at its next phase at the latest.",
		false, map[string]any{}, nil, stopPomodoro)
	add("delete_pomodoros", "Delete pomodoros",
		"Deletes pomodoros from a day for good, for example ones a forgotten timer recorded. Use it only when the user asks, for the ones they mean. Deleting the one running now also stops the timer.",
		false, map[string]any{
			"day": map[string]any{"type": "string", "description": "The local date they are on, YYYY-MM-DD (days start at 04:00)."},
			"starts": map[string]any{"type": "array", "items": map[string]any{"type": "string"}, "minItems": 1,
				"description": `Their start times as get_today and get_history list them, e.g. ["07:40","08:10"].`},
		}, []string{"day", "starts"}, deletePomodoros)
}

// zone is the user's time zone from their settings, or UTC.
func (h *Handler) zone(ctx context.Context, userID int64) (*time.Location, sync.Settings, error) {
	s, _, err := sync.Doc[sync.Settings](ctx, h.sync, userID, "settings")
	if err != nil {
		return nil, s, err
	}
	tz, err := h.sync.Zone(ctx, userID)
	if err != nil {
		return nil, s, err
	}
	loc, err := time.LoadLocation(tz)
	if err != nil || tz == "" {
		loc = time.UTC
	}
	return loc, s, nil
}

func parseDay(s string) (time.Time, error) {
	d, err := time.Parse("2006-01-02", s)
	if err != nil {
		return d, fail("today must be YYYY-MM-DD")
	}
	return d, nil
}

type pomodoroOut struct {
	Start    string `json:"start"`
	End      string `json:"end,omitempty"`
	Finished bool   `json:"finished"`
	Label    string `json:"label,omitempty"`
}

type routineOut struct {
	Name string `json:"name"`
	Done bool   `json:"done"`
	At   string `json:"at,omitempty"`
	// For a habit that is a number of times a week: how many, and how many so far this week.
	TimesAWeek int  `json:"times_a_week,omitempty"`
	ThisWeek   *int `json:"this_week,omitempty"`
	ByPomodoro bool `json:"by_pomodoro,omitempty"`
}

type dayOut struct {
	Day         string        `json:"day"`
	Recorded    bool          `json:"recorded"`
	Skipped     bool          `json:"skipped,omitempty"`
	Label       string        `json:"label,omitempty"`
	Finished    int           `json:"finished_pomodoros"`
	Pomodoros   []pomodoroOut `json:"pomodoros,omitempty"`
	RoutineLeft []string      `json:"routine_left,omitempty"`
}

// recorded is whether anything but the journal or a skip is on m: an evening's
// entry doesn't make a morning of the day.
func recorded(m *sync.Morning) bool {
	return m.Label != nil || len(m.Pomodoros) > 0 || len(m.Deleted) > 0 || len(m.Routine) > 0 || m.AlarmAt != nil || m.DismissedAt != nil || (m.Journal == nil && m.Skip == nil)
}

// routine is the user's checklist, empty when they have none.
func routine(s sync.Settings) []sync.RoutineItem {
	if s.Routine == nil {
		return nil
	}
	return *s.Routine
}

// isDue reports whether it is scheduled on day (YYYY-MM-DD). A habit that is a
// number of times a week is never due on one day.
func isDue(it sync.RoutineItem, day string) bool {
	if it.Times > 0 {
		return false
	}
	if len(it.Days) == 0 {
		return true
	}
	d, err := time.Parse("2006-01-02", day)
	if err != nil {
		return true
	}
	wd := int(d.Weekday())
	for _, x := range it.Days {
		if x == wd {
			return true
		}
	}
	return false
}

// left is the names of the items due on m.Day not ticked on m.
func left(items []sync.RoutineItem, m *sync.Morning) []string {
	var out []string
	for _, it := range items {
		if !isDue(it, m.Day) {
			continue
		}
		if !it.DoneOn(m) {
			out = append(out, it.Name)
		}
	}
	return out
}

func describe(day string, m *sync.Morning, s sync.Settings, loc *time.Location) dayOut {
	out := dayOut{Day: day, Skipped: m.Skipped()}
	if m == nil || !recorded(m) {
		return out
	}
	clock := func(ms int64) string { return time.UnixMilli(ms).In(loc).Format("15:04") }
	out.Recorded = true
	if !out.Skipped {
		out.RoutineLeft = left(routine(s), m)
	}
	if m.Label != nil {
		out.Label = *m.Label
	}
	for _, p := range m.Pomodoros {
		if !counts(p) {
			continue
		}
		po := pomodoroOut{Start: clock(p.Start), Finished: p.End != nil, Label: p.Label}
		if po.Label == "" && m.Label != nil {
			po.Label = *m.Label
		}
		if p.End != nil {
			po.End = clock(*p.End)
			out.Finished++
		}
		out.Pomodoros = append(out.Pomodoros, po)
	}
	return out
}

func getToday(ctx context.Context, h *Handler, userID int64, args json.RawMessage) (any, error) {
	var in struct{ Today string }
	if err := json.Unmarshal(args, &in); err != nil {
		return nil, fail("arguments must be {today}")
	}
	if _, err := parseDay(in.Today); err != nil {
		return nil, err
	}
	loc, settings, err := h.zone(ctx, userID)
	if err != nil {
		return nil, err
	}
	today, _ := parseDay(in.Today)
	list, err := h.sync.Recent(ctx, userID, weekStart(today).Format(dayLayout))
	if err != nil {
		return nil, err
	}
	var m *sync.Morning
	for i := range list {
		if list[i].Day == in.Today {
			m = &list[i]
		}
	}
	items := routine(settings)
	routineList := make([]routineOut, 0, len(items))
	for _, it := range items {
		r := routineOut{Name: it.Name, TimesAWeek: it.Times, ByPomodoro: it.Pomodoro}
		if at := it.DoneAt(m); at != 0 {
			r.Done, r.At = true, time.UnixMilli(at).In(loc).Format("15:04")
		}
		if it.Times > 0 {
			n := 0
			for i := range list {
				if list[i].Day <= in.Today && it.DoneOn(&list[i]) {
					n++
				}
			}
			r.ThisWeek = &n
		}
		routineList = append(routineList, r)
	}
	day := describe(in.Today, m, settings, loc)
	day.RoutineLeft = nil // the routine below says it all
	out := map[string]any{"today": day, "routine": routineList, "focus_label": settings.Label, "pomodoro_minutes": settings.FocusMinutes}
	if f, ok, err := sync.Doc[sync.Focus](ctx, h.sync, userID, "focus"); err != nil {
		return nil, err
	} else if ok && f.Phase != "idle" && (f.Paused || time.UnixMilli(f.EndsAt).After(time.Now())) {
		running := map[string]any{"phase": f.Phase, "on": f.Device, "number": f.Number, "paused": f.Paused}
		if !f.Paused {
			running["ends"] = time.UnixMilli(f.EndsAt).In(loc).Format("15:04")
		}
		out["running"] = running
	}
	return out, nil
}

func getHistory(ctx context.Context, h *Handler, userID int64, args json.RawMessage) (any, error) {
	var in struct {
		Today string
		Days  int
	}
	if err := json.Unmarshal(args, &in); err != nil {
		return nil, fail("arguments must be {today, days}")
	}
	today, err := parseDay(in.Today)
	if err != nil {
		return nil, err
	}
	if in.Days == 0 {
		in.Days = 14
	}
	if in.Days < 1 || in.Days > 90 {
		return nil, fail("days must be 1 to 90")
	}
	loc, settings, err := h.zone(ctx, userID)
	if err != nil {
		return nil, err
	}
	items := routine(settings)
	first := weekStart(today.AddDate(0, 0, 1-in.Days))
	list, err := h.sync.Recent(ctx, userID, first.Format(dayLayout))
	if err != nil {
		return nil, err
	}
	byDay := map[string]*sync.Morning{}
	for i := range list {
		byDay[list[i].Day] = &list[i]
	}
	days := make([]dayOut, 0, in.Days)
	missed, due := map[string]int{}, map[string]int{}
	for i := 0; i < in.Days; i++ {
		d := today.AddDate(0, 0, -i)
		day := d.Format("2006-01-02")
		out := describe(day, byDay[day], settings, loc)
		out.Day = d.Format("Mon ") + day
		days = append(days, out)
		// Today isn't over, so only past mornings count as missed.
		if i > 0 && out.Recorded && !out.Skipped {
			for _, it := range items {
				if isDue(it, day) {
					due[it.Name]++
				}
			}
			for _, name := range out.RoutineLeft {
				missed[name]++
			}
		}
	}
	res := map[string]any{"days": days, "most_missed": mostMissed(items, missed, due)}
	if weeks := weekly(items, byDay, first, today); len(weeks) > 0 {
		res["weekly_habits"] = weeks
	}
	return res, nil
}

const dayLayout = "2006-01-02"

// weekStart is the Sunday that starts d's week, as in the apps.
func weekStart(d time.Time) time.Time { return d.AddDate(0, 0, -int(d.Weekday())) }

type weekOut struct {
	Of   string `json:"week_of"`
	Done int    `json:"done"`
}

type weeklyOut struct {
	Name       string    `json:"name"`
	TimesAWeek int       `json:"times_a_week"`
	Weeks      []weekOut `json:"weeks"`
}

// weekly is how often each habit that is a number of times a week was done, by
// week from the one starting on first to today's, newest first.
func weekly(items []sync.RoutineItem, byDay map[string]*sync.Morning, first, today time.Time) []weeklyOut {
	var out []weeklyOut
	for _, it := range items {
		if it.Times == 0 {
			continue
		}
		w := weeklyOut{Name: it.Name, TimesAWeek: it.Times}
		for start := weekStart(today); !start.Before(first); start = start.AddDate(0, 0, -7) {
			n := 0
			for d := start; d.Before(start.AddDate(0, 0, 7)) && !d.After(today); d = d.AddDate(0, 0, 1) {
				if it.DoneOn(byDay[d.Format(dayLayout)]) {
					n++
				}
			}
			w.Weeks = append(w.Weeks, weekOut{start.Format(dayLayout), n})
		}
		out = append(out, w)
	}
	return out
}

type missedOut struct {
	Name   string `json:"name"`
	Missed int    `json:"missed"`
	Of     int    `json:"of"`
}

// mostMissed is up to three habits missed most, of the past recorded days each was due on.
func mostMissed(items []sync.RoutineItem, missed, due map[string]int) []missedOut {
	out := []missedOut{}
	for _, it := range items {
		if n := missed[it.Name]; n > 0 {
			out = append(out, missedOut{it.Name, n, due[it.Name]})
		}
	}
	sort.SliceStable(out, func(i, j int) bool { return out[i].Missed > out[j].Missed })
	if len(out) > 3 {
		out = out[:3]
	}
	return out
}

func setRoutineDone(ctx context.Context, h *Handler, userID int64, args json.RawMessage) (any, error) {
	var in struct {
		Today string
		Items []string
		Done  *bool
	}
	if err := json.Unmarshal(args, &in); err != nil {
		return nil, fail("arguments must be {today, items, done}")
	}
	if _, err := parseDay(in.Today); err != nil {
		return nil, err
	}
	if len(in.Items) == 0 {
		return nil, fail("items must name at least one routine item")
	}
	done := in.Done == nil || *in.Done
	_, settings, err := h.zone(ctx, userID)
	if err != nil {
		return nil, err
	}
	items := routine(settings)
	byName := map[string]string{}
	names := make([]string, 0, len(items))
	for _, it := range items {
		byName[strings.ToLower(strings.TrimSpace(it.Name))] = it.ID
		names = append(names, it.Name)
	}
	now := time.Now().UnixMilli()
	ticks := map[string]sync.Tick{}
	for _, name := range in.Items {
		id, ok := byName[strings.ToLower(strings.TrimSpace(name))]
		if !ok {
			if len(names) == 0 {
				return nil, fail("the user has no routine items yet; they add them in the app")
			}
			return nil, fail("no routine item %q; the items are: %s", name, strings.Join(names, ", "))
		}
		ticks[id] = sync.Tick{Done: done, At: now}
	}
	if _, err := h.sync.PutMorning(ctx, userID, sync.Morning{Day: in.Today, Pomodoros: []sync.Pomodoro{}, Routine: ticks}); err != nil {
		return nil, err
	}
	return getToday(ctx, h, userID, json.RawMessage(`{"today":"`+in.Today+`"}`))
}

func setDaySkipped(ctx context.Context, h *Handler, userID int64, args json.RawMessage) (any, error) {
	var in struct {
		Day     string
		Skipped *bool
	}
	if err := json.Unmarshal(args, &in); err != nil {
		return nil, fail("arguments must be {day, skipped}")
	}
	if _, err := time.Parse(dayLayout, in.Day); err != nil {
		return nil, fail("day must be YYYY-MM-DD")
	}
	loc, settings, err := h.zone(ctx, userID)
	if err != nil {
		return nil, err
	}
	skip := sync.Tick{Done: in.Skipped == nil || *in.Skipped, At: time.Now().UnixMilli()}
	m, err := h.sync.PutMorning(ctx, userID, sync.Morning{Day: in.Day, Skip: &skip})
	if err != nil {
		return nil, err
	}
	return describe(in.Day, &m, settings, loc), nil
}

func setLabel(ctx context.Context, h *Handler, userID int64, args json.RawMessage) (any, error) {
	var in struct{ Label string }
	if err := json.Unmarshal(args, &in); err != nil {
		return nil, fail("arguments must be {label}")
	}
	label := strings.TrimSpace(in.Label)
	if label == "" || len(label) > 200 {
		return nil, fail("label must be 1 to 200 characters")
	}
	_, s, err := h.zone(ctx, userID)
	if err != nil {
		return nil, err
	}
	if s.FocusMinutes == 0 {
		s.FocusMinutes, s.BreakMinutes = 25, 5
	}
	s.Label = label
	s.UpdatedAt = time.Now().UnixMilli()
	if _, err := h.sync.PutSettings(ctx, userID, s); err != nil {
		return nil, err
	}
	return map[string]string{"focus_label": label}, nil
}

// minCountedMS is how long a pomodoro stopped early must have run to count.
const minCountedMS = 60_000

// counts is as in the apps: one stopped early counts like any other, just
// shorter, unless it was stopped within its first minute (a slip).
func counts(p sync.Pomodoro) bool {
	return p.Done || p.End == nil || *p.End-p.Start >= minCountedMS
}

func stopPomodoro(ctx context.Context, h *Handler, userID int64, _ json.RawMessage) (any, error) {
	loc, _, err := h.zone(ctx, userID)
	if err != nil {
		return nil, err
	}
	f, ok, err := h.sync.StopFocus(ctx, userID)
	if err != nil {
		return nil, err
	}
	if !ok {
		return nil, fail("no pomodoro is running")
	}
	out := map[string]any{"stopped": f.Phase, "on": f.Device}
	if f.Phase == "focus" {
		// It ran until now, or to its end if the device hasn't said so yet.
		end := time.Now().UnixMilli()
		done := !f.Paused && end >= f.EndsAt
		if done {
			end = f.EndsAt
		}
		day := time.UnixMilli(f.StartedAt).Add(-4 * time.Hour).In(loc).Format("2006-01-02")
		m := sync.Morning{Day: day, Pomodoros: []sync.Pomodoro{{Start: f.StartedAt, End: &end, Done: done, Label: f.Label}}}
		if _, err := h.sync.PutMorning(ctx, userID, m); err != nil {
			return nil, err
		}
		out["started"] = time.UnixMilli(f.StartedAt).In(loc).Format("15:04")
	}
	return out, nil
}

func deletePomodoros(ctx context.Context, h *Handler, userID int64, args json.RawMessage) (any, error) {
	var in struct {
		Day    string
		Starts []string
	}
	if err := json.Unmarshal(args, &in); err != nil || len(in.Starts) == 0 {
		return nil, fail("arguments must be {day, starts}")
	}
	if _, err := time.Parse("2006-01-02", in.Day); err != nil {
		return nil, fail("day must be YYYY-MM-DD")
	}
	loc, settings, err := h.zone(ctx, userID)
	if err != nil {
		return nil, err
	}
	list, err := h.sync.Recent(ctx, userID, in.Day)
	if err != nil {
		return nil, err
	}
	byTime := map[string][]int64{}
	var times []string
	if len(list) > 0 && list[0].Day == in.Day {
		for _, p := range list[0].Pomodoros {
			if counts(p) {
				t := time.UnixMilli(p.Start).In(loc).Format("15:04")
				byTime[t] = append(byTime[t], p.Start)
				times = append(times, t)
			}
		}
	}
	if len(times) == 0 {
		return nil, fail("no pomodoros on %s", in.Day)
	}
	var gone []int64
	for _, s := range in.Starts {
		at, err := time.Parse("15:04", strings.TrimSpace(s))
		if err != nil {
			return nil, fail(`starts must be times like "07:40"`)
		}
		starts, ok := byTime[at.Format("15:04")]
		if !ok {
			// Nothing is deleted unless every one is found.
			return nil, fail("no pomodoro started at %s on %s; they started at %s", s, in.Day, strings.Join(times, ", "))
		}
		gone = append(gone, starts...)
	}
	m, err := h.sync.PutMorning(ctx, userID, sync.Morning{Day: in.Day, Deleted: gone})
	if err != nil {
		return nil, err
	}
	return describe(in.Day, &m, settings, loc), nil
}
