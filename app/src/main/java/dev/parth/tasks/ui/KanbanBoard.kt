package dev.parth.tasks.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.parth.tasks.UiState
import dev.parth.tasks.data.Task
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val BOARD_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d")
private val DONE_GREEN = Color(0xFF4CAF50)
private val COLUMN_WIDTH = 280.dp

/**
 * Kanban view of the task file.
 *
 * Columns are computed from the raw task list, not from [UiState.visibleTasks],
 * so every lane stays populated no matter which filter chip is selected. The
 * search text and project tag are still applied, since they narrow the whole
 * board rather than one lane.
 *
 * A task belongs to exactly one lane: Review, then Working, then Overdue,
 * Today and finally Inbox. A #working task dated today shows only in Working,
 * so the same task never appears twice on the board.
 */
@Composable
fun KanbanBoard(
    state: UiState,
    onToggle: (Task) -> Unit,
    onOpenTask: (Task) -> Unit,
    onWorkTag: (Task, String?) -> Unit
) {
    val today = LocalDate.now()
    val tasks = state.boardTasks()
    val openTasks = tasks.filter { !it.isCompleted }
    fun laneOf(task: Task): String = when {
        task.tags.contains("#review") -> "Review"
        task.tags.contains("#working") -> "Working"
        task.relevantDate?.isBefore(today) == true -> "Overdue"
        task.relevantDate == today -> "Today"
        task.relevantDate == null -> "Inbox"
        else -> "Upcoming"
    }
    fun inLane(label: String) = openTasks.filter { laneOf(it) == label }.sortedForBoard()
    val columns = listOf(
        KanbanColumn(label = "Overdue", color = MaterialTheme.colorScheme.error, tasks = inLane("Overdue")),
        KanbanColumn(label = "Today", color = MaterialTheme.colorScheme.primary, tasks = inLane("Today")),
        KanbanColumn(label = "Inbox", color = MaterialTheme.colorScheme.outline, tasks = inLane("Inbox")),
        KanbanColumn(label = "Working", color = MaterialTheme.colorScheme.tertiary, tasks = inLane("Working")),
        KanbanColumn(label = "Review", color = MaterialTheme.colorScheme.secondary, tasks = inLane("Review")),
        KanbanColumn(label = "Upcoming", color = MaterialTheme.colorScheme.tertiary, tasks = inLane("Upcoming")),
        KanbanColumn(
            label = "Done",
            color = DONE_GREEN,
            tasks = tasks.filter { it.isCompleted }.sortedByDescending { it.lineIndex }.take(30)
        )
    )

    Row(
        modifier = Modifier
            .fillMaxSize()
            .horizontalScroll(rememberScrollState())
            .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        columns.forEach { column ->
            KanbanColumnCard(
                column = column,
                onToggle = onToggle,
                onOpenTask = onOpenTask,
                onWorkTag = onWorkTag
            )
        }
    }
}

/** Same search/project narrowing as [UiState.visibleTasks], without the filter chip. */
private fun UiState.boardTasks(): List<Task> {
    val query = search.trim()
    val projectTag = project
    return tasks.filter { task ->
        (projectTag == null || task.tags.contains(projectTag)) &&
            (query.isEmpty() ||
                task.title.contains(query, ignoreCase = true) ||
                task.tags.any { it.contains(query, ignoreCase = true) })
    }
}

/** Date first, then priority, then file order, matching the list view. */
private fun List<Task>.sortedForBoard(): List<Task> =
    sortedWith(
        compareBy<Task>(
            { it.relevantDate ?: LocalDate.MAX },
            { it.priority.sortOrder },
            { it.lineIndex }
        )
    )

/** The one date a card shows, with the emoji of the field it came from. */
private fun dateChip(task: Task): Pair<String, LocalDate>? {
    val date = task.relevantDate ?: return null
    val emoji = when {
        task.due == date -> "📅"
        task.scheduled == date -> "⏳"
        else -> "🛫"
    }
    return emoji to date
}

private data class KanbanColumn(
    val label: String,
    val color: Color,
    val tasks: List<Task>
)

@Composable
private fun KanbanColumnCard(
    column: KanbanColumn,
    onToggle: (Task) -> Unit,
    onOpenTask: (Task) -> Unit,
    onWorkTag: (Task, String?) -> Unit
) {
    Surface(
        modifier = Modifier
            .width(COLUMN_WIDTH)
            .fillMaxHeight(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(column.color)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = column.label,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = column.tasks.size.toString(),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (column.tasks.isEmpty()) {
                Text(
                    text = "Nothing here",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                )
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 2.dp, bottom = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(column.tasks, key = { it.lineIndex }) { task ->
                        KanbanCard(
                            task = task,
                            onToggle = { onToggle(task) },
                            onClick = { onOpenTask(task) },
                            onWorkTag = { tag -> onWorkTag(task, tag) }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun KanbanCard(
    task: Task,
    onToggle: () -> Unit,
    onClick: () -> Unit,
    onWorkTag: (String?) -> Unit
) {
    val today = LocalDate.now()
    var menu by remember { mutableStateOf(false) }
    Box {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(onClick = onClick, onLongClick = { menu = true }),
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp
        ) {
            Row(
                modifier = Modifier.padding(start = 4.dp, end = 10.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(checked = task.isCompleted, onCheckedChange = { onToggle() })
                Column(Modifier.weight(1f)) {
                    Text(
                        text = task.title,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        textDecoration = if (task.isCompleted) TextDecoration.LineThrough else null,
                        color = if (task.isCompleted) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        }
                    )
                    if (task.relevantDate != null || task.priority.emoji != null || task.tags.isNotEmpty()) {
                        Spacer(Modifier.height(4.dp))
                        KanbanChips(task = task, today = today)
                    }
                }
            }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(text = { Text("Start work") }, onClick = { menu = false; onWorkTag("#working") })
            DropdownMenuItem(text = { Text("Needs review") }, onClick = { menu = false; onWorkTag("#review") })
            DropdownMenuItem(text = { Text("Clear work tag") }, onClick = { menu = false; onWorkTag(null) })
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KanbanChips(task: Task, today: LocalDate) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        dateChip(task)?.let { (emoji, date) ->
            KanbanChip(
                label = "$emoji ${date.format(BOARD_DATE)}",
                color = if (!task.isCompleted && date.isBefore(today)) {
                    MaterialTheme.colorScheme.errorContainer
                } else {
                    null
                }
            )
        }
        task.priority.emoji?.let { KanbanChip(it) }
        task.tags.take(3).forEach { KanbanChip(it, color = MaterialTheme.colorScheme.secondaryContainer) }
    }
}

@Composable
private fun KanbanChip(label: String, color: Color? = null) {
    Surface(
        shape = RoundedCornerShape(50),
        color = color ?: MaterialTheme.colorScheme.surfaceVariant
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}
