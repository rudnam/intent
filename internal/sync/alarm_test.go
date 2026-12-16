package sync

import (
	"testing"
	"time"
)

func week(times ...*int) Alarm { return Alarm{Alarms: times} }

func TestAlarmNext(t *testing.T) {
	tokyo, _ := time.LoadLocation("Asia/Tokyo")
	five := ptr(5 * 60)
	// Weekdays at 5:00, weekends off.
	a := week(nil, five, five, five, five, five, nil)
	// Wednesday 16 Dec 2026, 22:00: Thursday 5:00.
	now := time.Date(2026, 12, 16, 22, 0, 0, 0, tokyo)
	at, ok := a.Next(now)
	if !ok || !at.Equal(time.Date(2026, 12, 17, 5, 0, 0, 0, tokyo)) {
		t.Fatalf("next = %v %v", at, ok)
	}
	// Friday after 5:00: Monday.
	at, _ = a.Next(time.Date(2026, 12, 18, 5, 0, 0, 0, tokyo))
	if at.Day() != 21 {
		t.Errorf("after Friday's = %v", at)
	}
	// Skipping Thursday's: Friday's.
	skipped := a.SkipNext(now, true)
	if skipped.Skip != "2026-12-17" {
		t.Fatalf("skip = %q", skipped.Skip)
	}
	if at, _ = skipped.Next(now); at.Day() != 18 {
		t.Errorf("with the skip = %v", at)
	}
	if a.SkipNext(now, false).Skip != "" {
		t.Errorf("undoing the skip kept it")
	}
	if _, ok := week(nil, nil, nil, nil, nil, nil, nil).Next(now); ok {
		t.Errorf("every day off still rings")
	}
}

func TestAlarmValid(t *testing.T) {
	five := ptr(300)
	for _, c := range []struct {
		a    Alarm
		want bool
	}{
		{week(five, five, five, five, five, five, five), true},
		{week(nil, nil, nil, nil, nil, nil, nil), true},
		{week(five, five), false},
		{week(ptr(24*60), nil, nil, nil, nil, nil, nil), false},
		{week(ptr(-1), nil, nil, nil, nil, nil, nil), false},
		{Alarm{Alarms: week(five, five, five, five, five, five, five).Alarms, Skip: "tomorrow"}, false},
		{Alarm{Alarms: week(five, five, five, five, five, five, five).Alarms, Sound: "bell"}, true},
		{Alarm{Alarms: week(five, five, five, five, five, five, five).Alarms, Sound: "siren"}, false},
	} {
		if got := c.a.Valid(); got != c.want {
			t.Errorf("Valid(%+v) = %v", c.a, got)
		}
	}
}
