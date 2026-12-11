package dev.parth.tasks.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import dev.parth.tasks.MainActivity
import dev.parth.tasks.R
import dev.parth.tasks.data.Task
import dev.parth.tasks.data.TasksParser
import dev.parth.tasks.data.VaultRepository
import java.time.LocalDate
import java.time.format.DateTimeFormatter

class TasksWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        appWidgetIds.forEach { update(context, appWidgetManager, it) }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_REFRESH) updateAll(context)
    }

    companion object {
        const val ACTION_REFRESH = "dev.parth.tasks.WIDGET_REFRESH"

        private val DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d")
        private val ROW_IDS = intArrayOf(
            R.id.widget_row_1, R.id.widget_row_2, R.id.widget_row_3, R.id.widget_row_4
        )

        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            manager.getAppWidgetIds(ComponentName(context, TasksWidgetProvider::class.java))
                .forEach { update(context, manager, it) }
        }

        private fun update(context: Context, manager: AppWidgetManager, appWidgetId: Int) {
            val views = RemoteViews(context.packageName, R.layout.widget_tasks)
            val repo = VaultRepository(context)
            val source = repo.source()
            if (source == null) {
                views.setTextViewText(R.id.widget_counts, context.getString(R.string.widget_no_source))
                ROW_IDS.forEach { views.setViewVisibility(it, View.GONE) }
                views.setViewVisibility(R.id.widget_empty, View.GONE)
            } else {
                val tasks = runCatching { TasksParser.parseFile(repo.read(source)) }
                    .getOrDefault(emptyList())
                bindTasks(context, views, tasks)
            }
            views.setOnClickPendingIntent(R.id.widget_root, openApp(context))
            views.setOnClickPendingIntent(R.id.widget_refresh, refresh(context))
            manager.updateAppWidget(appWidgetId, views)
        }

        private fun bindTasks(context: Context, views: RemoteViews, tasks: List<Task>) {
            val today = LocalDate.now()
            val open = tasks.filter { !it.isCompleted }
                .sortedWith(compareBy<Task>({ it.relevantDate ?: LocalDate.MAX }, { it.priority.sortOrder }))
            val overdue = open.count { it.relevantDate?.isBefore(today) == true }
            val dueToday = open.count { it.relevantDate == today }
            views.setTextViewText(
                R.id.widget_counts,
                context.getString(R.string.widget_counts, dueToday, overdue, open.size)
            )
            ROW_IDS.forEachIndexed { index, id ->
                val task = open.getOrNull(index)
                if (task == null) {
                    views.setViewVisibility(id, View.GONE)
                } else {
                    views.setViewVisibility(id, View.VISIBLE)
                    val date = task.relevantDate
                    val prefix = when {
                        date != null && date.isBefore(today) -> "!"
                        date != null -> date.format(DATE)
                        else -> "•"
                    }
                    views.setTextViewText(id, "$prefix  ${task.title}")
                }
            }
            views.setViewVisibility(R.id.widget_empty, if (open.isEmpty()) View.VISIBLE else View.GONE)
        }

        private fun openApp(context: Context): PendingIntent =
            PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

        private fun refresh(context: Context): PendingIntent =
            PendingIntent.getBroadcast(
                context,
                1,
                Intent(ACTION_REFRESH).setPackage(context.packageName),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
    }
}
