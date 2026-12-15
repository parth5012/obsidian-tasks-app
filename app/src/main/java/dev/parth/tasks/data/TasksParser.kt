package dev.parth.tasks.data

import java.time.LocalDate

/**
 * Parses Obsidian Tasks plugin lines, for example:
 *
 *     - [ ] #todo Daa file 14-15 📅 2026-12-04
 *     - [x] #todo aml assignment 📅 2026-11-25 ✅ 2026-11-23
 *     - [ ] #todo Notes for system design #later
 */
object TasksParser {

    /** `- [ ] body`, `* [x] body`, with optional indentation for nested tasks. */
    private val TASK_LINE = Regex("""^(\s*[-*]) \[(.)\](?: (.*))?$""")

    private val DATE_META = Regex("""(📅|⏳|🛫|✅|❌|➕)\s*(\d{4}-\d{2}-\d{2})""")
    private val REMINDER_META = Regex("""⏰\s*\d{1,2}:\d{2}""")
    private val PRIORITY_META = Regex("""🔺|⏫|🔼|🔽|⏬""")
    private val RECURRENCE_META = Regex("""🔁\s*(.+?)(?=\s*(?:🔺|⏫|🔼|🔽|⏬|📅|⏳|🛫|✅|❌|➕|🆔|⏰|⛔)|$)""")
    private val BLOCK_ID_META = Regex("""🆔\s*\S+""")
    /**
     * `⛔ id, id2` or `⛔ id1 id2`. The id list stops at the next metadata marker so a
     * trailing `📅 2026-12-04` is not mistaken for an id. Ids may carry a leading `#`;
     * that is normalized away when matching (see [Dependencies]).
     */
    private val DEPENDS_META =
        Regex("""⛔\s*([^\s,]+(?:[\s,]+[^\s,]+)*?)(?=\s*(?:🔺|⏫|🔼|🔽|⏬|📅|⏳|🛫|✅|❌|➕|🆔|⏰|🔁)|$)""")
    private val ID_SEPARATOR = Regex("""[,\s]+""")
    private val TAG = Regex("""(?:^|\s)(#[^\s#]+)""")
    private val WHITESPACE = Regex("""\s+""")

    /** Every metadata span in the body, in order of appearance. */
    internal fun metadataRanges(body: String): List<IntRange> {
        val ranges = mutableListOf<IntRange>()
        DATE_META.findAll(body).forEach { ranges += it.range }
        REMINDER_META.findAll(body).forEach { ranges += it.range }
        PRIORITY_META.findAll(body).forEach { ranges += it.range }
        RECURRENCE_META.findAll(body).forEach { ranges += it.range }
        BLOCK_ID_META.findAll(body).forEach { ranges += it.range }
        DEPENDS_META.findAll(body).forEach { ranges += it.range }
        return ranges.sortedBy { it.first }
    }

    internal fun metadataTokens(body: String): List<String> =
        metadataRanges(body).map { body.substring(it) }

    private fun titleOf(body: String): String {
        val ranges = metadataRanges(body)
        val sb = StringBuilder()
        var cursor = 0
        for (range in ranges) {
            if (range.first >= cursor) sb.append(body, cursor, range.first)
            cursor = maxOf(cursor, range.last + 1)
        }
        sb.append(body, cursor, body.length)
        return sb.toString().replace(WHITESPACE, " ").trim()
    }

    fun parseLine(line: String, lineIndex: Int): Task? {
        val core = line.removeSuffix("\r")
        val match = TASK_LINE.matchEntire(core) ?: return null
        val statusChar = match.groupValues[2].first()
        val body = match.groupValues[3]

        val status = when (statusChar) {
            ' ' -> TaskStatus.TODO
            'x', 'X' -> TaskStatus.DONE
            '-' -> TaskStatus.CANCELLED
            else -> TaskStatus.OTHER
        }

        val dates = mutableMapOf<DateKind, LocalDate>()
        DATE_META.findAll(body).forEach { m ->
            val kind = DateKind.entries.firstOrNull { it.emoji == m.groupValues[1] } ?: return@forEach
            runCatching { LocalDate.parse(m.groupValues[2]) }.getOrNull()?.let { dates[kind] = it }
        }

        val title = titleOf(body)
        val tags = TAG.findAll(title).map { it.groupValues[1] }.toList()
        val priority = PRIORITY_META.find(body)?.value?.let(Priority::fromEmoji) ?: Priority.NORMAL
        val recurrence = RECURRENCE_META.find(body)?.groupValues?.get(1)?.trim()
        val blockId = BLOCK_ID_META.find(body)?.value?.removePrefix("🆔")?.trim()
        val dependsOn = DEPENDS_META.find(body)?.groupValues?.get(1)
            ?.split(ID_SEPARATOR)
            ?.map { it.trim().trimStart('#') }
            ?.filter { it.isNotEmpty() }
            ?.distinct()
            ?: emptyList()

        return Task(
            lineIndex = lineIndex,
            raw = line,
            status = status,
            statusChar = statusChar,
            title = title,
            tags = tags,
            due = dates[DateKind.DUE],
            scheduled = dates[DateKind.SCHEDULED],
            start = dates[DateKind.START],
            done = dates[DateKind.DONE],
            cancelled = dates[DateKind.CANCELLED],
            created = dates[DateKind.CREATED],
            recurrence = recurrence,
            blockId = blockId,
            priority = priority,
            dependsOn = dependsOn
        )
    }

    fun parseFile(content: String): List<Task> =
        content.split("\n").mapIndexedNotNull { index, line -> parseLine(line, index) }
}
