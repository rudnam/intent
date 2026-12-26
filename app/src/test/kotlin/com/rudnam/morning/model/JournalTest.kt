package com.rudnam.morning.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class JournalTest {
    @Test fun anEditKeepsTheVersionItWasMadeFrom() {
        val first = Journal.edit(null, "a", "", 10)
        assertEquals(10L to 0L, first.at to first.base)
        val more = Journal.edit(first, "ab", "", 5) // a clock that went back
        assertEquals(11L to 0L, more.at to more.base)
        assertEquals(11L, Journal.edit(more.copy(base = null), "abc", "", 20).base)
        val m = Morning("2026-12-15", journal = first)
        assertSame(m, m.write("a", "", 99))
    }

    @Test fun aChangeFromElsewhereKeepsWhatWasTypedHere() {
        assertEquals("b", Journal.rebase("a", "b", "a", "|"))
        assertEquals("a more", Journal.rebase("a", "a", "a more", "|"))
        assertEquals("", Journal.rebase("a", "a", "", "|"))
        assertEquals("web|mine $1 more", Journal.rebase("mine", "web|mine", "mine $1 more", "|"))
        assertEquals("web|mine", Journal.rebase("", "web", "mine", "|"))
        assertEquals("other|old more", Journal.rebase("old", "other", "old more", "|"))
    }

    @Test fun changedWhileTheServerAnswered() {
        val sent = Morning("2026-12-15").write("phone", "", 10)
        val kept = sent.copy(journal = Journal("web\n\nphone", at = 11))
        // Typed on: from the server's version, with both texts.
        val typed = sent.write("phone, more", "x", 12).since(sent, kept).journal!!
        assertEquals("web\n\nphone, more" to "x", typed.text to typed.tomorrow)
        assertEquals(12L to 11L, typed.at to typed.base)
        // Only a tick changed: the server's entry as it is.
        val ticked = sent.tick("r", true, 12).since(sent, kept)
        assertEquals(kept.journal, ticked.journal)
        assertEquals(true, ticked.routine["r"]?.done)
    }
}
