package dev.parth.tasks.data

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit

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

    private val WEEKDAYS = mapOf(
        "monday" to DayOfWeek.MONDAY,
        "tuesday" to DayOfWeek.TUESDAY,
        "wednesday" to DayOfWeek.WEDNESDAY,
        "thursday" to DayOfWeek.THURSDAY,
        "friday" to DayOfWeek.FRIDAY,
        "saturday" to DayOfWeek.SATURDAY,
        "sunday" to DayOfWeek.SUNDAY
    )

    private val WEEKDAY_NAME =
        Regex("""\b(monday|tuesday|wednesday|thursday|friday|saturday|sunday)\b""")

    private val RECURRENCE_RULE =
        Regex("""every\s+(?:(\d+)\s+)?(weekdays?|days?|weeks?|months?|years?)""", RegexOption.IGNORE_CASE)

    private val MONTH_DAY_SUFFIX =
        Regex("""\bon\s+(?:the\s+)?(\d{1,2})(?:st|nd|rd|th)?\b""", RegexOption.IGNORE_CASE)

    private val WHEN_DONE_SUFFIX = Regex("""\bwhen\s+done\b""", RegexOption.IGNORE_CASE)

    private val ON_COMPLETE_META = Regex("""🏁\s*(delete|keep)\b""", RegexOption.IGNORE_CASE)

    private val ON_COMPLETE_ANY = Regex("""\s*🏁(?:\s*(?:delete|keep))?""", RegexOption.IGNORE_CASE)

    /**
     * Parse a Tasks-plugin recurrence string. Supports the plain interval forms
     * (`every 3 days`), weekday bases (`every week on monday`, `every monday`),
     * month-day bases (`every month on the 15th`) and the `when done` suffix
     * which switches the base date to the completion date.
     */
    fun parseRecurrence(text: String?): RecurrenceRule? {
        if (text == null) return null
        val normalized = text.lowercase().replace(Regex("""\s+"""), " ").trim()
        val whenDone = WHEN_DONE_SUFFIX.containsMatchIn(normalized)

        val match = RECURRENCE_RULE.find(normalized)
        if (match != null) {
            val count = match.groupValues[1].toIntOrNull() ?: 1
            val unit = when (match.groupValues[2].removeSuffix("s")) {
                "day" -> RecurrenceRule.Unit.DAY
                "week" -> RecurrenceRule.Unit.WEEK
                "month" -> RecurrenceRule.Unit.MONTH
                "year" -> RecurrenceRule.Unit.YEAR
                "weekday" -> RecurrenceRule.Unit.WEEKDAY
                else -> return null
            }
            val tail = normalized.substring(match.range.last + 1)
            val weekday = WEEKDAY_NAME.find(tail)?.groupValues?.get(1)?.let(WEEKDAYS::get)
            val monthDay = MONTH_DAY_SUFFIX.find(tail)?.groupValues?.get(1)?.toIntOrNull()
                ?.takeIf { it in 1..31 }
            return RecurrenceRule(
                count = count,
                unit = unit,
                weekday = weekday,
                monthDay = if (weekday == null && unit == RecurrenceRule.Unit.MONTH) monthDay else null,
                whenDone = whenDone
            )
        }

        val bareWeekday = WEEKDAY_NAME.find(normalized)
        if (bareWeekday != null) {
            return RecurrenceRule(
                count = 1,
                unit = RecurrenceRule.Unit.WEEK,
                weekday = WEEKDAYS.getValue(bareWeekday.groupValues[1]),
                whenDone = whenDone
            )
        }
        return null
    }

    /**
     * The next instance of a completed recurring task, mirroring the Tasks
     * plugin: the task is reopened and every date is moved forward until it is
     * after [done]. Returns null when there is nothing to repeat.
     *
     * With a `when done` rule the completion date is the base: dates are always
     * at least one interval ahead of [done], regardless of the task's own date.
     */
    fun nextOccurrence(task: Task, done: LocalDate): String? {
        val rule = parseRecurrence(task.recurrence) ?: return null
        var line = editCore(task.raw) { m ->
            m.groupValues[1] + " " + m.groupValues[3] + m.groupValues[4]
        }
        line = setDate(line, DateKind.DONE, null)
        line = setDate(line, DateKind.CANCELLED, null)
        val fields = listOf(
            DateKind.DUE to task.due,
            DateKind.SCHEDULED to task.scheduled,
            DateKind.START to task.start
        )
        if (rule.whenDone) {
            var base = rule.next(done)
            while (!base.isAfter(done)) base = rule.next(base)
            val anchor = task.due ?: task.scheduled ?: task.start
            fields.forEach { (kind, date) ->
                if (date == null) return@forEach
                val offset = if (anchor == null) 0L else ChronoUnit.DAYS.between(anchor, date)
                line = setDate(line, kind, base.plusDays(offset))
            }
        } else {
            fields.forEach { (kind, date) ->
                val target = date ?: return@forEach
                // Always advance at least one interval, matching the Tasks plugin:
                // a due date still in the future must not be reused for the next occurrence.
                var next = rule.next(target)
                while (!next.isAfter(done)) next = rule.next(next)
                line = setDate(line, kind, next)
            }
        }
        return line
    }

    // ---- on completion (🏁) ------------------------------------------------

    /** What to do with the completed instance of a recurring task. */
    fun onComplete(task: Task): OnComplete =
        when (ON_COMPLETE_META.find(task.raw)?.groupValues?.get(1)?.lowercase()) {
            "delete" -> OnComplete.DELETE
            else -> OnComplete.KEEP
        }

    /** Strip a `🏁 delete` / `🏁 keep` marker from a line, preserving its line ending. */
    fun removeOnCompleteMarker(line: String): String {
        val hasCr = line.endsWith("\r")
        val core = if (hasCr) line.dropLast(1) else line
        val cleaned = ON_COMPLETE_ANY.replace(core, "")
        return if (hasCr) cleaned + "\r" else cleaned
    }
}

enum class OnComplete { KEEP, DELETE }

data class RecurrenceRule(
    val count: Int,
    val unit: Unit,
    val weekday: DayOfWeek? = null,
    val monthDay: Int? = null,
    val whenDone: Boolean = false
) {

    enum class Unit { DAY, WEEK, MONTH, YEAR, WEEKDAY }

    fun next(date: LocalDate): LocalDate = when {
        weekday != null -> {
            var next = date.plusDays(1)
            while (next.dayOfWeek != weekday) next = next.plusDays(1)
            if (count > 1) next = next.plusWeeks(count - 1L)
            next
        }
        monthDay != null -> {
            val shifted = date.plusMonths(count.toLong())
            shifted.withDayOfMonth(minOf(monthDay!!, shifted.lengthOfMonth()))
        }
        else -> when (unit) {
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
}
