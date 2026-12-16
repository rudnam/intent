package sync

import "testing"

func ptr[T any](v T) *T { return &v }

func TestMergeKeepsBothDevicesPomodoros(t *testing.T) {
	phone := Morning{Day: "2026-12-16", Pomodoros: []Pomodoro{{Start: 100, End: ptr[int64](200), Done: true}, {Start: 300}}}
	web := Morning{Day: "2026-12-16", Pomodoros: []Pomodoro{{Start: 300, End: ptr[int64](400), Done: true}, {Start: 500}}}
	got := Merge(phone, web)
	if len(got.Pomodoros) != 3 {
		t.Fatalf("want 3 pomodoros, got %+v", got.Pomodoros)
	}
	if p := got.Pomodoros[1]; p.Start != 300 || !p.Done {
		t.Errorf("the finished copy should win: %+v", p)
	}
	// An older copy without the end doesn't undo it.
	again := Merge(got, Morning{Pomodoros: []Pomodoro{{Start: 300}}})
	if !again.Pomodoros[1].Done {
		t.Errorf("an unfinished copy replaced a finished pomodoro")
	}
}

func TestMergeRoutineLaterChangeWins(t *testing.T) {
	have := Morning{Routine: map[string]Tick{"a": {Done: true, At: 10}, "b": {Done: true, At: 10}}}
	// A device that never saw the routine sends pomodoros only.
	got := Merge(have, Morning{Pomodoros: []Pomodoro{{Start: 30}}})
	if !got.Routine["a"].Done || !got.Routine["b"].Done {
		t.Fatalf("a write without ticks erased them: %+v", got.Routine)
	}
	// An untick made later wins; an older tick doesn't undo it.
	got = Merge(got, Morning{Routine: map[string]Tick{"a": {Done: false, At: 20}, "c": {Done: true, At: 5}}})
	got = Merge(got, Morning{Routine: map[string]Tick{"a": {Done: true, At: 15}}})
	if got.Routine["a"].Done || !got.Routine["b"].Done || !got.Routine["c"].Done {
		t.Errorf("routine = %+v", got.Routine)
	}
	if have.Routine["a"].At != 10 {
		t.Errorf("merge changed the stored copy: %+v", have.Routine)
	}
}

func TestMergeKeepsFirstLabel(t *testing.T) {
	got := Merge(Morning{Label: ptr("CS50x")}, Morning{Label: ptr("Anki")})
	if *got.Label != "CS50x" {
		t.Errorf("label = %q", *got.Label)
	}
}
