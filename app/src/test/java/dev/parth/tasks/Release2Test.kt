package dev.parth.tasks

import dev.parth.tasks.data.Dependencies
import dev.parth.tasks.data.OnComplete
import dev.parth.tasks.data.RecurrenceRule
import dev.parth.tasks.data.TasksEditor
import dev.parth.tasks.data.TasksParser
import dev.parth.tasks.ui.toggleSelection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate

class Release2Test {

    private val today = LocalDate.of(2026, 12, 13)

    // ---- dependencies -----------------------------------------------------

    private val parent = TasksParser.parseLine("- [ ] #task Ship release 🆔 ship-1", 0)!!
    private val child = TasksParser.parseLine("- [ ] #task Write notes ⛔ ship-1", 1)!!
    private val orphan = TasksParser.parseLine("- [ ] #task Orphan ⛔ nope-9", 2)!!

    @Test
    fun `dependency metadata is parsed and stripped from the title`() {
        assertEquals(listOf("ship-1"), child.dependsOn)
        assertEquals("Write notes", child.title.replace("#task ", "").trim())
        assertEquals("ship-1", Dependencies.idOf(parent))
    }

    @Test
    fun `open dependency blocks, completed one does not`() {
        assertTrue(Dependencies.isBlocked(child, listOf(parent, child)))
        assertEquals(listOf(parent), Dependencies.blockers(child, listOf(parent, child)))

        val doneParent = TasksParser.parseLine("- [x] #task Ship release 🆔 ship-1 ✅ 2026-12-12", 0)!!
        assertFalse(Dependencies.isBlocked(child, listOf(doneParent, child)))
        assertNull(Dependencies.describe(child, listOf(doneParent, child)))
    }

    @Test
    fun `missing dependency is reported`() {
        assertEquals(listOf("nope-9"), Dependencies.missing(orphan, listOf(orphan)))
        assertTrue(Dependencies.describe(orphan, listOf(orphan))!!.contains("nope-9"))
    }

    // ---- recurrence bases -------------------------------------------------

    @Test
    fun `weekday base is parsed`() {
        val rule = TasksEditor.parseRecurrence("every week on monday")!!
        assertEquals(DayOfWeek.MONDAY, rule.weekday)
        assertEquals(RecurrenceRule.Unit.WEEK, rule.unit)
    }

    @Test
    fun `bare weekday is accepted`() {
        val rule = TasksEditor.parseRecurrence("every friday")!!
        assertEquals(DayOfWeek.FRIDAY, rule.weekday)
    }

    @Test
    fun `month day base is parsed`() {
        val rule = TasksEditor.parseRecurrence("every month on the 15th")!!
        assertEquals(15, rule.monthDay)
    }

    @Test
    fun `when done is parsed`() {
        val rule = TasksEditor.parseRecurrence("every 2 weeks when done")!!
        assertTrue(rule.whenDone)
        assertEquals(2, rule.count)
    }

    @Test
    fun `when done bases the next date on completion`() {
        val task = TasksParser.parseLine("- [ ] #task Report 🔁 every week when done 📅 2026-12-01", 0)!!
        val next = TasksEditor.nextOccurrence(task, today)!!
        assertTrue(next.contains("📅 2026-12-20"))
    }

    // ---- on completion ----------------------------------------------------

    @Test
    fun `on complete marker is parsed and removable`() {
        val delete = TasksParser.parseLine("- [ ] #task Clean up 🔁 every week 🏁 delete", 0)!!
        val keep = TasksParser.parseLine("- [ ] #task Keep me 🔁 every week", 0)!!
        assertEquals(OnComplete.DELETE, TasksEditor.onComplete(delete))
        assertEquals(OnComplete.KEEP, TasksEditor.onComplete(keep))
        assertFalse(TasksEditor.removeOnCompleteMarker(delete.raw).contains("🏁"))
    }

    // ---- selection --------------------------------------------------------

    @Test
    fun `selection toggles on and off`() {
        var selected = emptySet<Int>()
        selected = toggleSelection(selected, 3)
        selected = toggleSelection(selected, 5)
        assertEquals(setOf(3, 5), selected)
        selected = toggleSelection(selected, 3)
        assertEquals(setOf(5), selected)
    }
}
