package dev.parth.tasks.ui

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/** A recognised natural-language date token inside typed text. */
data class DateShortcut(val token: String, val date: LocalDate, val remaining: String)

/** A recognised natural-language time token inside typed text. */
data class TimeShortcut(val token: String, val time: LocalTime, val remaining: String)

/** Quick-add text with its first date and time shortcuts pulled out. */
data class ParsedInput(
    val text: String,
    val due: LocalDate?,
    val reminder: LocalTime?,
    val tags: List<String>
)

/** Inline helpers for the quick-add bar and the new-task sheet. */
object InputSuggestions {

    private val SHORT_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE, MMM d")

    private val WEEKDAYS: Map<String, DayOfWeek> = buildMap {
        DayOfWeek.entries.forEach { day ->
            val name = day.name.lowercase()
            put(name, day)
            put(name.take(3), day)
        }
    }

    /** "5pm", "5:30pm", "17:30", "9am" or "at 9"; the "at " prefix is optional. */
    private val TIME_TOKEN: Regex =
        Regex("""(?i)(?:^|\s)(at\s+)?(\d{1,2})(?::(\d{2}))?(am|pm)?(?=[\s.,;!?]|$)""")

    private val TAG: Regex = Regex("""(?:^|\s)(#[^\s]+)""")

    private fun nextWeekday(from: LocalDate, day: DayOfWeek): LocalDate {
        val delta = (day.value - from.dayOfWeek.value + 7) % 7
        return from.plusDays(delta.toLong())
    }

    private fun resolve(token: String, today: LocalDate): LocalDate? {
        val word = token.lowercase().trimEnd(',', '.')
        return when (word) {
            "today", "tod" -> today
            "tomorrow", "tom" -> today.plusDays(1)
            else -> WEEKDAYS[word]?.let { nextWeekday(today, it) }
        }
    }

    private fun resolveTime(hour: Int, minute: Int, meridiem: String?): LocalTime? {
        if (minute !in 0..59) return null
        if (meridiem != null) {
            if (hour !in 1..12) return null
            val h = hour % 12 + (if (meridiem.equals("pm", ignoreCase = true)) 12 else 0)
            return LocalTime.of(h, minute)
        }
        return if (hour in 0..23) LocalTime.of(hour, minute) else null
    }

    /** First date token in [text]; [DateShortcut.remaining] is the text without it. */
    fun findDateShortcut(text: String, today: LocalDate = LocalDate.now()): DateShortcut? {
        for (match in Regex("""(?:^|\s)(\S+)""").findAll(text)) {
            val token = match.groupValues[1]
            val date = resolve(token, today) ?: continue
            val remaining = text
                .removeRange(match.range.last - token.length + 1, match.range.last + 1)
                .replace(Regex("""\s{2,}"""), " ")
                .trim()
            return DateShortcut(token, date, remaining)
        }
        return null
    }

    fun formatDate(date: LocalDate): String = date.format(SHORT_DATE)

    /**
     * First time token in [text], e.g. "5pm", "5:30pm", "17:30", "9am" or "at 9"
     * ([TimeShortcut.remaining] is the text without it). A bare number is only a
     * time when prefixed with "at".
     */
    fun findTimeShortcut(text: String): TimeShortcut? {
        for (match in TIME_TOKEN.findAll(text)) {
            val at = match.groups[1]?.value
            val hour = match.groupValues[2].toIntOrNull() ?: continue
            val minuteGroup = match.groups[3]?.value
            val meridiem = match.groups[4]?.value
            if (at == null && minuteGroup == null && meridiem == null) continue
            val time = resolveTime(hour, minuteGroup?.toInt() ?: 0, meridiem) ?: continue
            val start = match.range.first +
                if (match.value.firstOrNull()?.isWhitespace() == true) 1 else 0
            val remaining = text
                .removeRange(start, match.range.last + 1)
                .replace(Regex("""\s{2,}"""), " ")
                .trim()
            return TimeShortcut(match.value.trim(), time, remaining)
        }
        return null
    }

    /**
     * Pulls the first date shortcut and the first time shortcut out of [text]
     * (each at most once). #tags stay in [ParsedInput.text] and are also listed
     * in [ParsedInput.tags].
     */
    fun parse(text: String, today: LocalDate = LocalDate.now()): ParsedInput {
        val dateShortcut = findDateShortcut(text, today)
        val withoutDate = if (dateShortcut != null) removeToken(text, dateShortcut.token) else text
        val timeShortcut = findTimeShortcut(withoutDate)
        val cleaned = timeShortcut?.remaining ?: withoutDate
        val tags = TAG.findAll(cleaned).map { it.groupValues[1] }.toList()
        return ParsedInput(cleaned, dateShortcut?.date, timeShortcut?.time, tags)
    }

    /** Removes the first whole-word occurrence of [token], collapsing the gap. */
    private fun removeToken(text: String, token: String): String {
        val match = Regex("""(?:^|\s)${Regex.escape(token)}(?=\s|$)""").find(text) ?: return text
        val start = match.range.last - token.length + 1
        return text
            .removeRange(start, start + token.length)
            .replace(Regex("""\s{2,}"""), " ")
            .trim()
    }

    /** The partially typed tag at the end of [text], e.g. "#ve". */
    fun trailingTag(text: String): String? =
        Regex("""(?:^|\s)(#[^\s]*)$""").find(text)?.groupValues?.get(1)

    /** Replaces the trailing partial tag with [tag] plus a trailing space. */
    fun applyTag(text: String, tag: String): String {
        val match = Regex("""(?:^|\s)(#[^\s]*)$""").find(text) ?: return text
        val partial = match.groupValues[1]
        val start = match.range.last - partial.length + 1
        return text.substring(0, start) + tag + " "
    }

    /** Known tags matching the partial [query] ("#ve" -> "#vela"). */
    fun matchingTags(known: List<String>, query: String): List<String> {
        val q = query.removePrefix("#")
        return known
            .filter { it.startsWith("#") && it.removePrefix("#").contains(q, ignoreCase = true) }
            .distinct()
            .take(8)
    }
}
