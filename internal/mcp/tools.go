package mcp

import (
	"context"
	"encoding/json"
	"fmt"
	"slices"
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
		"annotations": map[string]any{"readOnlyHint": readOnly, "destructiveHint": false, "openWorldHint": false},
	}
	tools[name] = tool{def: def, run: run}
	toolList = append(toolList, def)
}

var todayProp = map[string]any{"type": "string", "description": "The user's local date, YYYY-MM-DD (days start at 04:00)."}

func init() {
	add("get_today", "Today's morning",
		"Today's walk and pomodoros, what the focus is on, and the pomodoro running now on the phone or the web, if any.",
		true, map[string]any{"today": todayProp}, []string{"today"}, getToday)
	add("get_history", "Recent mornings",
		"One entry per day for the last days, newest first: walk times, pomodoros and their label. A day with nothing recorded says so.",
		true, map[string]any{"today": todayProp, "days": map[string]any{"type": "integer", "minimum": 1, "maximum": 90, "description": "How many days back, today included (default 14)."}},
		[]string{"today"}, getHistory)
	add("set_focus_label", "Set what to focus on",
		`Changes what the user's pomodoros are on, e.g. "Full Stack Open". The phone and web pick it up on their next sync.`,
		false, map[string]any{"label": map[string]any{"type": "string", "maxLength": 200}}, []string{"label"}, setLabel)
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
	a.UpdatedAt = time.Now().UnixMilli()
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

type dayOut struct {
	Day       string        `json:"day"`
	Recorded  bool          `json:"recorded"`
	Walk      string        `json:"walk,omitempty"`
	Label     string        `json:"label,omitempty"`
	Finished  int           `json:"finished_pomodoros"`
	Pomodoros []pomodoroOut `json:"pomodoros,omitempty"`
}

func describe(day string, m *sync.Morning, loc *time.Location) dayOut {
	out := dayOut{Day: day}
	if m == nil {
		return out
	}
	clock := func(ms int64) string { return time.UnixMilli(ms).In(loc).Format("15:04") }
	out.Recorded = true
	switch {
	case m.WalkSkipped:
		out.Walk = "skipped"
	case m.WalkStart != nil && m.WalkEnd != nil:
		out.Walk = clock(*m.WalkStart) + "–" + clock(*m.WalkEnd)
	case m.WalkStart != nil:
		out.Walk = "since " + clock(*m.WalkStart)
	}
	if m.Label != nil {
		out.Label = *m.Label
	}
	for _, p := range m.Pomodoros {
		// As in the apps: one stopped early counts like any other, just
		// shorter, unless it was stopped within its first minute (a slip).
		if !p.Done && p.End != nil && *p.End-p.Start < minCountedMS {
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
	out := map[string]any{"today": describe(in.Today, m, loc), "focus_label": settings.Label, "pomodoro_minutes": settings.FocusMinutes}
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
	loc, _, err := h.zone(ctx, userID)
	if err != nil {
		return nil, err
	}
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
	for i := 0; i < in.Days; i++ {
		d := today.AddDate(0, 0, -i)
		day := d.Format("2006-01-02")
		out := describe(day, byDay[day], loc)
		out.Day = d.Format("Mon ") + day
		days = append(days, out)
	}
	return map[string]any{"days": days}, nil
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
