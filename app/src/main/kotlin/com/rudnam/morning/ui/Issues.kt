package com.rudnam.morning.ui

import com.rudnam.morning.model.words
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.provider.Settings

/** Things that would stop the timer from working, each with the settings page that fixes it. */
enum class Issue {
    Notifications;

    // Read when shown, so they follow the app's language.
    val title: String get() = when (this) { Notifications -> words.notificationsOff }
    val text: String get() = when (this) { Notifications -> words.notificationsOffBody }

    companion object {
        fun check(c: Context): List<Issue> {
            val nm = c.getSystemService(NotificationManager::class.java)
            return buildList {
                if (!nm.areNotificationsEnabled()) add(Notifications)
            }
        }

        fun fix(c: Context, issue: Issue) {
            val intent = when (issue) {
                Notifications -> Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, c.packageName)
            }
            runCatching { c.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
    }
}
