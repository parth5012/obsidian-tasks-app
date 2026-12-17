package dev.parth.tasks

import dev.parth.tasks.data.AiPrompts
import dev.parth.tasks.data.TasksEditor
import dev.parth.tasks.data.TasksParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StartWorkPromptTest {

    private val task = TasksParser.parseLine(
        "- [ ] #task Prepare the demo 📅 2026-12-20 🔺",
        0
    )!!

    @Test
    fun `prompt carries the task, its notes and nearby tasks`() {
        val prompt = AiPrompts.startWorkPrompt(
            task,
            notes = listOf("Check the slides", "Invite the team"),
            nearby = listOf("- [ ] #task Buy milk", "- [ ] #task Call dentist")
        )
        assertTrue(prompt.contains("Prepare the demo"))
        assertTrue(prompt.contains("Check the slides"))
        assertTrue(prompt.contains("Invite the team"))
        assertTrue(prompt.contains("Buy milk"))
        assertTrue(prompt.contains("2026-12-20"))
        // nearby tasks are context only
        assertTrue(prompt.contains("do not work on them", ignoreCase = true))
    }

    @Test
    fun `notes are optional`() {
        val prompt = AiPrompts.startWorkPrompt(task, emptyList(), emptyList())
        assertTrue(prompt.contains("Prepare the demo"))
        assertTrue(!prompt.contains("Notes and subtasks"))
    }

    @Test
    fun `work notes are trimmed and fence-free`() {
        val answer = "```\n- Draft the outline\n\n  - Gather sources  \n- Done\n```"
        assertEquals(
            listOf("- Draft the outline", "- Gather sources", "- Done"),
            AiPrompts.parseWorkNotes(answer)
        )
    }

    @Test
    fun `work notes are capped`() {
        val answer = (1..20).joinToString("\n") { "- line $it" }
        assertEquals(10, AiPrompts.parseWorkNotes(answer).size)
    }

    @Test
    fun `working tag anchor is stable`() {
        // startWork anchors note insertion on the line after tagging it, so the
        // tagged line must equal what setWorkTag produces on the raw line.
        val raw = "- [ ] #task Prepare the demo 📅 2026-12-20 🔺"
        val tagged = TasksEditor.setWorkTag(raw, "#working")
        assertEquals(tagged, TasksEditor.setWorkTag(raw, "#working"))
        assertTrue(tagged.endsWith("#working"))
        assertEquals(tagged, TasksEditor.setWorkTag(tagged, "#working"))
        assertEquals(
            "- [ ] #task Prepare the demo 📅 2026-12-20 🔺 #review",
            TasksEditor.setWorkTag(tagged, "#review")
        )
    }
}
