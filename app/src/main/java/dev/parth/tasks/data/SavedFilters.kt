package dev.parth.tasks.data

import android.content.Context
import dev.parth.tasks.TaskFilter
import org.json.JSONArray
import org.json.JSONObject

/** A named combination of filter chip, search text and project tag. */
data class SavedFilter(
    val name: String,
    val filter: String = TaskFilter.ALL.name,
    val search: String = "",
    val project: String? = null
)

/**
 * Stores saved filters as a tiny JSON array in SharedPreferences.
 * Synchronous and cheap; callers run it on the main thread or IO as needed.
 */
class SavedFilters(context: Context) {

    private val prefs = context.getSharedPreferences("saved_filters", Context.MODE_PRIVATE)

    fun list(): List<SavedFilter> {
        val raw = prefs.getString(KEY_FILTERS, null) ?: return emptyList()
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            array.optJSONObject(index)?.let(::toSavedFilter)
        }
    }

    /** Adds [filter], replacing any saved filter with the same name. */
    fun save(filter: SavedFilter) {
        val name = filter.name.trim()
        if (name.isEmpty()) return
        val entry = filter.copy(name = name)
        val current = list()
        val next = if (current.any { it.name == name }) {
            current.map { if (it.name == name) entry else it }
        } else {
            current + entry
        }
        write(next)
    }

    fun delete(name: String) {
        write(list().filterNot { it.name == name })
    }

    /** True when [filter] is exactly the current chip + search + project. */
    fun matches(filter: SavedFilter, currentFilter: String, search: String, project: String?): Boolean =
        filter.filter == currentFilter &&
            filter.search.trim() == search.trim() &&
            filter.project == project

    private fun write(filters: List<SavedFilter>) {
        val array = JSONArray()
        filters.forEach { filter ->
            array.put(
                JSONObject()
                    .put(KEY_NAME, filter.name)
                    .put(KEY_FILTER, filter.filter)
                    .put(KEY_SEARCH, filter.search)
                    .put(KEY_PROJECT, filter.project ?: JSONObject.NULL)
            )
        }
        prefs.edit().putString(KEY_FILTERS, array.toString()).apply()
    }

    private fun toSavedFilter(obj: JSONObject): SavedFilter? {
        val name = obj.optString(KEY_NAME).trim().takeIf { it.isNotEmpty() } ?: return null
        val filter = obj.optString(KEY_FILTER, TaskFilter.ALL.name)
            .takeIf { value -> TaskFilter.entries.any { it.name == value } }
            ?: TaskFilter.ALL.name
        val project = if (obj.isNull(KEY_PROJECT)) null else obj.optString(KEY_PROJECT).takeIf { it.isNotEmpty() }
        return SavedFilter(name = name, filter = filter, search = obj.optString(KEY_SEARCH), project = project)
    }

    private companion object {
        const val KEY_FILTERS = "filters"
        const val KEY_NAME = "name"
        const val KEY_FILTER = "filter"
        const val KEY_SEARCH = "search"
        const val KEY_PROJECT = "project"
    }
}
