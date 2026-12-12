package dev.parth.tasks.ui

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** A recognised natural-language date token inside typed text. */
data class DateShortcut(val token: String, val date: LocalDate, val remaining: String)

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

    /** First date token in [text]; [DateShortcut.remaining] is the text without it. */
    fun findDateShortcut(text: String, today: LocalDate = LocalDate.now()): DateShortcut? {
        for (match in Regex("""(?:^|\s)(\S+)""").findAll(text)) {
            val token = match.groupValues[1]
            val date = resolve(token, today) ?: continue
            val remaining = text
                .removeRange(match.range.first + 1, match.range.last + 1)
                .replace(Regex("""\s{2,}"""), " ")
                .trim()
            return DateShortcut(token, date, remaining)
        }
        return null
    }

    fun formatDate(date: LocalDate): String = date.format(SHORT_DATE)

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
