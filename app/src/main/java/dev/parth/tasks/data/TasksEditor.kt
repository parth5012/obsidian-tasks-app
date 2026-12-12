package dev.parth.tasks.data

import java.time.DayOfWeek
import java.time.LocalDate

/**
 * Pure, line-level edits on Obsidian Tasks lines.
 *
 * Every function takes the exact raw line (optionally ending in \r) and returns
 * the edited line. Metadata the edit does not target is preserved verbatim.
 */
object TasksEditor {

    private val TASK_PREFIX = Regex("""^(\s*[-*] \[)(.)(\])(.*)$""")
    private val TASK_LINE = Regex("""^\s*(?:[-*+]|\d+[.)])\s+\[.]\s""")
    private val PRIORITY_META = Regex("""🔺|⏫|🔼|🔽|⏬""")

    /**
     * Index where a newly added task belongs: directly above the first task
     * line, so new tasks appear at the top of the list. Without any task line
     * it goes above the first non-blank line, or at the end for an empty file.
     */
    fun taskInsertIndex(lines: List<String>): Int {
        val firstTask = lines.indexOfFirst { TASK_LINE.containsMatchIn(it) }
        if (firstTask >= 0) return firstTask
        return lines.indexOfFirst { it.isNotBlank() }.takeIf { it >= 0 } ?: lines.size
    }

    private fun editCore(line: String, transform: (MatchResult) -> String): String {
        val hasCr = line.endsWith("\r")
        val core = if (hasCr) line.dropLast(1) else line
        val match = TASK_PREFIX.find(core) ?: return line
        val result = transform(match)
        return if (hasCr) result + "\r" else result
    }

    private fun removeDate(body: String, emoji: String): String =
        Regex("""\s*$emoji\s*\d{4}-\d{2}-\d{2}""").replace(body, "")

    private fun appendDate(body: String, emoji: String, date: LocalDate): String =
        body.trimEnd() + " $emoji $date"

    /** Toggle between `[ ]` and `[x]`, maintaining the `✅` completion date. */
    fun toggleDone(line: String, today: LocalDate): String = editCore(line) { m ->
        val prefix = m.groupValues[1]
        val status = m.groupValues[2]
        val close = m.groupValues[3]
        val rest = m.groupValues[4]
        when (status) {
            " " -> prefix + "x" + close + appendDate(removeDate(rest, DateKind.DONE.emoji), DateKind.DONE.emoji, today)
            "x", "X" -> prefix + " " + close + removeDate(rest, DateKind.DONE.emoji)
            "-" -> prefix + " " + close + removeDate(rest, DateKind.CANCELLED.emoji)
            else -> m.value
        }
    }

    /** Set or clear one date field, leaving all other metadata untouched. */
    fun setDate(line: String, kind: DateKind, date: LocalDate?): String = editCore(line) { m ->
        var rest = removeDate(m.groupValues[4], kind.emoji)
        if (date != null) rest = appendDate(rest, kind.emoji, date)
        m.groupValues[1] + m.groupValues[2] + m.groupValues[3] + rest
    }

    fun setPriority(line: String, priority: Priority): String = editCore(line) { m ->
        val rest = PRIORITY_META.replace(m.groupValues[4], "").trimEnd()
        val suffix = if (priority == Priority.NORMAL) "" else " ${priority.emoji}"
        m.groupValues[1] + m.groupValues[2] + m.groupValues[3] + rest + suffix
    }

    /** Replace the title while keeping every metadata token in its original order. */
    fun setTitle(line: String, newTitle: String): String = editCore(line) { m ->
        val tokens = TasksParser.metadataTokens(m.groupValues[4])
        val rebuilt = buildString {
            append(newTitle.trim())
            tokens.forEach { append(' ').append(it.trim()) }
        }
        m.groupValues[1] + m.groupValues[2] + m.groupValues[3] + if (rebuilt.isEmpty()) "" else " $rebuilt"
    }

    /** Build a brand-new task line, e.g. `- [ ] #todo Buy milk`. */
    fun composeNewTask(title: String, defaultTag: String): String {
        val tag = defaultTag.trim()
        val prefix = if (tag.isEmpty()) "" else "$tag "
        return "- [ ] $prefix${title.trim()}"
    }

    /**
     * Build a task line from structured fields, in the same metadata order the
     * Obsidian Tasks plugin writes: tag, title, dates, priority, recurrence.
     */
    fun composeTask(
        title: String,
        defaultTag: String,
        due: LocalDate? = null,
        scheduled: LocalDate? = null,
        start: LocalDate? = null,
        priority: Priority = Priority.NORMAL,
        recurrence: String? = null,
        startWork: Boolean = false
    ): String {
        val parts = mutableListOf("- [ ]")
        defaultTag.trim().takeIf { it.isNotEmpty() }?.let(parts::add)
        parts += title.trim()
        due?.let { parts += "${DateKind.DUE.emoji} $it" }
        scheduled?.let { parts += "${DateKind.SCHEDULED.emoji} $it" }
        start?.let { parts += "${DateKind.START.emoji} $it" }
        priority.emoji?.let(parts::add)
        recurrence?.trim()?.takeIf { it.isNotEmpty() }?.let { parts += "🔁 $it" }
        if (startWork) parts += "#working"
        return parts.joinToString(" ")
    }

    /** Work-state tags this app manages; only one is kept at a time. */
    val WORK_TAGS = listOf("#working", "#review")

    /**
     * Replace the work-state tag (`#working` / `#review`) on a line.
     * Pass null to clear it. Other tags and metadata are preserved.
     */
    fun setWorkTag(line: String, tag: String?): String = editCore(line) { m ->
        var rest = WORK_TAGS.fold(m.groupValues[4]) { acc, t ->
            Regex("""\s*${Regex.escape(t)}(?=\s|$)""").replace(acc, "")
        }.trimEnd()
        if (tag != null) rest = "$rest $tag"
        m.groupValues[1] + m.groupValues[2] + m.groupValues[3] + rest
    }

    // ---- recurrence -------------------------------------------------------

    private val RECURRENCE_RULE =
        Regex("""every\s+(?:(\d+)\s+)?(weekdays?|days?|weeks?|months?|years?)""", RegexOption.IGNORE_CASE)

    fun parseRecurrence(text: String?): RecurrenceRule? {
        if (text == null) return null
        val match = RECURRENCE_RULE.find(text) ?: return null
        val count = match.groupValues[1].toIntOrNull() ?: 1
        val unit = when (match.groupValues[2].lowercase().removeSuffix("s")) {
            "day" -> RecurrenceRule.Unit.DAY
            "week" -> RecurrenceRule.Unit.WEEK
            "month" -> RecurrenceRule.Unit.MONTH
            "year" -> RecurrenceRule.Unit.YEAR
            "weekday" -> RecurrenceRule.Unit.WEEKDAY
            else -> return null
        }
        return RecurrenceRule(count, unit)
    }

    /**
     * The next instance of a completed recurring task, mirroring the Tasks
     * plugin: the task is reopened and every date is moved forward until it is
     * after [done]. Returns null when there is nothing to repeat.
     */
    fun nextOccurrence(task: Task, done: LocalDate): String? {
        val rule = parseRecurrence(task.recurrence) ?: return null
        var line = editCore(task.raw) { m ->
            m.groupValues[1] + " " + m.groupValues[3] + m.groupValues[4]
        }
        line = setDate(line, DateKind.DONE, null)
        line = setDate(line, DateKind.CANCELLED, null)
        listOf(
            DateKind.DUE to task.due,
            DateKind.SCHEDULED to task.scheduled,
            DateKind.START to task.start
        ).forEach { (kind, date) ->
            val target = date ?: return@forEach
            // Always advance at least one interval, matching the Tasks plugin:
            // a due date still in the future must not be reused for the next occurrence.
            var next = rule.next(target)
            while (!next.isAfter(done)) next = rule.next(next)
            line = setDate(line, kind, next)
        }
        return line
    }
}

data class RecurrenceRule(val count: Int, val unit: Unit) {

    enum class Unit { DAY, WEEK, MONTH, YEAR, WEEKDAY }

    fun next(date: LocalDate): LocalDate = when (unit) {
        Unit.DAY -> date.plusDays(count.toLong())
        Unit.WEEK -> date.plusWeeks(count.toLong())
        Unit.MONTH -> date.plusMonths(count.toLong())
        Unit.YEAR -> date.plusYears(count.toLong())
        Unit.WEEKDAY -> {
            var next = date.plusDays(1)
            while (next.dayOfWeek == DayOfWeek.SATURDAY || next.dayOfWeek == DayOfWeek.SUNDAY) {
                next = next.plusDays(1)
            }
            next
        }
    }
}
