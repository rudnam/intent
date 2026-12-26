package sync

import "testing"

func TestMergeJournal(t *testing.T) {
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
