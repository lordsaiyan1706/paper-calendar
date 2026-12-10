package com.papercalendar.journal

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.papercalendar.R
import com.papercalendar.graph
import com.papercalendar.ui.DayEventsActivity
import com.papercalendar.widget.launchAsync
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/** A gentle evening nudge to write today's page. Skipped on days that already have one. */
object ReminderScheduler {
    private const val ACTION = "com.papercalendar.action.JOURNAL_REMINDER"
    private const val CHANNEL = "journal_reminder"
    private const val NOTIFICATION_ID = 21

    suspend fun schedule(context: Context) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val reminder = context.graph.settings.currentReminder()
        val pi = pendingIntent(context)
        if (!reminder.enabled) { am.cancel(pi); return }
        val time = LocalTime.of(reminder.minuteOfDay / 60, reminder.minuteOfDay % 60)
        var next = LocalDateTime.of(LocalDate.now(), time)
        if (!next.isAfter(LocalDateTime.now())) next = next.plusDays(1)
        val millis = next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        // Inexact but within ten minutes – no exact-alarm permission needed.
        am.setWindow(AlarmManager.RTC_WAKEUP, millis, 10 * 60 * 1000L, pi)
    }

    private fun pendingIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context, 1, Intent(context, ReminderReceiver::class.java).setAction(ACTION),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    fun canNotify(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    internal fun show(context: Context) {
        if (!canNotify(context)) return
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, context.getString(R.string.reminder_channel), NotificationManager.IMPORTANCE_DEFAULT)
        )
        val open = PendingIntent.getActivity(
            context, 2,
            Intent(context, DayEventsActivity::class.java)
                .setData(Uri.parse("papercalendar://day/${LocalDate.now()}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_journal)
            .setContentTitle(context.getString(R.string.reminder_title))
            .setContentText(context.getString(R.string.reminder_text))
            .setColor(0xFF8E6C55.toInt())
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        @Suppress("MissingPermission")
        NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, n)
    }

    internal const val RECEIVER_ACTION = ACTION
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ReminderScheduler.RECEIVER_ACTION) return
        launchAsync {
            if (!context.graph.journal.get(LocalDate.now()).hasGratitude) ReminderScheduler.show(context)
            ReminderScheduler.schedule(context)
        }
    }
}
