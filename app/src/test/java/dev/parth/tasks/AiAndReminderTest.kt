package dev.parth.tasks

import dev.parth.tasks.data.AiPrompts
import dev.parth.tasks.data.Task
import dev.parth.tasks.data.TasksParser
import dev.parth.tasks.reminders.ReminderTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class AiAndReminderTest {

    private val today = LocalDate.of(2026, 12, 12)

    @Test
    fun `brain dump parser keeps only task lines`() {
        val answer = """
            Here you go:
            ```
            - [ ]  #task Buy milk 📅 2026-12-13
            - [ ]  #task Call dentist
            random explanation
            ```
        """.trimIndent()
        assertEquals(
            listOf("- [ ] #task Buy milk 📅 2026-12-13", "- [ ] #task Call dentist"),
            AiPrompts.parseTaskLines(answer)
        )
    }

    @Test
    fun `brain dump parser drops duplicates and empties`() {
        val answer = "- [ ] A\n- [ ] A\n\n- [ ] B"
        assertEquals(listOf("- [ ] A", "- [ ] B"), AiPrompts.parseTaskLines(answer))
    }

    @Test
    fun `step parser strips bullets numbers and fences`() {
        val answer = """
            ```
            1. Draft the outline
            2) Gather sources
            - Write the first section
            * Review with Parth
            ```
        """.trimIndent()
        assertEquals(
            listOf("Draft the outline", "Gather sources", "Write the first section", "Review with Parth"),
            AiPrompts.parseSteps(answer)
        )
    }

    @Test
    fun `brain dump prompt resolves against the given day`() {
        val prompt = AiPrompts.brainDumpPrompt("buy milk tomorrow", today, "#task")
        assertTrue(prompt.contains("2026-12-12"))
        assertTrue(prompt.contains("#task"))
        assertTrue(prompt.contains("buy milk tomorrow"))
    }

    @Test
    fun `weekly review prompt lists overdue and today tasks`() {
        val overdue = TasksParser.parseLine("- [ ] Old thing 📅 2026-12-01", 0)!!
        val todayTask = TasksParser.parseLine("- [ ] Today thing 📅 2026-12-12", 1)!!
        val prompt = AiPrompts.weeklyReviewPrompt(listOf(overdue, todayTask), today)
        assertTrue(prompt.contains("Old thing"))
        assertTrue(prompt.contains("Today thing"))
        assertTrue(prompt.contains("## Now"))
    }

    @Test
    fun `reminder time is parsed and stripped from the title`() {
        val raw = "- [ ] #task Pay rent 📅 2026-12-15 ⏰ 18:30"
        assertEquals(LocalTime.of(18, 30), ReminderTime.parseReminderTime(raw))
        assertEquals("Pay rent", TasksParser.parseLine(raw, 0)!!.title.replace("#task ", "").trim())
    }

    @Test
    fun `reminder time round trips without touching other metadata`() {
        val line = "- [ ] #task Pay rent 📅 2026-12-15 🔺"
        val withTime = ReminderTime.setReminderTime(line, LocalTime.of(9, 5))
        assertEquals("- [ ] #task Pay rent 📅 2026-12-15 🔺 ⏰ 09:05", withTime)
        assertEquals(LocalTime.of(9, 5), ReminderTime.parseReminderTime(withTime))
        assertEquals(line, ReminderTime.setReminderTime(withTime, null))
    }

    @Test
    fun `reminder time rejects invalid values`() {
        assertNull(ReminderTime.parseReminderTime("- [ ] no time here"))
        assertNull(ReminderTime.parseReminderTime("- [ ] bad ⏰ 25:99"))
    }
}
