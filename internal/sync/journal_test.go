package sync

import "testing"

func TestMergeJournal(t *testing.T) {
	t.Parallel()
	entry := func(text string, at int64, by string) *Journal { return &Journal{Text: text, At: at, By: by} }
	edit := func(text string, at, base int64, by string) *Journal {
		return &Journal{Text: text, At: at, By: by, Base: &base}
	}
	for name, c := range map[string]struct {
		have, in *Journal
		text     string
		at       int64
	}{
		"nothing sent keeps the entry":                    {entry("a", 5, "phone"), nil, "a", 5},
		"the first entry":                                 {nil, edit("a", 5, 0, "phone"), "a", 5},
		"an edit of the latest replaces it":               {entry("long text", 5, "phone"), edit("short", 9, 5, "web"), "short", 9},
		"clearing it works too":                           {entry("a", 5, "phone"), edit("", 9, 5, "web"), "", 9},
		"a slow clock still moves the version on":         {entry("a", 50, "phone"), edit("b", 9, 50, "web"), "b", 51},
		"sent twice":                                      {entry("a", 5, "phone"), edit("a", 5, 0, "phone"), "a", 5},
		"typing on after a lost answer":                   {entry("one two", 5, "phone"), edit("one three", 9, 0, "phone"), "one three", 9},
		"an old retry":                                    {entry("one three", 9, "phone"), edit("one two", 5, 0, "phone"), "one three", 9},
		"two devices offline keep both":                   {entry("phone's", 5, "phone"), edit("web's", 9, 0, "web"), "phone's\n\nweb's", 10},
		"both kept, sent again":                           {entry("phone's\n\nweb's", 10, ""), edit("web's", 9, 0, "web"), "phone's\n\nweb's", 10},
		"the longer when it has the other in it":          {entry("a", 5, "phone"), edit("a and b", 9, 1, "web"), "a and b", 10},
		"an unedited older copy changes nothing":          {entry("new", 9, "web"), entry("old", 5, "phone"), "new", 9},
		"a copy from another account keeps both, not one": {entry("a", 5, "web"), entry("b", 9, "phone"), "a\n\nb", 10},
	} {
		got := Merge(Morning{Journal: c.have}, Morning{Journal: c.in}).Journal
		if got.Text != c.text || got.At != c.at || got.Base != nil {
			t.Errorf("%s: got %+v", name, got)
		}
	}
	a, b := entry("same", 5, "phone"), edit("same", 9, 0, "web")
	a.Tomorrow, b.Tomorrow = "Ex 2.6", "Laundry"
	if got := mergeJournal(a, b); got.Text != "same" || got.Tomorrow != "Ex 2.6 / Laundry" {
		t.Errorf("tomorrow = %+v", got)
	}
}

func TestMergeMood(t *testing.T) {
	t.Parallel()
	mood := func(n int) *int { return &n }
	base := func(n int64) *int64 { return &n }
	have := &Journal{Text: "a", Mood: mood(4), At: 5, By: "phone"}
	for name, c := range map[string]struct {
		in   Journal
		want int
	}{
		"a new choice":                          {Journal{Text: "a", Mood: mood(2), At: 9, By: "web", Base: base(5)}, 2},
		"taken back":                            {Journal{Text: "a", Mood: mood(0), At: 9, By: "web", Base: base(5)}, 0},
		"a device that doesn't know it":         {Journal{Text: "ab", At: 9, By: "web", Base: base(5)}, 4},
		"chosen unseen by the other":            {Journal{Text: "b", Mood: mood(1), At: 9, By: "web", Base: base(0)}, 1},
		"chosen unseen, same text":              {Journal{Text: "a", Mood: mood(1), At: 9, By: "web", Base: base(0)}, 1},
		"written unseen by the other, no mood":  {Journal{Text: "b", Mood: mood(0), At: 9, By: "web", Base: base(0)}, 4},
		"written unseen by one that lacks mood": {Journal{Text: "b", At: 9, By: "web", Base: base(0)}, 4},
		"an old copy":                           {Journal{Text: "a", Mood: mood(1), At: 3, By: "web"}, 4},
	} {
		if got := mergeJournal(have, &c.in); moodOf(got.Mood) != c.want {
			t.Errorf("%s: mood = %d", name, moodOf(got.Mood))
		}
	}
	if checkJournal(&Journal{Mood: mood(6)}) == nil {
		t.Error("a mood of 6 passed")
	}
}
