package sync

import "strings"

// habitsVersion is the Settings.V of a device that knows how a habit is done
// (Times, Pomodoro and Was).
const habitsVersion = 2

// maxWas is how many former names a habit keeps.
const maxWas = 20

// DoneOn is whether the habit was done on m's day: ticked, or, for one done by
// pomodoros, a pomodoro on it that ran its full length. That is read from the
// pomodoros and not stored, so deleting one takes it back. Pomodoros name what
// they were on, so a renamed habit still knows those under its former names.
func (it RoutineItem) DoneOn(m *Morning) bool {
	if m == nil {
		return false
	}
	return m.Routine[it.ID].Done || it.finishedAt(m) != 0
}

// DoneAt is when the habit was done on m's day (epoch milliseconds), 0 if it wasn't.
func (it RoutineItem) DoneAt(m *Morning) int64 {
	if m == nil {
		return 0
	}
	if t := m.Routine[it.ID]; t.Done {
		return t.At
	}
	return it.finishedAt(m)
}

// finishedAt is when the first full pomodoro on the habit ended, 0 if there is none.
func (it RoutineItem) finishedAt(m *Morning) int64 {
	if !it.Pomodoro {
		return 0
	}
	for _, p := range m.Pomodoros {
		label := p.Label
		if label == "" && m.Label != nil {
			label = *m.Label
		}
		if p.Done && p.End != nil && it.named(label) {
			return *p.End
		}
	}
	return 0
}

func (it RoutineItem) named(label string) bool {
	same := func(name string) bool {
		return strings.EqualFold(strings.TrimSpace(name), strings.TrimSpace(label))
	}
	if same(it.Name) {
		return true
	}
	for _, name := range it.Was {
		if same(name) {
			return true
		}
	}
	return false
}

// keepRoutine carries over from the stored settings what the device that sent v
// doesn't know: the whole routine, or how its habits are done.
func keepRoutine(have, v Settings) Settings {
	if v.Routine == nil {
		v.Routine = have.Routine
		return v
	}
	if v.V >= habitsVersion || have.Routine == nil {
		return v
	}
	byID := map[string]RoutineItem{}
	for _, it := range *have.Routine {
		byID[it.ID] = it
	}
	items := make([]RoutineItem, len(*v.Routine))
	for i, it := range *v.Routine {
		if old, ok := byID[it.ID]; ok {
			it.Times, it.Pomodoro, it.Was = old.Times, old.Pomodoro, old.Was
			if it.Pomodoro && !it.named(old.Name) && len(it.Was) < maxWas {
				it.Was = append(append([]string{}, it.Was...), old.Name)
			}
		}
		items[i] = it
	}
	v.Routine = &items
	return v
}
