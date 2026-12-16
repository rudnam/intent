package com.rudnam.morning.focus

import android.app.Notification
import android.os.Build

/**
 * Asks Android 16 (QPR2, API 36.1) to show an ongoing notification as a Live Update: a chip in the
 * status bar, as Maps shows a route. [chip] replaces the timer in it. The phone decides, and the
 * user can turn it off per app; older phones show the notification as before.
 */
fun Notification.Builder.liveUpdate(chip: String? = null): Notification.Builder = apply {
    if (Build.VERSION.SDK_INT >= 36 && Build.VERSION.SDK_INT_FULL >= Build.VERSION_CODES_FULL.BAKLAVA_1) {
        setRequestPromotedOngoing(true)
        chip?.let { setShortCriticalText(it) }
    }
}
