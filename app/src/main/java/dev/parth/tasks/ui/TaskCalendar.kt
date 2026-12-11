package dev.parth.tasks.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import dev.parth.tasks.UiState
import dev.parth.tasks.data.Task
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

private val MONTH_TITLE: DateTimeFormatter = DateTimeFormatter.ofPattern("MMMM yyyy")
private val DAY_TITLE: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE, MMM d")
private val SHORT_DAY: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d")

/**
 * Month calendar with drag-and-drop rescheduling.
 *
 * Long-press a task in the selected day's list, drag it over the grid, and drop
 * it on a day to reschedule it (the parent decides which date field moves).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaskCalendar(
    state: UiState,
    onToggle: (Task) -> Unit,
    onOpenTask: (Task) -> Unit,
    onReschedule: (Task, LocalDate) -> Unit
) {
    var monthText by rememberSaveable { mutableStateOf(YearMonth.now().toString()) }
    var selectedDayText by rememberSaveable { mutableStateOf<String?>(null) }
    var moveTask by remember { mutableStateOf<Task?>(null) }

    val month = YearMonth.parse(monthText)
    val selectedDay = selectedDayText?.let(LocalDate::parse)
    val today = LocalDate.now()

    // Window-space bounds of every visible day cell, rebuilt when the month changes.
    val dayBounds = remember(monthText) { mutableMapOf<LocalDate, Rect>() }
    var calendarOrigin by remember { mutableStateOf(Offset.Zero) }
    var draggingTask by remember { mutableStateOf<Task?>(null) }
    var dragPosition by remember { mutableStateOf(Offset.Zero) }
    var hoveredDay by remember { mutableStateOf<LocalDate?>(null) }
    val currentReschedule by rememberUpdatedState(onReschedule)

    fun dayUnder(position: Offset): LocalDate? =
        dayBounds.entries.firstOrNull { it.value.contains(position) }?.key

    fun startDrag(task: Task, position: Offset) {
        draggingTask = task
        dragPosition = position
        hoveredDay = dayUnder(position)
    }

    fun moveDrag(position: Offset) {
        dragPosition = position
        hoveredDay = dayUnder(position)
    }

    fun endDrag() {
        val task = draggingTask
        val day = hoveredDay
        draggingTask = null
        hoveredDay = null
        if (task != null && day != null) {
            selectedDayText = day.toString()
            currentReschedule(task, day)
        }
    }

    fun cancelDrag() {
        draggingTask = null
        hoveredDay = null
    }

    Box(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned { calendarOrigin = it.boundsInWindow().topLeft }
    ) {
        Column(Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { monthText = month.minusMonths(1).toString() }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous month")
                }
                Text(
                    month.format(MONTH_TITLE),
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { monthText = month.plusMonths(1).toString() }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next month")
                }
            }

            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                listOf("M", "T", "W", "T", "F", "S", "S").forEach { label ->
                    Text(
                        label,
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            val firstDay = month.atDay(1)
            val offset = firstDay.dayOfWeek.value - 1
            val daysInMonth = month.lengthOfMonth()
            val weeks = (offset + daysInMonth + 6) / 7
            Column(Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
                repeat(weeks) { week ->
                    Row(Modifier.fillMaxWidth()) {
                        repeat(7) { column ->
                            val day = week * 7 + column - offset + 1
                            if (day in 1..daysInMonth) {
                                val date = month.atDay(day)
                                DayCell(
                                    date = date,
                                    isToday = date == today,
                                    isSelected = date == selectedDay,
                                    isDropTarget = date == hoveredDay,
                                    taskCount = state.tasksOn(date).size,
                                    modifier = Modifier.weight(1f),
                                    onBounds = { dayBounds[date] = it },
                                    onClick = {
                                        selectedDayText = if (selectedDay == date) null else date.toString()
                                    }
                                )
                            } else {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }

            HorizontalDivider()

            val day = selectedDay
            if (day == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        "Tap a day to see its tasks",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                Text(
                    day.format(DAY_TITLE),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
                val dayTasks = state.tasksOn(day)
                if (dayTasks.isEmpty()) {
                    Text(
                        "Nothing planned.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                } else {
                    Text(
                        "Long-press a task and drag it to another day",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)
                    )
                    LazyColumn(contentPadding = PaddingValues(bottom = 8.dp)) {
                        items(dayTasks, key = { it.lineIndex }) { task ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.weight(1f)) {
                                    DraggableTaskRow(
                                        task = task,
                                        isDragging = draggingTask?.lineIndex == task.lineIndex,
                                        onToggle = { onToggle(task) },
                                        onClick = { onOpenTask(task) },
                                        onDragStart = { startDrag(task, it) },
                                        onDrag = { moveDrag(it) },
                                        onDragEnd = { endDrag() },
                                        onDragCancel = { cancelDrag() }
                                    )
                                }
                                IconButton(onClick = { moveTask = task }) {
                                    Icon(Icons.Default.DateRange, contentDescription = "Move to another day")
                                }
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        }
                    }
                }
            }
        }

        val dragging = draggingTask
        if (dragging != null) {
            DragIndicator(
                task = dragging,
                position = dragPosition,
                origin = calendarOrigin,
                target = hoveredDay
            )
        }
    }

    val toMove = moveTask
    if (toMove != null) {
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = (toMove.relevantDate ?: LocalDate.now())
                .atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        )
        DatePickerDialog(
            onDismissRequest = { moveTask = null },
            confirmButton = {
                TextButton(
                    onClick = {
                        pickerState.selectedDateMillis?.let { millis ->
                            val date = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                            onReschedule(toMove, date)
                            selectedDayText = date.toString()
                        }
                        moveTask = null
                    }
                ) { Text("Move") }
            },
            dismissButton = {
                TextButton(onClick = { moveTask = null }) { Text("Cancel") }
            }
        ) {
            DatePicker(state = pickerState)
        }
    }
}

/**
 * Existing task row plus a long-press drag source. Pointer positions are mapped
 * into window space so they can be matched against [DayCell] bounds.
 */
@Composable
private fun DraggableTaskRow(
    task: Task,
    isDragging: Boolean,
    onToggle: () -> Unit,
    onClick: () -> Unit,
    onDragStart: (Offset) -> Unit,
    onDrag: (Offset) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit
) {
    var originInWindow by remember { mutableStateOf(Offset.Zero) }
    // A long press starts the drag; the row's own tap handlers run before the
    // drag ends, so they check this flag to avoid firing on release.
    var longPressed by remember { mutableStateOf(false) }
    val currentOnDragStart by rememberUpdatedState(onDragStart)
    val currentOnDrag by rememberUpdatedState(onDrag)
    val currentOnDragEnd by rememberUpdatedState(onDragEnd)
    val currentOnDragCancel by rememberUpdatedState(onDragCancel)

    Box(
        Modifier
            .fillMaxWidth()
            .zIndex(if (isDragging) 1f else 0f)
            .graphicsLayer { alpha = if (isDragging) 0.45f else 1f }
            .onGloballyPositioned { originInWindow = it.boundsInWindow().topLeft }
            .pointerInput(task.lineIndex) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { position ->
                        longPressed = true
                        currentOnDragStart(originInWindow + position)
                    },
                    onDragEnd = {
                        longPressed = false
                        currentOnDragEnd()
                    },
                    onDragCancel = {
                        longPressed = false
                        currentOnDragCancel()
                    },
                    onDrag = { change, _ -> currentOnDrag(originInWindow + change.position) }
                )
            }
    ) {
        TaskRow(
            task = task,
            onToggle = { if (!longPressed) onToggle() },
            onClick = { if (!longPressed) onClick() }
        )
    }
}

/** Small label that follows the finger while a task is being dragged. */
@Composable
private fun DragIndicator(
    task: Task,
    position: Offset,
    origin: Offset,
    target: LocalDate?
) {
    val relative = position - origin
    Surface(
        modifier = Modifier
            .offset { IntOffset(relative.x.roundToInt(), relative.y.roundToInt()) }
            .offset(x = 12.dp, y = (-52).dp)
            .widthIn(max = 260.dp)
            .zIndex(2f),
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        shadowElevation = 6.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                task.title,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 160.dp)
            )
            if (target != null) {
                Text("→ ${target.format(SHORT_DAY)}", style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun DayCell(
    date: LocalDate,
    isToday: Boolean,
    isSelected: Boolean,
    isDropTarget: Boolean,
    taskCount: Int,
    modifier: Modifier = Modifier,
    onBounds: (Rect) -> Unit,
    onClick: () -> Unit
) {
    val background = when {
        isDropTarget -> MaterialTheme.colorScheme.tertiaryContainer
        isSelected -> MaterialTheme.colorScheme.primary
        isToday -> MaterialTheme.colorScheme.primaryContainer
        else -> Color.Transparent
    }
    val foreground = when {
        isDropTarget -> MaterialTheme.colorScheme.onTertiaryContainer
        isSelected -> MaterialTheme.colorScheme.onPrimary
        isToday -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onSurface
    }
    val countBackground = when {
        taskCount == 0 -> Color.Transparent
        taskCount > 3 -> MaterialTheme.colorScheme.error
        isDropTarget || isSelected -> foreground
        else -> MaterialTheme.colorScheme.primary
    }
    val countForeground = when {
        taskCount > 3 -> MaterialTheme.colorScheme.onError
        isDropTarget || isSelected -> background
        else -> MaterialTheme.colorScheme.onPrimary
    }

    Column(
        modifier = modifier
            .onGloballyPositioned { onBounds(it.boundsInWindow()) }
            .padding(2.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(background)
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(date.dayOfMonth.toString(), style = MaterialTheme.typography.bodyMedium, color = foreground)
        Box(
            Modifier
                .height(16.dp)
                .widthIn(min = 16.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(countBackground)
                .padding(horizontal = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            if (taskCount > 0) {
                Text(
                    text = if (taskCount > 9) "9+" else taskCount.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = countForeground
                )
            }
        }
    }
}
