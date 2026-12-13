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
import java.time.LocalTime
import java.time.ZoneId

/**
 * Local reminders for tasks with dates.
 *
 * One inexact alarm per distinct date in the next [HORIZON_DAYS] days at 09:00,
 * plus one extra alarm per `⏰ HH:mm` reminder time found on a task. Inexact
 * alarms (setAndAllowWhileIdle) survive doze and need no extra permission.
 *
 * Request codes are stable so re-running [schedule] simply overwrites the
 * alarms: the date's epoch day for the 09:00 alarm, epoch day * 100 + minute of
 * day for a task's reminder time. Alarms whose time has already passed are
 * skipped so a refresh does not fire an immediate notification.
 */
object Reminders {

    const val CHANNEL_ID = "task_reminders"

    /** Date the reminder is for, ISO-8601. */
    const val EXTRA_DATE = "date"

    /** Optional `HH:mm` reminder time. Absent for the 09:00 daily alarm. */
    const val EXTRA_TIME = "time"

    /** Stable id of the alarm/notification, i.e. the alarm's request code. */
    const val EXTRA_ID = "id"

    /** On a notification action: [SNOOZE_HOUR] or [SNOOZE_TOMORROW]. */
    const val EXTRA_SNOOZE = "snooze"

    const val SNOOZE_HOUR = "hour"
    const val SNOOZE_TOMORROW = "tomorrow"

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
        val upcoming = tasks
            .asSequence()
            .filter { !it.isCompleted }
            .mapNotNull { task -> task.relevantDate?.let { date -> task to date } }
            .filter { (_, date) -> !date.isBefore(today) && date.isBefore(horizonEnd) }
            .toList()

        // Tasks without a reminder time share the 09:00 alarm of their date;
        // each distinct reminder time gets its own alarm.
        val dailyDates = sortedSetOf<LocalDate>()
        val timedSlots = sortedSetOf<Pair<LocalDate, LocalTime>>(
            compareBy<Pair<LocalDate, LocalTime>>({ it.first }, { it.second })
        )
        upcoming.forEach { (task, date) ->
            val time = ReminderTime.parseReminderTime(task.raw)
            if (time == null) dailyDates += date else timedSlots += date to time
        }

        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val now = System.currentTimeMillis()

        // Cancel the previous run first so dates that lost their tasks go away too.
        prefs(context).getStringSet(KEY_SCHEDULED, emptySet()).orEmpty()
            .forEach { cancel(context, alarmManager, it.toInt()) }

        val scheduled = mutableSetOf<String>()

        for (date in dailyDates) {
            val at = triggerAt(date, LocalTime.of(REMINDER_HOUR, 0))
            if (at <= now) continue
            val requestCode = dailyRequestCode(date)
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                at,
                alarmIntent(context, requestCode, date, null)
            )
            scheduled += requestCode.toString()
        }

        val usedCodes = mutableSetOf<Int>()
        for ((date, time) in timedSlots) {
            val at = triggerAt(date, time)
            if (at <= now) continue
            val requestCode = timeRequestCode(date, time, usedCodes)
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                at,
                alarmIntent(context, requestCode, date, time)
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

    private fun triggerAt(date: LocalDate, time: LocalTime): Long =
        date.atTime(time).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun dailyRequestCode(date: LocalDate): Int = date.toEpochDay().toInt()

    /**
     * epoch day * 100 + minute of day, as specified. The formula is not fully
     * injective (a 100-minute difference can bridge two days), so a code that
     * is already taken in this run is bumped by one. Deterministic for the same
     * task set.
     */
    private fun timeRequestCode(date: LocalDate, time: LocalTime, used: MutableSet<Int>): Int {
        var code = date.toEpochDay().toInt() * 100 + (time.hour * 60 + time.minute)
        while (!used.add(code)) code++
        return code
    }

    private fun alarmIntent(
        context: Context,
        requestCode: Int,
        date: LocalDate,
        time: LocalTime?
    ): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java)
            .putExtra(EXTRA_DATE, date.toString())
            .putExtra(EXTRA_ID, requestCode)
        if (time != null) intent.putExtra(EXTRA_TIME, ReminderTime.format(time))
        return PendingIntent.getBroadcast(context, requestCode, intent, FLAGS)
    }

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
