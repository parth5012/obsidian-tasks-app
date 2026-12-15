package dev.parth.tasks.data

import java.time.LocalDate

enum class TaskStatus { TODO, DONE, CANCELLED, OTHER }

enum class Priority(val emoji: String?) {
    HIGHEST("🔺"),
    HIGH("⏫"),
    MEDIUM("🔼"),
    NORMAL(null),
    LOW("🔽"),
    LOWEST("⏬");

    val sortOrder: Int
        get() = when (this) {
            HIGHEST -> 0
            HIGH -> 1
            MEDIUM -> 2
            NORMAL -> 3
            LOW -> 4
            LOWEST -> 5
        }

    companion object {
        fun fromEmoji(value: String): Priority? = entries.firstOrNull { it.emoji == value }
    }
}

enum class DateKind(val emoji: String) {
    DUE("📅"),
    SCHEDULED("⏳"),
    START("🛫"),
    DONE("✅"),
    CANCELLED("❌"),
    CREATED("➕")
}

/**
 * One Obsidian Tasks plugin task line.
 *
 * [raw] is the exact line as it appears in the file, including a trailing \r on
 * CRLF files. Edits target this exact text so nothing outside the task is lost.
 */
data class Task(
    val lineIndex: Int,
    val raw: String,
    val status: TaskStatus,
    val statusChar: Char,
    val title: String,
    val tags: List<String>,
    val due: LocalDate?,
    val scheduled: LocalDate?,
    val start: LocalDate?,
    val done: LocalDate?,
    val cancelled: LocalDate?,
    val created: LocalDate?,
    val recurrence: String?,
    /**
     * The `🆔 id` value. In the Tasks plugin `🆔` is the task id, and this field
     * already holds it; it is also what `⛔ depends on` entries refer to.
     */
    val blockId: String?,
    val priority: Priority,
    /** Ids listed after `⛔` (depends on). Empty when the task has no dependency. */
    val dependsOn: List<String> = emptyList()
) {
    val isCompleted: Boolean
        get() = status == TaskStatus.DONE || status == TaskStatus.CANCELLED

    /** Earliest of due/scheduled/start, used for sorting and filtering. */
    val relevantDate: LocalDate?
        get() = listOfNotNull(due, scheduled, start).minOrNull()

    /** Every date this task is pinned to, for calendar grouping. */
    val dates: List<LocalDate>
        get() = listOfNotNull(due, scheduled, start).distinct()

    /** Leading-space indentation, used to render nested subtasks. */
    val indent: Int
        get() = raw.takeWhile { it == ' ' }.length
}
