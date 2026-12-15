package com.rudnam.morning.ui

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.rudnam.morning.alarm.Alarms

/** Things that would stop the alarm or the timer from working, worst first, each with the settings page that fixes it. */
enum class Issue(val title: String, val text: String) {
    ExactAlarms("Alarms are off", "Android isn't letting the app set its alarm. Allow alarms and reminders."),
    Notifications("Notifications are off", "The alarm and the focus timer need notifications to show."),
    FullScreen("Alarm can't show full screen", "Allow full-screen notifications so the alarm opens over the lock screen."),
    ;

    companion object {
        fun check(c: Context): List<Issue> {
            val nm = c.getSystemService(NotificationManager::class.java)
            return buildList {
                if (!Alarms.allowed(c)) add(ExactAlarms)
                if (!nm.areNotificationsEnabled()) add(Notifications)
                if (Build.VERSION.SDK_INT >= 34 && !nm.canUseFullScreenIntent()) add(FullScreen)
            }
        }

        fun fix(c: Context, issue: Issue) {
            val pkg = Uri.parse("package:${c.packageName}")
            val intent = when (issue) {
                ExactAlarms -> Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, pkg)
                Notifications -> Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, c.packageName)
                FullScreen -> Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, pkg)
            }
            runCatching { c.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
    }
}
