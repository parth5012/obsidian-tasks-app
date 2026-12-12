package dev.parth.tasks.export

import dev.parth.tasks.data.Task
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/**
 * Builds an RFC 5545 VCALENDAR from open tasks, one all-day event per task
 * date. Pure JVM so it can be unit tested without Android.
 */
object IcsExporter {

    private const val CRLF = "\r\n"
    private const val PRODID = "-//dev.parth.tasks//Tasks Export//EN"
    private const val FOLD_LIMIT = 75

    private val DATE = DateTimeFormatter.ofPattern("yyyyMMdd")
    private val STAMP = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'")

    fun suggestedFileName(): String = "tasks-export.ics"

    fun toIcs(tasks: List<Task>): String =
        toIcs(tasks, ZonedDateTime.now(ZoneOffset.UTC))

    /** Timestamp is injectable so tests can compare exact output. */
    fun toIcs(tasks: List<Task>, now: ZonedDateTime): String {
        val stamp = STAMP.format(now.withZoneSameInstant(ZoneOffset.UTC))
        val out = StringBuilder()
        line(out, "BEGIN:VCALENDAR")
        line(out, "VERSION:2.0")
        line(out, "PRODID:$PRODID")
        line(out, "CALSCALE:GREGORIAN")
        tasks.asSequence()
            .filter { !it.isCompleted && it.relevantDate != null }
            .sortedWith(compareBy<Task>({ it.relevantDate }, { it.lineIndex }))
            .forEach { task ->
                val date = task.relevantDate ?: return@forEach
                line(out, "BEGIN:VEVENT")
                line(out, "UID:${task.lineIndex}-${DATE.format(date)}@dev.parth.tasks")
                line(out, "DTSTAMP:$stamp")
                line(out, "DTSTART;VALUE=DATE:${DATE.format(date)}")
                line(out, "DTEND;VALUE=DATE:${DATE.format(date.plusDays(1))}")
                line(out, "SUMMARY:${escape(task.title)}")
                line(out, "END:VEVENT")
            }
        line(out, "END:VCALENDAR")
        return out.toString()
    }

    /** Escapes TEXT values: backslash first, then the RFC delimiters. */
    private fun escape(value: String): String = buildString {
        value.forEach { c ->
            when (c) {
                '\\' -> append("\\\\")
                ';' -> append("\\;")
                ',' -> append("\\,")
                '\n' -> append("\\n")
                '\r' -> Unit
                else -> append(c)
            }
        }
    }

    /** Folds at 75 octets without splitting a code point; continuation lines start with a space. */
    private fun fold(value: String): String {
        val out = StringBuilder()
        var used = 0
        var i = 0
        while (i < value.length) {
            val cp = value.codePointAt(i)
            val chunk = String(Character.toChars(cp))
            val size = chunk.toByteArray(Charsets.UTF_8).size
            if (used + size > FOLD_LIMIT) {
                out.append(CRLF).append(' ')
                used = 1
            }
            out.append(chunk)
            used += size
            i += Character.charCount(cp)
        }
        return out.toString()
    }

    private fun line(out: StringBuilder, value: String) {
        out.append(fold(value)).append(CRLF)
    }
}
