package dev.parth.tasks.reminders

import java.time.LocalTime
import java.time.format.DateTimeFormatter

/**
 * The optional `⏰ HH:mm` reminder marker on a task line.
 *
 * It is not an Obsidian Tasks metadata field, so it is kept as free text in the
 * line: [setReminderTime] edits it in place and leaves every other token alone,
 * [parseReminderTime] reads it back.
 */
object ReminderTime {

    const val MARKER = "⏰"

    /** Same task-line shape [dev.parth.tasks.data.TasksEditor] edits. */
    private val TASK_PREFIX = Regex("""^(\s*[-*] \[)(.)(\])(.*)$""")
    private val REMINDER = Regex("""\s*⏰\s*\d{1,2}:\d{2}""")
    private val REMINDER_PARTS = Regex("""⏰\s*(\d{1,2}):(\d{2})""")
    private val SPACES = Regex("""\s{2,}""")
    private val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

    /** The reminder time on [raw], or null when the line has no (valid) marker. */
    fun parseReminderTime(raw: String): LocalTime? {
        val match = REMINDER_PARTS.find(raw.removeSuffix("\r")) ?: return null
        val hour = match.groupValues[1].toIntOrNull() ?: return null
        val minute = match.groupValues[2].toIntOrNull() ?: return null
        if (hour !in 0..23 || minute !in 0..59) return null
        return LocalTime.of(hour, minute)
    }

    /**
     * Set or clear the reminder marker, preserving everything else on the line
     * (including a trailing \r). Any existing marker is replaced; a non-task
     * line is returned unchanged.
     */
    fun setReminderTime(line: String, time: LocalTime?): String {
        val hasCr = line.endsWith("\r")
        val core = if (hasCr) line.dropLast(1) else line
        val match = TASK_PREFIX.find(core) ?: return line
        val body = REMINDER.replace(match.groupValues[4], "").trimEnd()
        val suffix = if (time == null) "" else " $MARKER ${format(time)}"
        val result = match.groupValues[1] + match.groupValues[2] + match.groupValues[3] + body + suffix
        return if (hasCr) result + "\r" else result
    }

    /** [text] with any reminder marker removed, for display. */
    fun stripReminderTime(text: String): String =
        SPACES.replace(REMINDER.replace(text.removeSuffix("\r"), ""), " ").trim()

    internal fun format(time: LocalTime): String = time.format(TIME)
}
