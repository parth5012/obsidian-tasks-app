package dev.parth.tasks

import dev.parth.tasks.data.TasksParser
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class UiStateTest {

    private val today: LocalDate = LocalDate.now()

    private val tasks = TasksParser.parseFile(
        """
        - [ ] #todo Due today 📅 $today
        - [ ] #todo Overdue ⏳ ${today.minusDays(2)}
        - [ ] #todo No date #vela
        - [ ] #todo Future 📅 ${today.plusDays(3)}
        - [x] #todo Done ✅ $today
        """.trimIndent()
    )

    private val state = UiState(tasks = tasks)

    @Test
    fun `all shows open tasks only`() {
        assertEquals(4, state.visibleTasks.size)
        assertEquals(4, state.countFor(TaskFilter.ALL))
    }

    @Test
    fun `inbox shows tasks without any date`() {
        assertEquals(listOf("#todo No date #vela"), state.copy(filter = TaskFilter.INBOX).visibleTasks.map { it.title })
        assertEquals(1, state.countFor(TaskFilter.INBOX))
    }

    @Test
    fun `today shows tasks due or scheduled today`() {
        assertEquals(1, state.copy(filter = TaskFilter.TODAY).visibleTasks.size)
    }

    @Test
    fun `overdue shows past dates`() {
        assertEquals(1, state.copy(filter = TaskFilter.OVERDUE).visibleTasks.size)
    }

    @Test
    fun `upcoming shows future dates`() {
        assertEquals(1, state.copy(filter = TaskFilter.UPCOMING).visibleTasks.size)
    }

    @Test
    fun `done shows completed tasks`() {
        assertEquals(1, state.copy(filter = TaskFilter.DONE).visibleTasks.size)
    }

    @Test
    fun `search narrows tasks`() {
        assertEquals(1, state.copy(search = "vela").visibleTasks.size)
    }

    @Test
    fun `search count respects query`() {
        assertEquals(0, state.copy(search = "vela").countFor(TaskFilter.OVERDUE))
        assertEquals(1, state.copy(search = "vela").countFor(TaskFilter.INBOX))
    }

    @Test
    fun `project tag narrows tasks`() {
        assertEquals(1, state.copy(project = "#vela").visibleTasks.size)
        assertEquals(listOf("#vela"), state.projectTags)
    }
}
