package com.papercalendar.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import java.time.LocalDate
import java.time.ZoneId

/**
 * Moves the "today" mark at midnight and reacts to clock, time-zone and locale changes.
 * An inexact alarm is plenty: a few minutes' delay just after midnight is invisible.
 */
object MidnightAlarm {
    const val ACTION = "com.papercalendar.action.DAY_CHANGED"

    fun schedule(context: Context) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val next = LocalDate.now().plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() + 30_000
        am.set(AlarmManager.RTC, next, pendingIntent(context))
    }

    private fun pendingIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context, 0, Intent(context, DayChangeReceiver::class.java).setAction(ACTION),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}

class DayChangeReceiver : BroadcastReceiver() {
    private val handled = setOf(
        MidnightAlarm.ACTION, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED,
        Intent.ACTION_LOCALE_CHANGED, Intent.ACTION_BOOT_COMPLETED,
    )

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in handled) return
        launchAsync {
            WidgetUpdater.updateAll(context)
            MidnightAlarm.schedule(context)
            // Alarms don't survive reboots or clock changes; the evening reminder must be re-armed too.
            com.papercalendar.journal.ReminderScheduler.schedule(context)
        }
    }
}
