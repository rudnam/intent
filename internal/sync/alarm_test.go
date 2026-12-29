package sync

import "testing"

func week(times ...*int) Alarm { return Alarm{Alarms: times} }

func TestAlarmValid(t *testing.T) {
	t.Parallel()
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
