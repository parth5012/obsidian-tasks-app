package dev.parth.tasks.reminders

import android.Manifest
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import dev.parth.tasks.MainActivity
import dev.parth.tasks.R
import dev.parth.tasks.data.Task
import dev.parth.tasks.data.TasksParser
import dev.parth.tasks.data.VaultRepository
import dev.parth.tasks.widget.TasksWidgetProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Fires for an alarm scheduled by [Reminders]. Re-reads the vault so the
 * notification reflects the file at fire time, not the state when it was armed.
 *
 * Also handles its own notification actions: snoozing re-arms a one-off alarm
 * that re-posts the same content, and "Done" completes the task through the
 * widget's existing completion broadcast.
 */
class ReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_DONE) {
            completeFromNotification(context, intent)
            return
        }

        val date = intent.getStringExtra(Reminders.EXTRA_DATE)
            ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            ?: return
        val time = intent.getStringExtra(Reminders.EXTRA_TIME)
            ?.let { runCatching { LocalTime.parse(it) }.getOrNull() }
        val id = intent.getIntExtra(Reminders.EXTRA_ID, date.toEpochDay().toInt())

        val snooze = intent.getStringExtra(Reminders.EXTRA_SNOOZE)
        if (snooze != null) {
            armSnooze(context, snooze, date, time, id)
            return
        }

        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                notifyTasks(context, date, time, id)
            } finally {
                pending.finish()
            }
        }
    }

    private fun notifyTasks(context: Context, date: LocalDate, time: LocalTime?, id: Int) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        val repo = VaultRepository(context)
        val source = repo.source() ?: return
        val tasks = runCatching { TasksParser.parseFile(repo.read(source)) }
            .getOrDefault(emptyList())
            .filter { !it.isCompleted && date in it.dates && matches(it, time) }
        if (tasks.isEmpty()) {
            // A snoozed re-post can arrive after the task was completed elsewhere.
            NotificationManagerCompat.from(context).cancel(id)
            return
        }

        Reminders.ensureChannel(context)

        val titles = tasks.map { ReminderTime.stripReminderTime(it.title) }
        val text = titles.take(3).joinToString(", ") +
            if (titles.size > 3) " and ${titles.size - 3} more" else ""

        val openApp = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = if (time == null) {
            "Tasks for ${date.format(DATE)}"
        } else {
            "Tasks for ${date.format(DATE)} at ${ReminderTime.format(time)}"
        }

        val builder = NotificationCompat.Builder(context, Reminders.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(openApp)
            .setAutoCancel(true)
            .addAction(0, "Snooze 1h", snoozeIntent(context, Reminders.SNOOZE_HOUR, date, time, id))
            .addAction(
                0,
                "Snooze tomorrow",
                snoozeIntent(context, Reminders.SNOOZE_TOMORROW, date, time, id)
            )
        // Completing a single task is unambiguous; with several tasks the
        // widget's per-row buttons remain the way to complete them.
        tasks.singleOrNull()?.let { builder.addAction(0, "Done", doneIntent(context, id, it)) }

        NotificationManagerCompat.from(context).notify(id, builder.build())
    }

    /** Tasks on [date] that belong to this alarm: its time, or the untimed 09:00 one. */
    private fun matches(task: Task, time: LocalTime?): Boolean {
        val taskTime = ReminderTime.parseReminderTime(task.raw)
        return if (time == null) taskTime == null else taskTime == time
    }

    // ---- snooze -----------------------------------------------------------

    private fun armSnooze(context: Context, kind: String, date: LocalDate, time: LocalTime?, id: Int) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val tomorrow = kind == Reminders.SNOOZE_TOMORROW
        val triggerAt = if (tomorrow) {
            LocalDate.now().plusDays(1).atTime(9, 0)
                .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        } else {
            System.currentTimeMillis() + HOUR_MS
        }
        val requestCode =
            (if (tomorrow) ALARM_TOMORROW_BASE else ALARM_HOUR_BASE) + id
        val intent = Intent(context, ReminderReceiver::class.java)
            .putExtra(Reminders.EXTRA_DATE, date.toString())
            .putExtra(Reminders.EXTRA_ID, id)
        if (time != null) intent.putExtra(Reminders.EXTRA_TIME, ReminderTime.format(time))
        val pending = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pending)
    }

    private fun snoozeIntent(
        context: Context,
        kind: String,
        date: LocalDate,
        time: LocalTime?,
        id: Int
    ): PendingIntent {
        val requestCode =
            (if (kind == Reminders.SNOOZE_TOMORROW) ACTION_TOMORROW_BASE else ACTION_HOUR_BASE) + id
        val intent = Intent(context, ReminderReceiver::class.java)
            .putExtra(Reminders.EXTRA_SNOOZE, kind)
            .putExtra(Reminders.EXTRA_DATE, date.toString())
            .putExtra(Reminders.EXTRA_ID, id)
        if (time != null) intent.putExtra(Reminders.EXTRA_TIME, ReminderTime.format(time))
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    // ---- done -------------------------------------------------------------

    private fun completeFromNotification(context: Context, intent: Intent) {
        val raw = intent.getStringExtra(TasksWidgetProvider.EXTRA_RAW) ?: return
        val lineIndex = intent.getIntExtra(TasksWidgetProvider.EXTRA_LINE_INDEX, 0)
        NotificationManagerCompat.from(context)
            .cancel(intent.getIntExtra(Reminders.EXTRA_ID, 0))
        // Same code path as the widget's row button.
        context.sendBroadcast(
            Intent(context, TasksWidgetProvider::class.java)
                .setAction(TasksWidgetProvider.ACTION_COMPLETE)
                .putExtra(TasksWidgetProvider.EXTRA_RAW, raw)
                .putExtra(TasksWidgetProvider.EXTRA_LINE_INDEX, lineIndex)
        )
    }

    private fun doneIntent(context: Context, id: Int, task: Task): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            ACTION_DONE_BASE + id,
            Intent(context, ReminderReceiver::class.java)
                .setAction(ACTION_DONE)
                .putExtra(Reminders.EXTRA_ID, id)
                .putExtra(TasksWidgetProvider.EXTRA_RAW, task.raw)
                .putExtra(TasksWidgetProvider.EXTRA_LINE_INDEX, task.lineIndex),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private companion object {
        const val ACTION_DONE = "dev.parth.tasks.REMINDER_DONE"

        const val HOUR_MS = 60L * 60L * 1000L

        // Request-code bands keep notification actions, snooze alarms and the
        // [Reminders] alarms from ever colliding.
        const val ACTION_HOUR_BASE = 1_000_000_000
        const val ACTION_TOMORROW_BASE = 1_100_000_000
        const val ACTION_DONE_BASE = 1_200_000_000
        const val ALARM_HOUR_BASE = 1_300_000_000
        const val ALARM_TOMORROW_BASE = 1_400_000_000

        val DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d")
    }
}
