package com.rudnam.morning.model

import kotlinx.serialization.Serializable

@Serializable
data class Settings(
    /** What the focus is on, e.g. "Full Stack Open". */
    val label: String = "",
    val focusMinutes: Int = 25,
    val breakMinutes: Int = 5,
    /** The morning checklist, in order. */
    val routine: List<RoutineItem> = emptyList(),
    /** When the label, the pomodoro length or the routine last changed: these sync with the web, newest wins. */
    val updatedAt: Long = 0,
    /** The versionCode "Later" was chosen for: its update isn't offered again, a newer one is. */
    val updateLater: Int = 0,
)
