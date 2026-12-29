package sync

import "testing"

func ptr[T any](v T) *T { return &v }

func TestMergeKeepsBothDevicesPomodoros(t *testing.T) {
	t.Parallel()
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
	t.Parallel()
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
	t.Parallel()
	got := Merge(Morning{Label: ptr("CS50x")}, Morning{Label: ptr("Anki")})
	if *got.Label != "CS50x" {
		t.Errorf("label = %q", *got.Label)
	}
}

func TestMergeDeletedStaysDeleted(t *testing.T) {
	t.Parallel()
	have := Morning{Pomodoros: []Pomodoro{{Start: 1, End: ptr(int64(2)), Done: true}, {Start: 5}}}
	out := Merge(have, Morning{Deleted: []int64{5, 1, 5}})
	if len(out.Pomodoros) != 0 || len(out.Deleted) != 2 {
		t.Fatalf("got %+v", out)
	}
	// A device that hasn't heard sends it again, now finished.
	out = Merge(out, Morning{Pomodoros: []Pomodoro{{Start: 5, End: ptr(int64(9)), Done: true}, {Start: 10}}})
	if len(out.Pomodoros) != 1 || out.Pomodoros[0].Start != 10 || len(out.Deleted) != 2 {
		t.Errorf("got %+v", out)
	}
}

func TestStoppedRunStaysStopped(t *testing.T) {
	t.Parallel()
	have := Focus{Phase: "idle", Run: 100, Stopped: 100, UpdatedAt: 5}
	if got := keepStopped(have, Focus{Phase: "break", Run: 100, UpdatedAt: 9}); got != have {
		t.Errorf("the stopped run came back: %+v", got)
	}
	if got := keepStopped(have, Focus{Phase: "focus", Run: 200, UpdatedAt: 9}); got.Phase != "focus" || got.Stopped != 100 {
		t.Errorf("a new run must start: %+v", got)
	}
}

func TestMergePreservesPomodoroLabel(t *testing.T) {
	t.Parallel()
	have := Morning{Day: "2026-12-29", Pomodoros: []Pomodoro{{Start: 100, Label: "Intent app"}}}
	got := Merge(have, Morning{Day: "2026-12-29", Pomodoros: []Pomodoro{{Start: 100, End: ptr[int64](200), Done: true}}})
	if len(got.Pomodoros) != 1 || got.Pomodoros[0].Label != "Intent app" || !got.Pomodoros[0].Done {
		t.Fatalf("expected label preserved on winning pomodoro: %+v", got.Pomodoros)
	}
	// If the earlier copy had no label and the incoming unfinished copy has one, keep it.
	have2 := Morning{Day: "2026-12-29", Pomodoros: []Pomodoro{{Start: 100, End: ptr[int64](200), Done: true}}}
	got2 := Merge(have2, Morning{Day: "2026-12-29", Pomodoros: []Pomodoro{{Start: 100, Label: "Reading"}}})
	if got2.Pomodoros[0].Label != "Reading" || !got2.Pomodoros[0].Done {
		t.Fatalf("expected incoming label kept on existing winning pomodoro: %+v", got2.Pomodoros)
	}
}

func TestCheckRoutinePartAndDays(t *testing.T) {
	t.Parallel()
	items := []RoutineItem{
		{ID: "a", Name: "Stretch", Part: "morning", Days: []int{5, 1, 3, 1}},
		{ID: "b", Name: "Walk", Part: "day"},
		{ID: "c", Name: "Read", Part: "evening"},
		{ID: "d", Name: "Legacy"},
	}
	if err := checkRoutine(&items); err != nil {
		t.Fatalf("valid routine rejected: %v", err)
	}
	if len(items[0].Days) != 3 || items[0].Days[0] != 1 || items[0].Days[1] != 3 || items[0].Days[2] != 5 {
		t.Errorf("expected sorted deduplicated days [1 3 5], got %v", items[0].Days)
	}
	badPart := []RoutineItem{{ID: "a", Name: "X", Part: "midnight"}}
	if err := checkRoutine(&badPart); err == nil {
		t.Errorf("expected invalid part error")
	}
	badDay := []RoutineItem{{ID: "a", Name: "X", Days: []int{7}}}
	if err := checkRoutine(&badDay); err == nil {
		t.Errorf("expected invalid day error")
	}
}
