package dev.parth.tasks

import dev.parth.tasks.ui.InputSuggestions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class InputSuggestionsTest {

    // Monday, so "friday" resolves to the same week: 2026-12-18.
    private val today = LocalDate.of(2026, 12, 14)

    // ---- parse ------------------------------------------------------------

    @Test
    fun `parse resolves a trailing date shortcut`() {
        val parsed = InputSuggestions.parse("buy milk tom", today)

        assertEquals(today.plusDays(1), parsed.due)
        assertNull(parsed.reminder)
        assertEquals("buy milk", parsed.text)
        assertEquals(emptyList<String>(), parsed.tags)
    }

    @Test
    fun `parse combines a weekday with a time`() {
        val parsed = InputSuggestions.parse("call bank friday 5pm", today)

        assertEquals(LocalDate.of(2026, 12, 18), parsed.due)
        assertEquals(LocalTime.of(17, 0), parsed.reminder)
        assertEquals("call bank", parsed.text)
    }

    @Test
    fun `parse reads a leading 24 hour time`() {
        val parsed = InputSuggestions.parse("17:30 standup", today)

        assertEquals(LocalTime.of(17, 30), parsed.reminder)
        assertNull(parsed.due)
        assertEquals("standup", parsed.text)
    }

    @Test
    fun `parse keeps tags in the text`() {
        val parsed = InputSuggestions.parse("write report #task tom 5pm", today)

        assertEquals("write report #task", parsed.text)
        assertEquals(listOf("#task"), parsed.tags)
        assertEquals(today.plusDays(1), parsed.due)
        assertEquals(LocalTime.of(17, 0), parsed.reminder)
    }

    @Test
    fun `parse removes each shortcut only once`() {
        val parsed = InputSuggestions.parse("tom tom 5pm 5pm", today)

        assertEquals("tom 5pm", parsed.text)
        assertEquals(today.plusDays(1), parsed.due)
        assertEquals(LocalTime.of(17, 0), parsed.reminder)
    }

    // ---- time shortcuts ---------------------------------------------------

    @Test
    fun `time shortcuts accept common shapes`() {
        assertEquals(LocalTime.of(17, 0), InputSuggestions.findTimeShortcut("5pm")?.time)
        assertEquals(LocalTime.of(17, 30), InputSuggestions.findTimeShortcut("5:30pm")?.time)
        assertEquals(LocalTime.of(17, 30), InputSuggestions.findTimeShortcut("17:30")?.time)
        assertEquals(LocalTime.of(9, 0), InputSuggestions.findTimeShortcut("9am")?.time)
        assertEquals(LocalTime.of(9, 0), InputSuggestions.findTimeShortcut("at 9")?.time)
        assertEquals(LocalTime.of(21, 0), InputSuggestions.findTimeShortcut("AT 9PM")?.time)
    }

    @Test
    fun `noon and midnight map to 12 and 0`() {
        assertEquals(LocalTime.of(0, 0), InputSuggestions.findTimeShortcut("12am")?.time)
        assertEquals(LocalTime.of(12, 0), InputSuggestions.findTimeShortcut("12pm")?.time)
    }

    @Test
    fun `invalid times are ignored`() {
        assertNull(InputSuggestions.findTimeShortcut("13pm"))
        assertNull(InputSuggestions.findTimeShortcut("25:00"))
        assertNull(InputSuggestions.findTimeShortcut("9")) // a bare hour needs "at"
    }

    @Test
    fun `first valid time wins`() {
        assertEquals(LocalTime.of(9, 0), InputSuggestions.findTimeShortcut("13pm 9am")?.time)
    }

    @Test
    fun `time shortcut strips the at prefix`() {
        val shortcut = InputSuggestions.findTimeShortcut("meeting at 9 tomorrow")!!

        assertEquals(LocalTime.of(9, 0), shortcut.time)
        assertEquals("meeting tomorrow", shortcut.remaining)
    }

    // ---- tags -------------------------------------------------------------

    @Test
    fun `trailing tag is the partial tag at the end`() {
        assertEquals("#ve", InputSuggestions.trailingTag("remember #ve"))
        assertNull(InputSuggestions.trailingTag("remember #ve now"))
    }

    @Test
    fun `tag suggestions filter known tags`() {
        val known = listOf("#task", "#vela", "#work", "plain")

        assertEquals(listOf("#task"), InputSuggestions.matchingTags(known, "#tas"))
        assertEquals(listOf("#vela"), InputSuggestions.matchingTags(known, "#v"))
    }

    @Test
    fun `applyTag replaces the trailing partial tag`() {
        assertEquals("remember #vela ", InputSuggestions.applyTag("remember #ve", "#vela"))
        assertEquals("remember #vela ", InputSuggestions.applyTag("remember #vela", "#vela"))
        assertEquals("no tag here", InputSuggestions.applyTag("no tag here", "#vela"))
    }
}
