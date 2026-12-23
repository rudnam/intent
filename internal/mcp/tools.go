package mcp

import (
	"context"
	"encoding/json"
	"fmt"
	"slices"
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
		"Today's pomodoros, the routine checklist with what's ticked, what the focus is on, and the pomodoro running now on the phone or the web, if any.",
		true, map[string]any{"today": todayProp}, []string{"today"}, getToday)
	add("get_history", "Recent mornings",
		"One entry per day for the last days, newest first: pomodoros, their label and the routine items left unticked. A day with nothing recorded says so. Also the routine items missed most on past days.",
		true, map[string]any{"today": todayProp, "days": map[string]any{"type": "integer", "minimum": 1, "maximum": 90, "description": "How many days back, today included (default 14)."}},
		[]string{"today"}, getHistory)
	add("set_focus_label", "Set what to focus on",
		`Changes what the user's pomodoros are on, e.g. "Full Stack Open". The phone and web pick it up on their next sync.`,
		false, map[string]any{"label": map[string]any{"type": "string", "maxLength": 200}}, []string{"label"}, setLabel)
	add("set_routine_done", "Tick routine items",
		"Ticks routine items as done (or not done, with done false) for a day, by name as get_today lists them. Use it only when the user says they did them.",
		false, map[string]any{
			"today": todayProp,
			"items": map[string]any{"type": "array", "items": map[string]any{"type": "string"}, "minItems": 1, "description": "Routine item names."},
			"done":  map[string]any{"type": "boolean", "description": "true to tick (the default), false to untick."},
		}, []string{"today", "items"}, setRoutineDone)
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
	add("get_alarm", "The alarm",
		"The phone's alarm for each weekday (Su to Sa, 24-hour local time, or off), its sound, when it rings next, the date skipped once if any, and whether the phone has the latest change yet.",
		true, map[string]any{}, nil, getAlarm)
	add("set_alarm", "Set the alarm",
		`Sets the alarm time on the given weekdays, or turns them off; other days keep theirs. The phone rings it once it has synced: on_phone in the result says whether it has yet.`,
		false, map[string]any{
			"days": map[string]any{"type": "array", "minItems": 1, "items": map[string]any{"type": "string", "enum": weekdays[:]},
				"description": `Which weekdays, e.g. ["Mo","Tu","We","Th","Fr"].`},
			"time": map[string]any{"type": "string", "description": `24-hour local time like "05:00", or "off".`},
		}, []string{"days", "time"}, setAlarm)
	add("skip_next_alarm", "Skip the next alarm",
		"Skips the next alarm once (it turns itself back on after that day), or with skip false undoes the skip.",
		false, map[string]any{"skip": map[string]any{"type": "boolean", "description": "true to skip, false to undo (default true)."}}, nil, skipAlarm)
	add("set_alarm_sound", "Set the alarm sound",
		`What the alarm rings with; every sound rises from quiet over 30 seconds. "phone" is the phone's own alarm sound; "marimba" (a dry marimba rising three notes), "bell" (one soft bell every two seconds) and "pulse" (two short soft beeps) are Intent's own.`,
		false, map[string]any{"sound": map[string]any{"type": "string", "enum": sync.Sounds}}, []string{"sound"}, setAlarmSound)
}

var weekdays = [7]string{"Su", "Mo", "Tu", "We", "Th", "Fr", "Sa"}

// alarm is the user's alarm and zone; the phone shares the alarm when it first syncs.
func (h *Handler) alarm(ctx context.Context, userID int64) (sync.Alarm, *time.Location, error) {
	loc, _, err := h.zone(ctx, userID)
	if err != nil {
		return sync.Alarm{}, nil, err
	}
	a, ok, err := sync.Doc[sync.Alarm](ctx, h.sync, userID, "alarm")
	if err != nil {
		return a, nil, err
	}
	if !ok || len(a.Alarms) != 7 {
		return a, nil, fail("the phone hasn't shared its alarm yet: open Intent on the phone, signed in, and try again")
	}
	return a, loc, nil
}

func describeAlarm(a sync.Alarm, loc *time.Location) map[string]any {
	week := make(map[string]string, 7)
	for i, m := range a.Alarms {
		week[weekdays[i]] = "off"
		if m != nil {
			week[weekdays[i]] = fmt.Sprintf("%02d:%02d", *m/60, *m%60)
		}
	}
	sound := a.Sound
	if sound == "" {
		sound = "phone"
	}
	out := map[string]any{"week": week, "sound": sound, "on_phone": a.OnPhone}
	if at, ok := a.Next(time.Now().In(loc)); ok {
		out["next"] = at.Format("Mon 2006-01-02 15:04")
	} else {
		out["next"] = "none: every day is off"
	}
	if a.Skip != "" {
		out["skipped"] = a.Skip
	}
	return out
}

func (h *Handler) saveAlarm(ctx context.Context, userID int64, a sync.Alarm, loc *time.Location) (any, error) {
	// Always after the stored one, so two changes in the same millisecond both land.
	a.UpdatedAt = max(time.Now().UnixMilli(), a.UpdatedAt+1)
	a.OnPhone = false
	kept, err := h.sync.PutAlarm(ctx, userID, a)
	if err != nil {
		return nil, err
	}
	return describeAlarm(kept, loc), nil
}

func getAlarm(ctx context.Context, h *Handler, userID int64, _ json.RawMessage) (any, error) {
	a, loc, err := h.alarm(ctx, userID)
	if err != nil {
		return nil, err
	}
	return describeAlarm(a, loc), nil
}

func setAlarm(ctx context.Context, h *Handler, userID int64, args json.RawMessage) (any, error) {
	var in struct {
		Days []string
		Time string
	}
	if err := json.Unmarshal(args, &in); err != nil || len(in.Days) == 0 {
		return nil, fail("arguments must be {days, time}")
	}
	var minutes *int
	if t := strings.TrimSpace(strings.ToLower(in.Time)); t != "off" {
		at, err := time.Parse("15:04", t)
		if err != nil {
			return nil, fail(`time must be like "05:00" or "off"`)
		}
		m := at.Hour()*60 + at.Minute()
		minutes = &m
	}
	a, loc, err := h.alarm(ctx, userID)
	if err != nil {
		return nil, err
	}
	for _, d := range in.Days {
		i := slices.Index(weekdays[:], d)
		if i < 0 {
			return nil, fail("days must be from Su Mo Tu We Th Fr Sa")
		}
		a.Alarms[i] = minutes
	}
	// As on the phone: changing a day undoes a skip.
	a.Skip = ""
	return h.saveAlarm(ctx, userID, a, loc)
}

func skipAlarm(ctx context.Context, h *Handler, userID int64, args json.RawMessage) (any, error) {
	in := struct{ Skip *bool }{}
	if len(args) > 0 {
		if err := json.Unmarshal(args, &in); err != nil {
			return nil, fail("arguments must be {skip}")
		}
	}
	a, loc, err := h.alarm(ctx, userID)
	if err != nil {
		return nil, err
	}
	return h.saveAlarm(ctx, userID, a.SkipNext(time.Now().In(loc), in.Skip == nil || *in.Skip), loc)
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
}

type routineOut struct {
	Name string `json:"name"`
	Done bool   `json:"done"`
	At   string `json:"at,omitempty"`
}

type dayOut struct {
	Day         string        `json:"day"`
	Recorded    bool          `json:"recorded"`
	Label       string        `json:"label,omitempty"`
	Finished    int           `json:"finished_pomodoros"`
	Pomodoros   []pomodoroOut `json:"pomodoros,omitempty"`
	RoutineLeft []string      `json:"routine_left,omitempty"`
}

// routine is the user's checklist, empty when they have none.
func routine(s sync.Settings) []sync.RoutineItem {
	if s.Routine == nil {
		return nil
	}
	return *s.Routine
}

// left is the names of the items not ticked on m.
func left(items []sync.RoutineItem, m *sync.Morning) []string {
	var out []string
	for _, it := range items {
		if !m.Routine[it.ID].Done {
			out = append(out, it.Name)
		}
	}
	return out
}

func describe(day string, m *sync.Morning, items []sync.RoutineItem, loc *time.Location) dayOut {
	out := dayOut{Day: day}
	if m == nil {
		return out
	}
	clock := func(ms int64) string { return time.UnixMilli(ms).In(loc).Format("15:04") }
	out.Recorded = true
	out.RoutineLeft = left(items, m)
	if m.Label != nil {
		out.Label = *m.Label
	}
	for _, p := range m.Pomodoros {
		if !counts(p) {
			continue
		}
		po := pomodoroOut{Start: clock(p.Start), Finished: p.End != nil}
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
	list, err := h.sync.Recent(ctx, userID, in.Today)
	if err != nil {
		return nil, err
	}
	var m *sync.Morning
	if len(list) > 0 && list[0].Day == in.Today {
		m = &list[0]
	}
	items := routine(settings)
	routineList := make([]routineOut, 0, len(items))
	for _, it := range items {
		r := routineOut{Name: it.Name}
		if m != nil {
			if t := m.Routine[it.ID]; t.Done {
				r.Done, r.At = true, time.UnixMilli(t.At).In(loc).Format("15:04")
			}
		}
		routineList = append(routineList, r)
	}
	day := describe(in.Today, m, items, loc)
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
	from := today.AddDate(0, 0, 1-in.Days).Format("2006-01-02")
	list, err := h.sync.Recent(ctx, userID, from)
	if err != nil {
		return nil, err
	}
	byDay := map[string]*sync.Morning{}
	for i := range list {
		byDay[list[i].Day] = &list[i]
	}
	days := make([]dayOut, 0, in.Days)
	missed := map[string]int{}
	past := 0
	for i := 0; i < in.Days; i++ {
		d := today.AddDate(0, 0, -i)
		day := d.Format("2006-01-02")
		out := describe(day, byDay[day], items, loc)
		out.Day = d.Format("Mon ") + day
		days = append(days, out)
		// Today isn't over, so only past mornings count as missed.
		if i > 0 && out.Recorded {
			past++
			for _, name := range out.RoutineLeft {
				missed[name]++
			}
		}
	}
	return map[string]any{"days": days, "most_missed": mostMissed(items, missed, past)}, nil
}

type missedOut struct {
	Name   string `json:"name"`
	Missed int    `json:"missed"`
	Of     int    `json:"of"`
}

// mostMissed is up to three items missed most on the past recorded mornings.
func mostMissed(items []sync.RoutineItem, missed map[string]int, of int) []missedOut {
	out := []missedOut{}
	for _, it := range items {
		if n := missed[it.Name]; n > 0 {
			out = append(out, missedOut{it.Name, n, of})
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
				return nil, fail("the user has no routine items yet; they add them in the phone app's settings")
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
		m := sync.Morning{Day: day, Pomodoros: []sync.Pomodoro{{Start: f.StartedAt, End: &end, Done: done}}}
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
	return describe(in.Day, &m, routine(settings), loc), nil
}

func setAlarmSound(ctx context.Context, h *Handler, userID int64, args json.RawMessage) (any, error) {
	var in struct{ Sound string }
	if err := json.Unmarshal(args, &in); err != nil || !slices.Contains(sync.Sounds, in.Sound) {
		return nil, fail("sound must be one of %s", strings.Join(sync.Sounds, ", "))
	}
	a, loc, err := h.alarm(ctx, userID)
	if err != nil {
		return nil, err
	}
	a.Sound = in.Sound
	return h.saveAlarm(ctx, userID, a, loc)
}
