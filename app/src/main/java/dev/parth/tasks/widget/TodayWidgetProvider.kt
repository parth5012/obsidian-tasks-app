package dev.parth.tasks.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import dev.parth.tasks.R
import dev.parth.tasks.data.Task
import java.time.LocalDate

/**
 * Compact 2x2 widget: today's date, today/overdue counts and up to two tasks
 * that are relevant today. Tapping the body opens the app.
 */
class TodayWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        appWidgetIds.forEach { update(context, appWidgetManager, it) }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == TasksWidgetProvider.ACTION_REFRESH) updateAll(context)
    }

    companion object {
        private const val KIND = "today"
        private const val SLOT_ROOT = 0
        private const val SLOT_HEADER = 3

        private const val ACTION_OPEN = 0
        private const val ACTION_COMPLETE = 1
        private const val ACTION_ADD = 2
        private const val ACTION_REFRESH = 3

        private val ROW_CONTAINERS = intArrayOf(R.id.widget_today_row_1, R.id.widget_today_row_2)
        private val ROW_TITLES = intArrayOf(R.id.widget_today_task_1, R.id.widget_today_task_2)
        private val ROW_DONE = intArrayOf(R.id.widget_today_done_1, R.id.widget_today_done_2)

        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            manager.getAppWidgetIds(ComponentName(context, TodayWidgetProvider::class.java))
                .forEach { update(context, manager, it) }
        }

        private fun update(context: Context, manager: AppWidgetManager, appWidgetId: Int) {
            val views = RemoteViews(context.packageName, R.layout.widget_today)
            val today = LocalDate.now()

            views.setTextViewText(R.id.widget_today_date, today.format(WidgetSupport.DATE_HEADER))
            views.setOnClickPendingIntent(
                R.id.widget_today_root,
                WidgetSupport.openAppIntent(context, KIND, appWidgetId, SLOT_ROOT, ACTION_OPEN)
            )
            views.setOnClickPendingIntent(
                R.id.widget_today_add,
                WidgetSupport.quickAddIntent(context, KIND, appWidgetId, SLOT_HEADER, ACTION_ADD)
            )
            views.setOnClickPendingIntent(
                R.id.widget_today_refresh,
                WidgetSupport.refreshIntent(
                    context, TodayWidgetProvider::class.java, KIND, appWidgetId, SLOT_HEADER, ACTION_REFRESH
                )
            )

            when (val data = WidgetSupport.load(context)) {
                WidgetData.NoSource -> {
                    views.setTextViewText(R.id.widget_today_counts, context.getString(R.string.widget_no_source))
                    views.setViewVisibility(R.id.widget_today_empty, View.GONE)
                    ROW_CONTAINERS.forEach { views.setViewVisibility(it, View.GONE) }
                }

                is WidgetData.Failed -> {
                    views.setTextViewText(R.id.widget_today_counts, context.getString(R.string.widget_error))
                    views.setViewVisibility(R.id.widget_today_empty, View.GONE)
                    ROW_CONTAINERS.forEach { views.setViewVisibility(it, View.GONE) }
                }

                is WidgetData.Loaded -> bind(context, views, appWidgetId, data.tasks, today)
            }
            manager.updateAppWidget(appWidgetId, views)
        }

        private fun bind(
            context: Context,
            views: RemoteViews,
            appWidgetId: Int,
            tasks: List<Task>,
            today: LocalDate
        ) {
            val open = WidgetSupport.openTasks(tasks)
            val todayOpen = open.filter { it.relevantDate == today }
            val overdue = open.count { it.relevantDate?.isBefore(today) == true }

            views.setTextViewText(
                R.id.widget_today_counts,
                context.getString(R.string.widget_today_counts, todayOpen.size, overdue)
            )

            val visible = WidgetSupport.sorted(todayOpen)
            ROW_CONTAINERS.indices.forEach { row ->
                val task = visible.getOrNull(row)
                val container = ROW_CONTAINERS[row]
                if (task == null) {
                    views.setViewVisibility(container, View.GONE)
                } else {
                    views.setViewVisibility(container, View.VISIBLE)
                    views.setTextViewText(ROW_TITLES[row], task.title)
                    views.setOnClickPendingIntent(
                        ROW_DONE[row],
                        WidgetSupport.completeIntent(context, KIND, appWidgetId, row + 1, ACTION_COMPLETE, task)
                    )
                    views.setOnClickPendingIntent(
                        container,
                        WidgetSupport.openAppIntent(context, KIND, appWidgetId, row + 1, ACTION_OPEN)
                    )
                }
            }

            val empty = visible.isEmpty()
            views.setViewVisibility(R.id.widget_today_empty, if (empty) View.VISIBLE else View.GONE)
            if (empty) {
                views.setTextViewText(R.id.widget_today_empty, context.getString(R.string.widget_empty_today))
            }
        }
    }
}
