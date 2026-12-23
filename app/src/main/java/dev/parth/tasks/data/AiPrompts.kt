package dev.parth.tasks.data

import java.time.LocalDate

/**
 * Prompts and answer parsers for the three AI tools: brain dump, break into
 * subtasks and weekly review.
 *
 * Pure Kotlin with java.time only, so everything here is unit-testable on the
 * JVM without an Android device.
 */
object AiPrompts {

    private val WHITESPACE = Regex("""\s+""")
    private val STEP_PREFIX = Regex("""^(?:[-*+]\s+|\d+[.)]\s*)""")
    private const val TASK_PREFIX = "- [ ]"
    private const val MAX_STEPS = 8
    private const val MAX_LISTED = 10

    // ---- brain dump -------------------------------------------------------

    /** Turn free text into Obsidian Tasks lines, resolving relative dates. */
    fun brainDumpPrompt(text: String, today: LocalDate, defaultTag: String): String {
        val tag = defaultTag.trim().ifEmpty { "#todo" }
        return buildString {
            appendLine("You turn free-form notes into Obsidian Tasks lines for a todo file.")
            appendLine()
            appendLine("Output rules:")
            appendLine("- One task per line, in exactly this format: $TASK_PREFIX $tag <title>")
            appendLine("- Put $tag right after \"$TASK_PREFIX \", then a short, actionable title.")
            appendLine("- You may append metadata after the title, in this order:")
            appendLine("  due date \" 📅 yyyy-mm-dd\", scheduled date \" ⏳ yyyy-mm-dd\",")
            appendLine("  priority \" 🔺\" (highest), \" ⏫\", \" 🔼\", \" 🔽\" or \" ⏬\" (lowest),")
            appendLine("  and any extra \"#tag\".")
            appendLine("- Resolve relative dates (\"today\", \"tomorrow\", \"next friday\", \"in 3 days\")")
            appendLine("  against today: $today (${today.dayOfWeek}). Always write yyyy-mm-dd.")
            appendLine("- Split separate actions into separate lines. Omit a date when none is implied.")
            appendLine("- Reply with only the task lines: no explanation, no numbering, no code fence.")
            appendLine()
            appendLine("Notes:")
            append(text.trim())
        }
    }

    /** Keep the task lines from a model answer, one space between words. */
    fun parseTaskLines(answer: String): List<String> =
        stripFences(answer)
            .lineSequence()
            .map { it.trim() }
            .filter { it.startsWith(TASK_PREFIX) }
            .map { WHITESPACE.replace(it, " ") }
            .filter { it.length > TASK_PREFIX.length }
            .distinct()
            .toList()

    // ---- break into subtasks ----------------------------------------------

    /** Ask for 2-6 concrete steps for one task. */
    fun subtaskPrompt(title: String, tags: List<String>): String = buildString {
        appendLine("Break this todo into 2 to 6 concrete, actionable subtasks.")
        appendLine()
        appendLine("Todo: ${title.trim()}")
        val cleanTags = tags.map { it.trim() }.filter { it.isNotEmpty() }
        if (cleanTags.isNotEmpty()) appendLine("Tags: ${cleanTags.joinToString(" ")}")
        appendLine()
        appendLine("Rules:")
        appendLine("- One subtask per line, in the order they should be done.")
        appendLine("- Each line is a single concrete action, plain text.")
        appendLine("- No numbering, no bullets, no markdown, no dates.")
        appendLine("- Reply with only the subtask lines.")
    }

    /** Strip bullets, numbering, backticks and fences from a steps answer. */
    fun parseSteps(answer: String): List<String> =
        stripFences(answer)
            .lineSequence()
            .map { it.trim() }
            .map { it.replace("`", "") }
            .map { it.replace(STEP_PREFIX, "") }
            .map { WHITESPACE.replace(it, " ").trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(MAX_STEPS)
            .toList()

    // ---- weekly review ----------------------------------------------------

    /** Compact snapshot of the task list plus the Now / Stuck / Next request. */
    fun weeklyReviewPrompt(tasks: List<Task>, today: LocalDate): String {
        val open = tasks.filter { !it.isCompleted }
        val overdue = open.filter { it.relevantDate?.isBefore(today) == true }
        val dueToday = open.filter { it.relevantDate == today }
        val upcoming = open.filter { task ->
            task.relevantDate?.let { it.isAfter(today) && it.isBefore(today.plusDays(8)) } == true
        }
        val doneRecently = tasks.count { task ->
            val date = when (task.status) {
                TaskStatus.DONE -> task.done
                TaskStatus.CANCELLED -> task.cancelled
                else -> null
            }
            date != null && !date.isBefore(today.minusDays(7))
        }
        val working = open.filter { it.tags.contains("#working") }
        val review = open.filter { it.tags.contains("#review") }

        return buildString {
            appendLine("You write a short weekly review for a todo list.")
            appendLine()
            appendLine("Today: $today (${today.dayOfWeek})")
            appendLine(
                "Open: ${open.size} · Overdue: ${overdue.size} · Today: ${dueToday.size} · " +
                    "Upcoming 7d: ${upcoming.size} · Done last 7d: $doneRecently"
            )
            taskSection("Overdue", overdue)
            taskSection("Today", dueToday)
            taskSection("#working", working)
            taskSection("#review", review)
            appendLine()
            appendLine("Write the review in markdown with exactly these three sections, in this order:")
            appendLine("## Now")
            appendLine("## Stuck")
            appendLine("## Next")
            appendLine()
            appendLine("Now: what to do today. Stuck: what is blocked or slipping. Next: what to line up.")
            appendLine("Each section has 1-3 bullets. Be concrete and terse: name the tasks and say what to do.")
            appendLine("No intro, no closing, no other headings.")
        }
    }

    /** Keep the markdown review, dropping any code fence lines. */
    fun parseReview(answer: String): String =
        stripFences(answer).replace("\r\n", "\n").trim()

    // ---- start work -------------------------------------------------------

    /**
     * Context for an agent run on [task]: the task itself, the notes and
     * subtasks nested under it, and a few nearby open tasks for awareness.
     */
    fun startWorkPrompt(task: Task, notes: List<String>, nearby: List<String>): String = buildString {
        appendLine("You are helping inside a personal todo list. Work on the task below.")
        appendLine()
        appendLine("Task line: ${task.raw.trim()}")
        task.title.takeIf { it.isNotBlank() }?.let { appendLine("Title: $it") }
        if (task.tags.isNotEmpty()) appendLine("Tags: ${task.tags.joinToString(" ")}")
        listOfNotNull(task.due, task.scheduled, task.start).takeIf { it.isNotEmpty() }
            ?.let { appendLine("Dates: ${it.joinToString(" ")}") }
        if (notes.isNotEmpty()) {
            appendLine()
            appendLine("Notes and subtasks already under it:")
            notes.take(10).forEach { appendLine("- $it") }
        }
        if (nearby.isNotEmpty()) {
            appendLine()
            appendLine("Other open tasks nearby (context only, do not work on them):")
            nearby.take(8).forEach { appendLine("- $it") }
        }
        appendLine()
        appendLine("Do the task as far as you can: give the concrete result (draft, research, plan or answer).")
        appendLine("Rules: max 8 short lines; each line starts with \"- \"; no preamble, no headings, no code fences;")
        appendLine("if it needs the user's decision, end with \"- Needs your input: <question>\".")
    }

    /** Keeps the agent answer as plain note lines (bullets preserved, fences dropped). */
    fun parseWorkNotes(answer: String): List<String> =
        stripFences(answer)
            .replace("\r\n", "\n")
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .take(10)
            .toList()

    // ---- daily briefing ---------------------------------------------------

    /** Short "what matters today" briefing from the current task list. */
    fun dailyBriefingPrompt(tasks: List<Task>, today: LocalDate): String = buildString {
        appendLine("You are a personal assistant. Write a very short daily briefing for this todo list.")
        appendLine("Today is $today (${today.dayOfWeek}).")
        val open = tasks.filter { !it.isCompleted }
        taskSection(
            "Overdue",
            open.filter { it.relevantDate?.isBefore(today) == true }
        )
        taskSection("Due today", open.filter { it.relevantDate == today })
        taskSection("Working", open.filter { it.tags.contains("#working") })
        taskSection("Upcoming (7 days)", open.filter { it.relevantDate?.isAfter(today) == true && it.relevantDate!!.isBefore(today.plusDays(8)) })
        appendLine()
        appendLine("Reply with at most 3 short bullets: what to do first, what is at risk, what can wait.")
        appendLine("Start each line with \"- \". No heading, no intro, no closing.")
    }

    fun parseBriefing(answer: String): String =
        stripFences(answer).replace("\r\n", "\n").trim()

    // ---- helpers ----------------------------------------------------------

    private fun StringBuilder.taskSection(heading: String, tasks: List<Task>) {
        appendLine()
        appendLine("$heading (${tasks.size}):")
        if (tasks.isEmpty()) {
            appendLine("- none")
            return
        }
        tasks.take(MAX_LISTED).forEach { task ->
            val date = task.relevantDate?.let { " ($it)" } ?: ""
            appendLine("- ${task.title}$date")
        }
        if (tasks.size > MAX_LISTED) appendLine("- …and ${tasks.size - MAX_LISTED} more")
    }

    private fun stripFences(text: String): String =
        text.lineSequence()
            .filterNot { it.trim().startsWith("```") }
            .joinToString("\n")
}
