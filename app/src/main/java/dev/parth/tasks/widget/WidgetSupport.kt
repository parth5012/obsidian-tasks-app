package dev.parth.tasks.widget

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import dev.parth.tasks.MainActivity
import dev.parth.tasks.data.Task
import dev.parth.tasks.data.TasksParser
import dev.parth.tasks.data.VaultRepository
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** Result of reading the task file for a widget. */
internal sealed class WidgetData {
    object NoSource : WidgetData()
    data class Loaded(val tasks: List<Task>) : WidgetData()
    data class Failed(val message: String?) : WidgetData()
}

/**
 * Helpers shared by the widget providers. Keeping the loading, sorting and
 * PendingIntent plumbing here means each provider is only a RemoteViews binder.
 */
internal object WidgetSupport {

    val DATE_SHORT: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d")
    val DATE_HEADER: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE, MMM d")

    /** PendingIntents must be immutable on Android 12+, and current so extras update. */
    val FLAGS: Int = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

    fun load(context: Context): WidgetData {
        val repo = VaultRepository(context)
        val source = repo.source() ?: return WidgetData.NoSource
        return runCatching { WidgetData.Loaded(TasksParser.parseFile(repo.read(source))) }
            .getOrElse { WidgetData.Failed(it.message) }
    }

    fun openTasks(tasks: List<Task>): List<Task> = tasks.filter { !it.isCompleted }

    fun sorted(tasks: List<Task>): List<Task> = tasks.sortedWith(
        compareBy({ it.relevantDate ?: LocalDate.MAX }, { it.priority.sortOrder }, { it.lineIndex })
    )

    /** Short date label for a row, prefixed with ! when overdue. Empty when undated. */
    fun dateLabel(task: Task, today: LocalDate): String {
        val date = task.relevantDate ?: return ""
        val text = date.format(DATE_SHORT)
        return if (date.isBefore(today)) "! $text" else text
    }

    /**
     * Request code = widget * 100 + slot * 10 + action, so every widget/slot/action
     * combination inside one provider is unique. Slots are assigned per layout
     * (rows get their own slot, the header another).
     */
    fun requestCode(appWidgetId: Int, slot: Int, action: Int): Int =
        appWidgetId * 100 + slot * 10 + action

    /** Intent data makes each PendingIntent distinct even if a request code repeats. */
    fun data(kind: String, appWidgetId: Int, slot: Int, action: Int): Uri =
        Uri.parse("tasks-widget://$kind/$appWidgetId/$slot/$action")

    fun openAppIntent(context: Context, kind: String, appWidgetId: Int, slot: Int, action: Int): PendingIntent =
        PendingIntent.getActivity(
            context,
            requestCode(appWidgetId, slot, action),
            Intent(context, MainActivity::class.java).setData(data(kind, appWidgetId, slot, action)),
            FLAGS
        )

    fun quickAddIntent(context: Context, kind: String, appWidgetId: Int, slot: Int, action: Int): PendingIntent =
        PendingIntent.getActivity(
            context,
            requestCode(appWidgetId, slot, action),
            Intent(context, QuickAddActivity::class.java).setData(data(kind, appWidgetId, slot, action)),
            FLAGS
        )

    /** Same completion broadcast TasksWidgetProvider already handles for its own rows. */
    fun completeIntent(
        context: Context,
        kind: String,
        appWidgetId: Int,
        slot: Int,
        action: Int,
        task: Task
    ): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            requestCode(appWidgetId, slot, action),
            Intent(context, TasksWidgetProvider::class.java)
                .setAction(TasksWidgetProvider.ACTION_COMPLETE)
                .setData(data(kind, appWidgetId, slot, action))
                .putExtra(TasksWidgetProvider.EXTRA_WIDGET_ID, appWidgetId)
                .putExtra(TasksWidgetProvider.EXTRA_RAW, task.raw)
                .putExtra(TasksWidgetProvider.EXTRA_LINE_INDEX, task.lineIndex),
            FLAGS
        )

    fun refreshIntent(
        context: Context,
        receiver: Class<*>,
        kind: String,
        appWidgetId: Int,
        slot: Int,
        action: Int
    ): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            requestCode(appWidgetId, slot, action),
            Intent(context, receiver)
                .setAction(TasksWidgetProvider.ACTION_REFRESH)
                .setData(data(kind, appWidgetId, slot, action)),
            FLAGS
        )
}
