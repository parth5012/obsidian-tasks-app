package dev.parth.tasks.data

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class TasksEditorTest {

    private val today = LocalDate.of(2026, 12, 10)

    @Test
    fun `toggle done adds completion date`() {
        val out = TasksEditor.toggleDone("- [ ] #todo Buy milk 📅 2026-12-11", today)
        assertEquals("- [x] #todo Buy milk 📅 2026-12-11 ✅ 2026-12-10", out)
    }

    @Test
    fun `toggle done back removes completion date`() {
        val out = TasksEditor.toggleDone("- [x] #todo Buy milk ✅ 2026-12-09", today)
        assertEquals("- [ ] #todo Buy milk", out)
    }

    @Test
    fun `toggle replaces existing completion date`() {
        val out = TasksEditor.toggleDone("- [ ] Done-ish ✅ 2026-01-01", today)
        assertEquals("- [x] Done-ish ✅ 2026-12-10", out)
    }

    @Test
    fun `set date replaces only that date`() {
        val line = "- [ ] Task 📅 2026-12-01 ⏳ 2026-12-02"
        val out = TasksEditor.setDate(line, DateKind.DUE, LocalDate.of(2026, 12, 5))
        assertEquals("- [ ] Task ⏳ 2026-12-02 📅 2026-12-05", out)
    }

    @Test
    fun `set date null clears it`() {
        val out = TasksEditor.setDate("- [ ] Task 📅 2026-12-01", DateKind.DUE, null)
        assertEquals("- [ ] Task", out)
    }

    @Test
    fun `set priority replaces existing`() {
        val out = TasksEditor.setPriority("- [ ] Task ⏫", Priority.HIGHEST)
        assertEquals("- [ ] Task 🔺", out)
    }

    @Test
    fun `set normal priority removes emoji`() {
        val out = TasksEditor.setPriority("- [ ] Task 🔽", Priority.NORMAL)
        assertEquals("- [ ] Task", out)
    }

    @Test
    fun `set title keeps metadata tokens`() {
        val line = "- [ ] Old title #vela 📅 2026-12-01 ⏫ 🆔 abc"
        val out = TasksEditor.setTitle(line, "New title")
        assertEquals("- [ ] New title 📅 2026-12-01 ⏫ 🆔 abc", out)
    }

    @Test
    fun `crlf is preserved`() {
        val out = TasksEditor.toggleDone("- [ ] Task\r", today)
        assertEquals("- [x] Task ✅ 2026-12-10\r", out)
    }

    @Test
    fun `non task lines are untouched`() {
        assertEquals("not a task", TasksEditor.toggleDone("not a task", today))
        assertEquals("# Heading", TasksEditor.setPriority("# Heading", Priority.HIGH))
    }

    @Test
    fun `compose new task uses default tag`() {
        assertEquals("- [ ] #todo Buy milk", TasksEditor.composeNewTask("Buy milk", "#todo"))
        assertEquals("- [ ] Buy milk", TasksEditor.composeNewTask("Buy milk", ""))
    }

    @Test
    fun `new task is inserted above the first task line`() {
        val lines = listOf("", "- [ ] old task", "- [x] done task", "trailing note")
        assertEquals(1, TasksEditor.taskInsertIndex(lines))
    }

    @Test
    fun `insertion skips leading blank lines when there are no tasks`() {
        val lines = listOf("", "", "# Heading", "text")
        assertEquals(2, TasksEditor.taskInsertIndex(lines))
    }

    @Test
    fun `insertion appends to an empty file`() {
        assertEquals(1, TasksEditor.taskInsertIndex(listOf("")))
    }
}
