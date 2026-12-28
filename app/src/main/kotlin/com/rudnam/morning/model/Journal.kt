package com.rudnam.morning.model

import kotlinx.serialization.Serializable

/**
 * What was written about a day: one entry of plain text, and how the day felt.
 * The server merges versions of it (internal/sync/journal.go).
 */
@Serializable
data class Journal(
    val text: String = "",
    /** What to do first the next morning; no longer asked for, shown where it was written. */
    val tomorrow: String = "",
    /** 1 (awful) to 5 (great), 0 once taken back, null when never chosen. */
    val mood: Int? = null,
    /** The entry's version: when it last changed, always later than the version it was changed from. */
    val at: Long = 0,
    /** The app instance that wrote this version. */
    val by: String = "",
    /** The version this was edited from (0: none), until the server has the edit. */
    val base: Long? = null,
) {
    val isBlank: Boolean get() = text.isBlank() && tomorrow.isBlank() && (mood ?: 0) == 0

    /** This entry, edited from [sent] while the server was answering that with [kept]. */
    fun onto(kept: Journal, sent: Journal): Journal = copy(
        text = rebase(sent.text, kept.text, text, "\n\n"),
        tomorrow = rebase(sent.tomorrow, kept.tomorrow, tomorrow, " / "),
        mood = if (mood == sent.mood) kept.mood else mood,
        at = maxOf(at, kept.at + 1),
        base = kept.at,
    )

    companion object {
        const val MAX_TEXT = 20_000

        /** This run of the app, so the server knows two quick edits in a row for one writer's. */
        private val ME = java.util.UUID.randomUUID().toString()

        /** [mood] 0 is none. Never chosen stays null, so as not to take back a choice this phone hasn't seen. */
        fun edit(from: Journal?, text: String, mood: Int, now: Long) =
            Journal(text, from?.tomorrow.orEmpty(), mood.takeIf { it != 0 || from?.mood != null }, at = maxOf(now, (from?.at ?: 0) + 1), by = ME, base = from?.base ?: from?.at ?: 0)

        /**
         * What to show when a text that was [was] is now [now] elsewhere, and [mine] here:
         * the change from there, with what was typed here since kept.
         */
        fun rebase(was: String, now: String, mine: String, sep: String): String = when {
            mine == was -> now
            now == was -> mine
            mine in now -> now
            now in mine -> mine
            was.isNotEmpty() && was in now -> now.replaceFirst(was, mine)
            else -> now + sep + mine
        }
    }
}
