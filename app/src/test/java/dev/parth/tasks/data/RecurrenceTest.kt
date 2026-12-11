package dev.parth.tasks.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class RecurrenceTest {

    private val today = LocalDate.of(2026, 12, 10)

    @Test
    fun `parses every week`() {
        val rule = TasksEditor.parseRecurrence("every week")!!
        assertEquals(1, rule.count)
        assertEquals(RecurrenceRule.Unit.WEEK, rule.unit)
    }

    @Test
    fun `parses every 3 days`() {
        val rule = TasksEditor.parseRecurrence("every 3 days")!!
        assertEquals(3, rule.count)
        assertEquals(RecurrenceRule.Unit.DAY, rule.unit)
    }

    @Test
    fun `weekday skips the weekend`() {
        val rule = TasksEditor.parseRecurrence("every weekday")!!
        assertEquals(RecurrenceRule.Unit.WEEKDAY, rule.unit)
        // 2026-12-11 is a Friday, the next weekday is Monday the 14th.
        assertEquals(LocalDate.of(2026, 12, 14), rule.next(LocalDate.of(2026, 12, 11)))
    }

    @Test
    fun `unparseable recurrence returns null`() {
        assertNull(TasksEditor.parseRecurrence("sometimes"))
        assertNull(TasksEditor.parseRecurrence(null))
    }

    @Test
    fun `next occurrence reopens task and shifts its date`() {
        val task = TasksParser.parseLine("- [ ] #todo Report 🔁 every week 📅 2026-12-04", 0)!!
        val next = TasksEditor.nextOccurrence(task, today)!!
        assertEquals("- [ ] #todo Report 🔁 every week 📅 2026-12-11", next)
    }

    @Test
    fun `next occurrence advances a future due date by one interval`() {
        val task = TasksParser.parseLine("- [ ] Pay rent #task 📅 2026-12-15 🔁 every month", 0)!!
        val next = TasksEditor.nextOccurrence(task, today)!!
        assertEquals("- [ ] Pay rent #task 🔁 every month 📅 2027-01-15", next)
    }

    @Test
    fun `next occurrence shifts every date field`() {
        val task = TasksParser.parseLine("- [ ] Pay rent 🔁 every month ⏳ 2026-12-01 📅 2026-12-05", 0)!!
        val next = TasksParser.parseLine(TasksEditor.nextOccurrence(task, today)!!, 0)!!
        assertEquals(TaskStatus.TODO, next.status)
        assertEquals(LocalDate.of(2027, 1, 1), next.scheduled)
        assertEquals(LocalDate.of(2027, 1, 5), next.due)
        assertEquals("every month", next.recurrence)
    }
}
