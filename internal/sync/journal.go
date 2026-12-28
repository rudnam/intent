package sync

import (
	"net/http"
	"strings"
	"unicode/utf8"

	"github.com/rudnam/intent/internal/httpx"
)

// Journal is what the person wrote about a day: one entry of plain text, and
// how the day felt.
type Journal struct {
	Text string `json:"text"`
	// Tomorrow is what to do first the next morning, from devices that still
	// ask for it.
	Tomorrow string `json:"tomorrow,omitempty"`
	// Mood is 1 (awful) to 5 (great), or 0 once taken back. Nil, from a
	// device that doesn't know it, means no change.
	Mood *int `json:"mood,omitempty"`
	// At is the entry's version: when it was last changed (epoch
	// milliseconds), and always later than the version it was changed from.
	At int64 `json:"at"`
	// By is the app instance that wrote this version.
	By string `json:"by,omitempty"`
	// Base is the version an edit was made from, 0 for a new entry. Only
	// devices send it; nil is a copy that wasn't edited since it last synced.
	Base *int64 `json:"base,omitempty"`
}

// The apps stop at 20,000 characters; joining two versions may go past that.
const (
	maxJournal  = 100_000
	maxTomorrow = 2_000
)

func checkJournal(j *Journal) error {
	if j == nil {
		return nil
	}
	if utf8.RuneCountInString(j.Text) > maxJournal || utf8.RuneCountInString(j.Tomorrow) > maxTomorrow || len(j.By) > 64 {
		return httpx.Errorf(http.StatusBadRequest, "journal entry too long")
	}
	if j.Mood != nil && (*j.Mood < 0 || *j.Mood > 5) {
		return httpx.Errorf(http.StatusBadRequest, "mood must be 0 to 5")
	}
	return nil
}

// mergeJournal combines the entry the server has with the one a device sends.
// An edit of the server's version replaces it. An edit of an older one was made
// without seeing what changed since, so both texts are kept, with the mood it chose.
func mergeJournal(have, in *Journal) *Journal {
	if in == nil {
		return have
	}
	next := *in
	next.Base = nil
	if have == nil {
		return &next
	}
	if next.Mood == nil {
		next.Mood = have.Mood
	}
	edited := in.Base != nil
	switch {
	case in.At == have.At && in.By == have.By:
		return have // sent again
	case edited && *in.Base == have.At:
		next.At = max(in.At, have.At+1)
		return &next
	case edited && in.By != "" && in.By == have.By:
		// Its own earlier version, whose answer it never got.
		if in.At > have.At {
			return &next
		}
		return have
	case !edited && in.At <= have.At:
		return have
	}
	text, tomorrow := join(have.Text, in.Text, "\n\n"), join(have.Tomorrow, in.Tomorrow, " / ")
	mood := next.Mood
	if mood != nil && *mood == 0 {
		mood = have.Mood // the other device's choice, rather than none
	}
	if text == have.Text && tomorrow == have.Tomorrow && moodOf(mood) == moodOf(have.Mood) {
		return have
	}
	return &Journal{Text: text, Tomorrow: tomorrow, Mood: mood, At: max(have.At, in.At) + 1}
}

func moodOf(m *int) int {
	if m == nil {
		return 0
	}
	return *m
}

// join keeps both texts, or the longer when it already has the other in it.
func join(a, b, sep string) string {
	switch {
	case strings.Contains(a, b):
		return a
	case strings.Contains(b, a):
		return b
	}
	return a + sep + b
}
