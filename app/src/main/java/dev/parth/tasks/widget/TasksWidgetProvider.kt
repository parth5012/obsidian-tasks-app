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
import dev.parth.tasks.data.LineEdit
import dev.parth.tasks.data.Task
import dev.parth.tasks.data.TaskStatus
import dev.parth.tasks.data.TasksEditor
import dev.parth.tasks.data.TasksParser
import dev.parth.tasks.data.VaultRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter

enum class WidgetFilter { ALL, TODAY }

class TasksWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        appWidgetIds.forEach { update(context, appWidgetManager, it) }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_REFRESH -> updateAll(context)
            ACTION_COMPLETE -> completeTask(context, intent)
            ACTION_TOGGLE_FILTER -> toggleFilter(context, intent)
        }
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        val editor = prefs(context).edit()
        appWidgetIds.forEach { editor.remove(filterKey(it)) }
        editor.apply()
        super.onDeleted(context, appWidgetIds)
    }

    /** Completes a task straight from the widget, mirroring TasksViewModel.toggleDone. */
    private fun completeTask(context: Context, intent: Intent) {
        val raw = intent.getStringExtra(EXTRA_RAW) ?: return
        val lineIndex = intent.getIntExtra(EXTRA_LINE_INDEX, 0)
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val repo = VaultRepository(context)
                val source = repo.source() ?: return@launch
                val task = TasksParser.parseLine(raw, lineIndex) ?: return@launch
                val today = LocalDate.now()
                val edit = LineEdit(task.raw, task.lineIndex) { line -> TasksEditor.toggleDone(line, today) }
                val next = if (task.status == TaskStatus.TODO) TasksEditor.nextOccurrence(task, today) else null
                repo.applyEdits(source, listOf(edit), appendLine = next)
            } catch (e: Exception) {
                // The file changed underneath us or could not be written;
                // the refresh below shows the file's real state either way.
            } finally {
                runCatching { updateAll(context) }
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_REFRESH = "dev.parth.tasks.WIDGET_REFRESH"
        const val ACTION_COMPLETE = "dev.parth.tasks.WIDGET_COMPLETE"
        const val ACTION_TOGGLE_FILTER = "dev.parth.tasks.WIDGET_TOGGLE_FILTER"

        // Public so the Today and List widgets can reuse the completion broadcast.
        const val EXTRA_WIDGET_ID = "widget_id"
        const val EXTRA_RAW = "raw"
        const val EXTRA_LINE_INDEX = "line_index"

        private const val PREFS = "tasks_widget"
        private const val KEY_FILTER = "filter_"

        // PendingIntent request code = widget * 100 + slot * 10 + action, so every
        // widget/row/action combination is unique.
        private const val ACTION_OPEN = 0
        private const val ACTION_COMPLETE_ID = 1
        private const val ACTION_FILTER_ID = 2
        private const val ACTION_ADD_ID = 3
        private const val ACTION_REFRESH_ID = 4
        private const val SLOT_ROOT = 4
        private const val SLOT_HEADER = 5

        private val FLAGS: Int = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

        private val DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d")
        private val ROW_CONTAINERS = intArrayOf(
            R.id.widget_row_1, R.id.widget_row_2, R.id.widget_row_3, R.id.widget_row_4
        )
        private val ROW_TITLES = intArrayOf(
            R.id.widget_task_1, R.id.widget_task_2, R.id.widget_task_3, R.id.widget_task_4
        )
        private val ROW_DONE = intArrayOf(
            R.id.widget_done_1, R.id.widget_done_2, R.id.widget_done_3, R.id.widget_done_4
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
            val filter = readFilter(context, appWidgetId)

            views.setTextViewText(
                R.id.widget_filter,
                context.getString(if (filter == WidgetFilter.ALL) R.string.widget_filter_all else R.string.widget_filter_today)
            )
            views.setOnClickPendingIntent(R.id.widget_filter, filterIntent(context, appWidgetId))
            views.setOnClickPendingIntent(R.id.widget_add, addIntent(context, appWidgetId))
            views.setOnClickPendingIntent(R.id.widget_refresh, refreshIntent(context, appWidgetId))
            views.setOnClickPendingIntent(R.id.widget_root, openAppIntent(context, appWidgetId, SLOT_ROOT))

            if (source == null) {
                views.setTextViewText(R.id.widget_counts, context.getString(R.string.widget_no_source))
                views.setViewVisibility(R.id.widget_progress, View.GONE)
                views.setViewVisibility(R.id.widget_empty, View.GONE)
                ROW_CONTAINERS.forEach { views.setViewVisibility(it, View.GONE) }
            } else {
                runCatching { TasksParser.parseFile(repo.read(source)) }
                    .onSuccess { bindTasks(context, views, appWidgetId, it, filter) }
                    .onFailure {
                        views.setTextViewText(R.id.widget_counts, context.getString(R.string.widget_error))
                        views.setViewVisibility(R.id.widget_progress, View.GONE)
                        views.setViewVisibility(R.id.widget_empty, View.GONE)
                        ROW_CONTAINERS.forEach { views.setViewVisibility(it, View.GONE) }
                    }
            }
            manager.updateAppWidget(appWidgetId, views)
        }

        private fun bindTasks(
            context: Context,
            views: RemoteViews,
            appWidgetId: Int,
            tasks: List<Task>,
            filter: WidgetFilter
        ) {
            val today = LocalDate.now()
            val open = tasks.filter { !it.isCompleted }
            val todayTotal = tasks.count { it.relevantDate == today }
            val todayOpen = open.count { it.relevantDate == today }
            val todayDone = todayTotal - todayOpen
            val overdue = open.count { it.relevantDate?.isBefore(today) == true }

            views.setTextViewText(
                R.id.widget_counts,
                if (filter == WidgetFilter.TODAY) {
                    context.getString(R.string.widget_counts_today, todayDone, todayTotal, overdue)
                } else {
                    context.getString(R.string.widget_counts, todayDone, todayTotal, overdue, open.size)
                }
            )

            if (todayTotal > 0) {
                views.setViewVisibility(R.id.widget_progress, View.VISIBLE)
                views.setProgressBar(R.id.widget_progress, todayTotal, todayDone, false)
            } else {
                views.setViewVisibility(R.id.widget_progress, View.GONE)
            }

            val visible = when (filter) {
                WidgetFilter.ALL -> open
                WidgetFilter.TODAY -> open.filter { it.relevantDate == today }
            }.sortedWith(
                compareBy<Task>({ it.relevantDate ?: LocalDate.MAX }, { it.priority.sortOrder }, { it.lineIndex })
            )

            ROW_CONTAINERS.indices.forEach { row ->
                val task = visible.getOrNull(row)
                val container = ROW_CONTAINERS[row]
                if (task == null) {
                    views.setViewVisibility(container, View.GONE)
                } else {
                    views.setViewVisibility(container, View.VISIBLE)
                    views.setTextViewText(ROW_TITLES[row], rowText(task, today))
                    views.setOnClickPendingIntent(ROW_DONE[row], completeIntent(context, appWidgetId, row, task))
                    views.setOnClickPendingIntent(container, openAppIntent(context, appWidgetId, row))
                }
            }

            val empty = visible.isEmpty()
            views.setViewVisibility(R.id.widget_empty, if (empty) View.VISIBLE else View.GONE)
            if (empty) {
                views.setTextViewText(
                    R.id.widget_empty,
                    context.getString(
                        if (filter == WidgetFilter.TODAY) R.string.widget_empty_today else R.string.widget_empty
                    )
                )
            }
        }

        private fun rowText(task: Task, today: LocalDate): String {
            val date = task.relevantDate
            val prefix = when {
                date != null && date.isBefore(today) -> "!"
                date != null -> date.format(DATE)
                else -> "•"
            }
            return "$prefix  ${task.title}"
        }

        private fun toggleFilter(context: Context, intent: Intent) {
            val appWidgetId = intent.getIntExtra(EXTRA_WIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
                updateAll(context)
                return
            }
            val next = if (readFilter(context, appWidgetId) == WidgetFilter.ALL) WidgetFilter.TODAY else WidgetFilter.ALL
            prefs(context).edit().putString(filterKey(appWidgetId), next.name).apply()
            updateAll(context)
        }

        private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

        private fun filterKey(appWidgetId: Int) = KEY_FILTER + appWidgetId

        private fun readFilter(context: Context, appWidgetId: Int): WidgetFilter =
            if (prefs(context).getString(filterKey(appWidgetId), null) == WidgetFilter.TODAY.name) {
                WidgetFilter.TODAY
            } else {
                WidgetFilter.ALL
            }

        private fun requestCode(appWidgetId: Int, slot: Int, action: Int) = appWidgetId * 100 + slot * 10 + action

        private fun openAppIntent(context: Context, appWidgetId: Int, slot: Int): PendingIntent =
            PendingIntent.getActivity(
                context,
                requestCode(appWidgetId, slot, ACTION_OPEN),
                Intent(context, MainActivity::class.java),
                FLAGS
            )

        private fun completeIntent(context: Context, appWidgetId: Int, row: Int, task: Task): PendingIntent =
            PendingIntent.getBroadcast(
                context,
                requestCode(appWidgetId, row, ACTION_COMPLETE_ID),
                Intent(context, TasksWidgetProvider::class.java)
                    .setAction(ACTION_COMPLETE)
                    .putExtra(EXTRA_WIDGET_ID, appWidgetId)
                    .putExtra(EXTRA_RAW, task.raw)
                    .putExtra(EXTRA_LINE_INDEX, task.lineIndex),
                FLAGS
            )

        private fun filterIntent(context: Context, appWidgetId: Int): PendingIntent =
            PendingIntent.getBroadcast(
                context,
                requestCode(appWidgetId, SLOT_HEADER, ACTION_FILTER_ID),
                Intent(context, TasksWidgetProvider::class.java)
                    .setAction(ACTION_TOGGLE_FILTER)
                    .putExtra(EXTRA_WIDGET_ID, appWidgetId),
                FLAGS
            )

        private fun addIntent(context: Context, appWidgetId: Int): PendingIntent =
            PendingIntent.getActivity(
                context,
                requestCode(appWidgetId, SLOT_HEADER, ACTION_ADD_ID),
                Intent(context, QuickAddActivity::class.java),
                FLAGS
            )

        private fun refreshIntent(context: Context, appWidgetId: Int): PendingIntent =
            PendingIntent.getBroadcast(
                context,
                requestCode(appWidgetId, SLOT_HEADER, ACTION_REFRESH_ID),
                Intent(context, TasksWidgetProvider::class.java).setAction(ACTION_REFRESH),
                FLAGS
            )
    }
}
