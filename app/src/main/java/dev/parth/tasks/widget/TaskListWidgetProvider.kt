package dev.parth.tasks.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.View
import android.widget.RemoteViews
import dev.parth.tasks.R
import java.time.LocalDate

/**
 * Scrollable list of every open task, backed by [TaskListWidgetService].
 * One row per task, up to [TaskListWidgetFactory.MAX_ROWS].
 */
class TaskListWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        appWidgetIds.forEach { update(context, appWidgetManager, it) }
        if (appWidgetIds.isNotEmpty()) {
            appWidgetManager.notifyAppWidgetViewDataChanged(appWidgetIds, R.id.widget_list)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == TasksWidgetProvider.ACTION_REFRESH) updateAll(context)
    }

    companion object {
        private const val KIND = "list"
        private const val SLOT_HEADER = 0

        private const val ACTION_OPEN = 0
        private const val ACTION_ADD = 1
        private const val ACTION_REFRESH = 2

        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, TaskListWidgetProvider::class.java))
            ids.forEach { update(context, manager, it) }
            if (ids.isNotEmpty()) manager.notifyAppWidgetViewDataChanged(ids, R.id.widget_list)
        }

        private fun update(context: Context, manager: AppWidgetManager, appWidgetId: Int) {
            val views = RemoteViews(context.packageName, R.layout.widget_list)

            views.setOnClickPendingIntent(
                R.id.widget_list_root,
                WidgetSupport.openAppIntent(context, KIND, appWidgetId, SLOT_HEADER, ACTION_OPEN)
            )
            views.setOnClickPendingIntent(
                R.id.widget_list_add,
                WidgetSupport.quickAddIntent(context, KIND, appWidgetId, SLOT_HEADER, ACTION_ADD)
            )
            views.setOnClickPendingIntent(
                R.id.widget_list_refresh,
                WidgetSupport.refreshIntent(
                    context, TaskListWidgetProvider::class.java, KIND, appWidgetId, SLOT_HEADER, ACTION_REFRESH
                )
            )

            when (val data = WidgetSupport.load(context)) {
                WidgetData.NoSource ->
                    showEmpty(views, context.getString(R.string.widget_no_source))

                is WidgetData.Failed ->
                    showEmpty(views, context.getString(R.string.widget_error))

                is WidgetData.Loaded -> {
                    val open = WidgetSupport.openTasks(data.tasks)
                    val today = LocalDate.now()
                    val todayCount = open.count { it.relevantDate == today }
                    views.setTextViewText(
                        R.id.widget_list_counts,
                        context.getString(R.string.widget_list_counts, open.size, todayCount)
                    )
                    if (open.isEmpty()) {
                        views.setViewVisibility(R.id.widget_list, View.GONE)
                        views.setViewVisibility(R.id.widget_list_empty, View.VISIBLE)
                        views.setTextViewText(R.id.widget_list_empty, context.getString(R.string.widget_empty))
                    } else {
                        views.setViewVisibility(R.id.widget_list, View.VISIBLE)
                        views.setViewVisibility(R.id.widget_list_empty, View.GONE)
                    }
                }
            }

            // The data URI keeps each widget's adapter instance separate.
            val serviceIntent = Intent(context, TaskListWidgetService::class.java).apply {
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                data = Uri.parse("tasks-widget://list-service/$appWidgetId")
            }
            views.setRemoteAdapter(R.id.widget_list, serviceIntent)

            manager.updateAppWidget(appWidgetId, views)
        }

        private fun showEmpty(views: RemoteViews, message: String) {
            views.setTextViewText(R.id.widget_list_counts, message)
            views.setViewVisibility(R.id.widget_list, View.GONE)
            views.setViewVisibility(R.id.widget_list_empty, View.VISIBLE)
            views.setTextViewText(R.id.widget_list_empty, message)
        }
    }
}
