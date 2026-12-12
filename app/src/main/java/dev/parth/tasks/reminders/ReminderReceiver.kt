package dev.parth.tasks.reminders

import android.Manifest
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
import dev.parth.tasks.data.TasksParser
import dev.parth.tasks.data.VaultRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * Fires at 09:00 for a date scheduled by [Reminders]. Re-reads the vault so the
 * notification reflects the file at fire time, not the state when it was armed.
 */
class ReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val date = intent.getStringExtra(Reminders.EXTRA_DATE)
            ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            ?: return

        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                notifyTasks(context, date)
            } finally {
                pending.finish()
            }
        }
    }

    private fun notifyTasks(context: Context, date: LocalDate) {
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
            .filter { !it.isCompleted && date in it.dates }
        if (tasks.isEmpty()) return

        Reminders.ensureChannel(context)

        val titles = tasks.map { it.title }
        val text = titles.take(3).joinToString(", ") +
            if (titles.size > 3) " and ${titles.size - 3} more" else ""

        val openApp = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, Reminders.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Tasks for ${date.format(DATE)}")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(openApp)
            .setAutoCancel(true)
            .build()

        NotificationManagerCompat.from(context).notify(date.toEpochDay().toInt(), notification)
    }

    private companion object {
        val DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d")
    }
}
