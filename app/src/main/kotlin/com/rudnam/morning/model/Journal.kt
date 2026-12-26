package com.rudnam.morning.model

import kotlinx.serialization.Serializable

/**
 * What was written about a day: one entry of plain text, and what to do first the next
 * morning. The server merges versions of it (internal/sync/journal.go).
 */
@Serializable
data class Journal(
    val text: String = "",
    val tomorrow: String = "",
    /** The entry's version: when it last changed, always later than the version it was changed from. */
    val at: Long = 0,
    /** The app instance that wrote this version. */
    val by: String = "",
    /** The version this was edited from (0: none), until the server has the edit. */
    val base: Long? = null,
) {
    val isBlank: Boolean get() = text.isBlank() && tomorrow.isBlank()

    /** This entry, edited from [sent] while the server was answering that with [kept]. */
    fun onto(kept: Journal, sent: Journal): Journal = copy(
        text = rebase(sent.text, kept.text, text, "\n\n"),
        tomorrow = rebase(sent.tomorrow, kept.tomorrow, tomorrow, " / "),
        at = maxOf(at, kept.at + 1),
        base = kept.at,
    )

    companion object {
        const val MAX_TEXT = 20_000
        const val MAX_TOMORROW = 200

        /** This run of the app, so the server knows two quick edits in a row for one writer's. */
        private val ME = java.util.UUID.randomUUID().toString()

        fun edit(from: Journal?, text: String, tomorrow: String, now: Long) =
            Journal(text, tomorrow, at = maxOf(now, (from?.at ?: 0) + 1), by = ME, base = from?.base ?: from?.at ?: 0)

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
