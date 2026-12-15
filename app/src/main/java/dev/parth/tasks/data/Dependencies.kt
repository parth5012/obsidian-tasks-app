package dev.parth.tasks.data

/**
 * Obsidian Tasks dependency helpers (`🆔 id` + `⛔ depends on`).
 *
 * A dependency only blocks while it is open: once the task it points at is
 * completed (done or cancelled) it no longer blocks. Ids are compared after
 * trimming whitespace and dropping a leading `#`, so `⛔ #abc` matches `🆔 abc`.
 * Duplicate ids are tolerated: the first open task with an id wins, and a task
 * never blocks itself.
 */
object Dependencies {

    /** The task id of [task], or null when it has no (non-blank) `🆔`. */
    fun idOf(task: Task): String? = task.blockId?.trim()?.takeIf { it.isNotEmpty() }

    /** True when at least one dependency of [task] is still open. */
    fun isBlocked(task: Task, all: List<Task>): Boolean = blockers(task, all).isNotEmpty()

    /** Open tasks that [task] depends on, in dependency order. */
    fun blockers(task: Task, all: List<Task>): List<Task> {
        val open = openById(all)
        return dependencyIds(task).mapNotNull { open[it] }
    }

    /** Dependency ids of [task] that match no task at all (typos, deleted tasks). */
    fun missing(task: Task, all: List<Task>): List<String> {
        val known = all.mapNotNull { idOf(it) }.mapTo(mutableSetOf()) { normalize(it) }
        return task.dependsOn.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
            .filter { normalize(it) !in known }
    }

    /**
     * One-line reason the task cannot be worked on, or null when it is free.
     * Includes open blockers (by title) and unknown dependency ids, truncated
     * to roughly 80 characters.
     */
    fun describe(task: Task, all: List<Task>): String? {
        val names = blockers(task, all).map { it.title.trim().ifEmpty { idOf(it) ?: "?" } } +
            missing(task, all).map { "$it (missing)" }
        if (names.isEmpty()) return null
        val text = "Blocked by " + names.joinToString(", ")
        return if (text.length <= 80) text else text.take(77).trimEnd() + "…"
    }

    private fun dependencyIds(task: Task): List<String> {
        val selfId = idOf(task)?.let(::normalize)
        return task.dependsOn.map { normalize(it) }
            .filter { it.isNotEmpty() && it != selfId }
            .distinct()
    }

    /** id -> first open task carrying it. */
    private fun openById(all: List<Task>): Map<String, Task> {
        val byId = LinkedHashMap<String, Task>()
        for (task in all) {
            if (task.isCompleted) continue
            val id = idOf(task)?.let(::normalize) ?: continue
            byId.getOrPut(id) { task }
        }
        return byId
    }

    private fun normalize(id: String): String = id.trim().trimStart('#').trim()
}
