package dev.parth.tasks.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class TasksParserTest {

    @Test
    fun `parses plain task`() {
        val task = TasksParser.parseLine("- [ ] Buy milk", 0)!!
        assertEquals(TaskStatus.TODO, task.status)
        assertEquals("Buy milk", task.title)
        assertNull(task.due)
        assertEquals(Priority.NORMAL, task.priority)
    }

    @Test
    fun `parses scheduled date and tag`() {
        val task = TasksParser.parseLine("- [ ] #todo Se NPTEL course report ⏳ 2027-01-01", 3)!!
        assertEquals(LocalDate.of(2027, 1, 1), task.scheduled)
        assertNull(task.due)
        assertEquals(listOf("#todo"), task.tags)
        assertEquals("#todo Se NPTEL course report", task.title)
        assertEquals(3, task.lineIndex)
    }

    @Test
    fun `parses completed task with due and done dates`() {
        val task = TasksParser.parseLine("- [x] #todo aml assignment 📅 2026-11-25 ✅ 2026-11-23", 0)!!
        assertEquals(TaskStatus.DONE, task.status)
        assertEquals(LocalDate.of(2026, 11, 25), task.due)
        assertEquals(LocalDate.of(2026, 11, 23), task.done)
        assertTrue(task.isCompleted)
    }

    @Test
    fun `parses priority and multiple tags`() {
        val task = TasksParser.parseLine("- [ ] Fix fishing zones not found #orca #urgent ⏫", 0)!!
        assertEquals(Priority.HIGH, task.priority)
        assertEquals(listOf("#orca", "#urgent"), task.tags)
    }

    @Test
    fun `parses recurrence`() {
        val task = TasksParser.parseLine("- [ ] Water plants 🔁 every 3 days 📅 2026-12-11", 0)!!
        assertEquals("every 3 days", task.recurrence)
        assertEquals(LocalDate.of(2026, 12, 11), task.due)
    }

    @Test
    fun `parses block id`() {
        val task = TasksParser.parseLine("- [ ] Refactor parser 🆔 abc123", 0)!!
        assertEquals("abc123", task.blockId)
    }

    @Test
    fun `ignores non task lines`() {
        assertNull(TasksParser.parseLine("# Heading", 0))
        assertNull(TasksParser.parseLine("- plain bullet", 1))
        assertNull(TasksParser.parseLine("", 2))
    }

    @Test
    fun `keeps indentation for nested tasks`() {
        val task = TasksParser.parseLine("    - [ ] Nested task", 0)!!
        assertEquals("Nested task", task.title)
        assertEquals(TaskStatus.TODO, task.status)
    }

    @Test
    fun `handles crlf lines`() {
        val task = TasksParser.parseLine("- [ ] Windows task 📅 2026-12-01\r", 0)!!
        assertEquals(LocalDate.of(2026, 12, 1), task.due)
        assertEquals("- [ ] Windows task 📅 2026-12-01\r", task.raw)
    }

    @Test
    fun `parses file and tracks line indexes`() {
        val content = "# Tasks\n\n- [ ] One\nsome text\n- [x] Two ✅ 2026-12-01\n"
        val tasks = TasksParser.parseFile(content)
        assertEquals(2, tasks.size)
        assertEquals(listOf(2, 4), tasks.map { it.lineIndex })
    }
}
