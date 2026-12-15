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

func TestMergeWalkLatestChangeWins(t *testing.T) {
	have := Morning{WalkStart: ptr[int64](10), WalkEnd: ptr[int64](20), WalkAt: 20}
	// A device that never saw the walk sends pomodoros with no walk.
	got := Merge(have, Morning{Pomodoros: []Pomodoro{{Start: 30}}})
	if got.WalkStart == nil || got.WalkEnd == nil {
		t.Fatalf("a write without walk changes erased the walk: %+v", got)
	}
	// Skipping later clears it.
	got = Merge(got, Morning{WalkSkipped: true, WalkAt: 40})
	if !got.WalkSkipped || got.WalkStart != nil {
		t.Errorf("the later skip should win: %+v", got)
	}
}

func TestMergeKeepsFirstLabel(t *testing.T) {
	got := Merge(Morning{Label: ptr("CS50x")}, Morning{Label: ptr("Anki")})
	if *got.Label != "CS50x" {
		t.Errorf("label = %q", *got.Label)
	}
}

func TestMergeKeepsUnstampedWalk(t *testing.T) {
	start, end := int64(100), int64(200)
	got := Merge(Morning{Day: "2026-12-10"}, Morning{Day: "2026-12-10", WalkStart: &start, WalkEnd: &end})
	if got.WalkStart == nil || *got.WalkStart != start || got.WalkEnd == nil || *got.WalkEnd != end {
		t.Fatalf("walk lost: %+v", got)
	}
	// An unstamped walk doesn't replace one the server already has.
	other := int64(150)
	got = Merge(Morning{Day: "2026-12-10", WalkStart: &other}, Morning{Day: "2026-12-10", WalkStart: &start})
	if *got.WalkStart != other {
		t.Fatalf("walk replaced: %+v", got)
	}
}
