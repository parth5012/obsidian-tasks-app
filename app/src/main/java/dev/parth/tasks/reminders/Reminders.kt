package dev.parth.tasks.reminders

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import dev.parth.tasks.data.TasksParser
import dev.parth.tasks.data.VaultRepository
import java.time.LocalDate
import java.time.ZoneId

/**
 * Local 09:00 reminders for tasks with dates.
 *
 * One inexact alarm per distinct date in the next [HORIZON_DAYS] days, keyed by
 * the date's epoch day so re-running [schedule] simply overwrites the alarm.
 * Inexact alarms (setAndAllowWhileIdle) survive doze and need no extra permission.
 *
 * Alarms whose 09:00 has already passed (today after 09:00) are skipped so a
 * refresh does not fire an immediate notification.
 */
object Reminders {

    const val CHANNEL_ID = "task_reminders"
    const val EXTRA_DATE = "date"

    private const val HORIZON_DAYS = 30
    private const val REMINDER_HOUR = 9
    private const val PREFS = "tasks_reminders"
    private const val KEY_SCHEDULED = "scheduled"

    private val FLAGS: Int = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Task reminders", NotificationManager.IMPORTANCE_HIGH)
        )
    }

    /** Rebuilds the alarm set from the current task file. Safe to call often. */
    fun schedule(context: Context) {
        ensureChannel(context)
        val repo = VaultRepository(context)
        val source = repo.source() ?: return
        val tasks = runCatching { TasksParser.parseFile(repo.read(source)) }.getOrNull() ?: return

        val today = LocalDate.now()
        val horizonEnd = today.plusDays(HORIZON_DAYS.toLong())
        val dates = tasks
            .asSequence()
            .filter { !it.isCompleted }
            .mapNotNull { it.relevantDate }
            .filter { !it.isBefore(today) && it.isBefore(horizonEnd) }
            .toSortedSet()

        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val now = System.currentTimeMillis()

        // Cancel the previous run first so dates that lost their tasks go away too.
        prefs(context).getStringSet(KEY_SCHEDULED, emptySet()).orEmpty()
            .forEach { cancel(context, alarmManager, it.toInt()) }

        val scheduled = mutableSetOf<String>()
        for (date in dates) {
            val triggerAt = date.atTime(REMINDER_HOUR, 0)
                .atZone(ZoneId.systemDefault())
                .toInstant()
                .toEpochMilli()
            if (triggerAt <= now) continue
            val requestCode = requestCode(date)
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerAt,
                alarmIntent(context, requestCode, date)
            )
            scheduled += requestCode.toString()
        }
        prefs(context).edit().putStringSet(KEY_SCHEDULED, scheduled).apply()
    }

    fun cancelAll(context: Context) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        prefs(context).getStringSet(KEY_SCHEDULED, emptySet()).orEmpty()
            .forEach { cancel(context, alarmManager, it.toInt()) }
        prefs(context).edit().remove(KEY_SCHEDULED).apply()
    }

    private fun requestCode(date: LocalDate): Int = date.toEpochDay().toInt()

    private fun alarmIntent(context: Context, requestCode: Int, date: LocalDate): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            requestCode,
            Intent(context, ReminderReceiver::class.java).putExtra(EXTRA_DATE, date.toString()),
            FLAGS
        )

    private fun cancel(context: Context, alarmManager: AlarmManager, requestCode: Int) {
        // FLAG_NO_CREATE yields the existing PendingIntent (extras are ignored in
        // equality) or null when it was never scheduled.
        val pending = PendingIntent.getBroadcast(
            context,
            requestCode,
            Intent(context, ReminderReceiver::class.java),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        ) ?: return
        alarmManager.cancel(pending)
        pending.cancel()
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
