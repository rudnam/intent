package com.rudnam.morning.model

import kotlinx.serialization.Serializable

@Serializable
data class Settings(
    /** What the focus is on, e.g. "Full Stack Open". */
    val label: String = "",
    val focusMinutes: Int = 25,
    val breakMinutes: Int = 5,
    /** The habits, in order. */
    val routine: List<Habit> = emptyList(),
    /** When any of the above last changed: these sync with the web, newest wins. */
    val updatedAt: Long = 0,
    /** Which of the server's fields this phone has asked for in full; see [com.rudnam.morning.data.Store]. */
    val v: Int = 0,
    /** The versionCode "Later" was chosen for: its update isn't offered again, a newer one is. */
    val updateLater: Int = 0,
)
