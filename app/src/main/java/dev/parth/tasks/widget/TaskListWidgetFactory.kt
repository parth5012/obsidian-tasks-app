package dev.parth.tasks.widget

import android.content.Context
import android.view.View
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import dev.parth.tasks.R
import dev.parth.tasks.data.Task
import java.time.LocalDate

/**
 * Supplies the rows for the list widget. Runs on the service's binder thread, so
 * reading the vault file here is fine and keeps the provider's update light.
 */
class TaskListWidgetFactory(
    private val context: Context,
    private val appWidgetId: Int
) : RemoteViewsService.RemoteViewsFactory {

    private var tasks: List<Task> = emptyList()
    private var today: LocalDate = LocalDate.now()

    override fun onCreate() = Unit

    override fun onDataSetChanged() {
        today = LocalDate.now()
        tasks = when (val data = WidgetSupport.load(context)) {
            is WidgetData.Loaded ->
                WidgetSupport.sorted(WidgetSupport.openTasks(data.tasks)).take(MAX_ROWS)

            WidgetData.NoSource -> emptyList()
            is WidgetData.Failed -> emptyList()
        }
    }

    override fun onDestroy() {
        tasks = emptyList()
    }

    override fun getCount(): Int = tasks.size

    override fun getViewAt(position: Int): RemoteViews? {
        val task = tasks.getOrNull(position) ?: return null
        val views = RemoteViews(context.packageName, R.layout.widget_list_row)
        views.setTextViewText(R.id.widget_list_title, task.title)

        val label = WidgetSupport.dateLabel(task, today)
        if (label.isEmpty()) {
            views.setViewVisibility(R.id.widget_list_date, View.GONE)
        } else {
            views.setViewVisibility(R.id.widget_list_date, View.VISIBLE)
            views.setTextViewText(R.id.widget_list_date, label)
        }

        views.setOnClickPendingIntent(
            R.id.widget_list_done,
            WidgetSupport.completeIntent(context, KIND, appWidgetId, position + 1, ROW_ACTION_COMPLETE, task)
        )
        views.setOnClickPendingIntent(
            R.id.widget_list_row,
            WidgetSupport.openAppIntent(context, KIND, appWidgetId, position + 1, ROW_ACTION_OPEN)
        )
        return views
    }

    override fun getLoadingView(): RemoteViews? = null

    override fun getViewTypeCount(): Int = 1

    override fun getItemId(position: Int): Long =
        tasks.getOrNull(position)?.lineIndex?.toLong() ?: position.toLong()

    override fun hasStableIds(): Boolean = false

    companion object {
        const val MAX_ROWS = 50
        private const val KIND = "list-row"
        private const val ROW_ACTION_OPEN = 1
        private const val ROW_ACTION_COMPLETE = 2
    }
}
