package dev.parth.tasks.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate

class RecurrenceBasesTest {

    private val today = LocalDate.of(2026, 12, 10)

    @Test
    fun `parses every week on monday`() {
        val rule = TasksEditor.parseRecurrence("every week on monday")!!
        assertEquals(DayOfWeek.MONDAY, rule.weekday)
        // 2026-12-11 is a Friday, the next Monday is the 14th.
        assertEquals(LocalDate.of(2026, 12, 14), rule.next(LocalDate.of(2026, 12, 11)))
    }

    @Test
    fun `parses every monday without a unit`() {
        val rule = TasksEditor.parseRecurrence("every monday")!!
        assertEquals(DayOfWeek.MONDAY, rule.weekday)
    }

    @Test
    fun `parsing is case insensitive and tolerates extra spaces`() {
        val rule = TasksEditor.parseRecurrence("  Every   Week   On   Monday  ")!!
        assertEquals(DayOfWeek.MONDAY, rule.weekday)
    }

    @Test
    fun `parses every month on the 1st`() {
        val rule = TasksEditor.parseRecurrence("every month on the 1st")!!
        assertEquals(1, rule.monthDay)
        assertEquals(LocalDate.of(2027, 1, 1), rule.next(today))
    }

    @Test
    fun `parses on the 15th`() {
        val rule = TasksEditor.parseRecurrence("every month on the 15th")!!
        assertEquals(15, rule.monthDay)
        assertEquals(LocalDate.of(2027, 1, 15), rule.next(today))
    }

    @Test
    fun `month day clamps to the length of the month`() {
        val rule = TasksEditor.parseRecurrence("every month on the 31st")!!
        assertEquals(LocalDate.of(2026, 2, 28), rule.next(LocalDate.of(2026, 1, 31)))
    }

    @Test
    fun `when done suffix is parsed`() {
        val rule = TasksEditor.parseRecurrence("every 2 weeks when done")!!
        assertTrue(rule.whenDone)
        assertEquals(2, rule.count)
        assertEquals(RecurrenceRule.Unit.WEEK, rule.unit)
    }

    @Test
    fun `existing forms still parse`() {
        assertEquals(RecurrenceRule.Unit.DAY, TasksEditor.parseRecurrence("every day")!!.unit)
        assertEquals(3, TasksEditor.parseRecurrence("every 3 days")!!.count)
        assertEquals(RecurrenceRule.Unit.WEEKDAY, TasksEditor.parseRecurrence("every weekday")!!.unit)
        assertEquals(RecurrenceRule.Unit.YEAR, TasksEditor.parseRecurrence("every year")!!.unit)
    }

    @Test
    fun `unparseable recurrence returns null`() {
        assertNull(TasksEditor.parseRecurrence("sometimes"))
        assertNull(TasksEditor.parseRecurrence(null))
    }

    @Test
    fun `when done uses the completion date as the base`() {
        val task = TasksParser.parseLine(
            "- [ ] #todo Report 🔁 every week when done 📅 2026-12-04",
            0
        )!!
        val next = TasksEditor.nextOccurrence(task, today)!!
        assertEquals("- [ ] #todo Report 🔁 every week when done 📅 2026-12-17", next)
    }

    @Test
    fun `when done ignores a future task date`() {
        val task = TasksParser.parseLine(
            "- [ ] #todo Report 🔁 every week when done 📅 2027-06-01",
            0
        )!!
        val next = TasksEditor.nextOccurrence(task, today)!!
        assertEquals("- [ ] #todo Report 🔁 every week when done 📅 2026-12-17", next)
    }

    @Test
    fun `on complete defaults to keep`() {
        val task = TasksParser.parseLine("- [ ] Do thing", 0)!!
        assertEquals(OnComplete.KEEP, TasksEditor.onComplete(task))
    }

    @Test
    fun `on complete parses delete and keep`() {
        val delete = TasksParser.parseLine("- [ ] Do thing 🏁 delete", 0)!!
        val keep = TasksParser.parseLine("- [ ] Do thing 🏁 Keep", 0)!!
        assertEquals(OnComplete.DELETE, TasksEditor.onComplete(delete))
        assertEquals(OnComplete.KEEP, TasksEditor.onComplete(keep))
    }

    @Test
    fun `remove on complete marker`() {
        assertEquals(
            "- [ ] Do thing #tag",
            TasksEditor.removeOnCompleteMarker("- [ ] Do thing 🏁 delete #tag")
        )
        assertEquals("- [ ] Do thing\r", TasksEditor.removeOnCompleteMarker("- [ ] Do thing 🏁 keep\r"))
        assertEquals("- [ ] Do thing", TasksEditor.removeOnCompleteMarker("- [ ] Do thing"))
    }
}
