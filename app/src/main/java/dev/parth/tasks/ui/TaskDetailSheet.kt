package dev.parth.tasks.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import dev.parth.tasks.AiAction
import dev.parth.tasks.data.Priority
import dev.parth.tasks.reminders.ReminderTime
import dev.parth.tasks.data.Task
import dev.parth.tasks.data.TaskStatus
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay

private val DETAIL_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d, yyyy")

private enum class DateField(val label: String) {
    DUE("Due"),
    SCHEDULED("Scheduled"),
    START("Start")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaskDetailSheet(
    task: Task,
    onDismiss: () -> Unit,
    onSave: (title: String, due: LocalDate?, scheduled: LocalDate?, start: LocalDate?, priority: Priority, reminder: java.time.LocalTime?) -> Unit,
    onDelete: () -> Unit,
    aiBusy: Boolean = false,
    aiResult: String? = null,
    aiStatus: String? = null,
    aiSteps: List<String>? = null,
    onAiAction: (AiAction) -> Unit = {},
    onApplyAi: () -> Unit = {},
    onDiscardAi: () -> Unit = {},
    onBreakIntoSubtasks: () -> Unit = {},
    onAddSubtask: (String) -> Unit = {},
    onAddAllSubtasks: () -> Unit = {},
    onDiscardSteps: () -> Unit = {},
    dependencyText: String? = null
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val context = LocalContext.current
    var title by remember { mutableStateOf(task.title) }
    var due by remember { mutableStateOf(task.due) }
    var scheduled by remember { mutableStateOf(task.scheduled) }
    var start by remember { mutableStateOf(task.start) }
    var priority by remember { mutableStateOf(task.priority) }
    var dateField by remember { mutableStateOf<DateField?>(null) }
    var reminderTime by remember { mutableStateOf(ReminderTime.parseReminderTime(task.raw)) }
    var timePicker by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var detailsExpanded by remember { mutableStateOf(false) }
    var rawExpanded by remember { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1500)
            copied = false
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Edit task", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                IconButton(onClick = { shareTask(context, task) }) {
                    Icon(Icons.Default.Share, contentDescription = "Share task")
                }
            }
            StatusChip(task)

            val titlePreview: (@Composable () -> Unit)? = if (hasInlineMarkdown(title)) {
                {
                    MarkdownText(
                        text = title,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                null
            }
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("Title") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                supportingText = titlePreview,
                modifier = Modifier.fillMaxWidth()
            )
            DateRow(DateField.DUE, due, onPick = { dateField = DateField.DUE }, onClear = { due = null })
            DateRow(DateField.SCHEDULED, scheduled, onPick = { dateField = DateField.SCHEDULED }, onClear = { scheduled = null })
            DateRow(DateField.START, start, onPick = { dateField = DateField.START }, onClear = { start = null })

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { timePicker = true }
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Reminder", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Text(
                    reminderTime?.toString() ?: "9:00 (default)",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium
                )
                if (reminderTime != null) {
                    IconButton(onClick = { reminderTime = null }) {
                        Icon(Icons.Default.Close, contentDescription = "Clear reminder")
                    }
                }
            }

            Text("Priority", style = MaterialTheme.typography.labelMedium)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Priority.entries.forEach { p ->
                    FilterChip(
                        selected = p == priority,
                        onClick = { priority = p },
                        label = { Text(p.emoji ?: "None") }
                    )
                }
            }

            Text("AI", style = MaterialTheme.typography.labelMedium)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AiAction.entries.forEach { action ->
                    FilterChip(
                        selected = false,
                        onClick = { onAiAction(action) },
                        enabled = !aiBusy,
                        label = { Text(action.label) }
                    )
                }
                FilterChip(
                    selected = false,
                    onClick = onBreakIntoSubtasks,
                    enabled = !aiBusy,
                    label = { Text("Subtasks") }
                )
            }
            if (aiBusy) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            aiStatus?.let { status ->
                Text(
                    status,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            aiResult?.let { result ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text("AI suggestion", style = MaterialTheme.typography.labelMedium)
                        Text(result, style = MaterialTheme.typography.bodyMedium)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = onDiscardAi) { Text("Discard") }
                            Spacer(Modifier.weight(1f))
                            Button(onClick = onApplyAi) { Text("Apply") }
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

            aiSteps?.let { steps ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text("Suggested subtasks", style = MaterialTheme.typography.labelMedium)
                        steps.forEach { step ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(step, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                TextButton(onClick = { onAddSubtask(step) }) { Text("Add") }
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = onDiscardSteps) { Text("Discard") }
                            Spacer(Modifier.weight(1f))
                            Button(onClick = onAddAllSubtasks, enabled = steps.isNotEmpty()) { Text("Add all") }
                        }
                    }
                }
            }

            AccordionSection(
                title = "Details",
                expanded = detailsExpanded,
                onToggle = { detailsExpanded = !detailsExpanded }
            ) {
                DetailRow("Tags", if (task.tags.isEmpty()) "None" else task.tags.joinToString(" "))
                DetailRow("Repeats", task.recurrence ?: "None")
                DetailRow("Priority", priorityLabel(task.priority))
                DetailRow("Status", "'${task.statusChar}'")
                DetailRow("Line", "${task.lineIndex + 1}")
                DetailRow("Indent", task.indent.toString())
                DetailRow("Block ID", task.blockId ?: "None")
                DetailRow("Depends on", dependencyText ?: if (task.dependsOn.isEmpty()) "None" else task.dependsOn.joinToString(", "))
                task.created?.let { DetailRow("Created", it.format(DETAIL_DATE)) }
                task.done?.let { DetailRow("Done", it.format(DETAIL_DATE)) }
                task.cancelled?.let { DetailRow("Cancelled", it.format(DETAIL_DATE)) }
            }

            AccordionSection(
                title = "Raw markdown",
                expanded = rawExpanded,
                onToggle = { rawExpanded = !rawExpanded }
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(start = 12.dp, top = 12.dp, end = 12.dp, bottom = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = task.raw.trimEnd(),
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Spacer(Modifier.weight(1f))
                            TextButton(
                                onClick = {
                                    copyToClipboard(context, task.raw)
                                    copied = true
                                }
                            ) { Text(if (copied) "Copied" else "Copy") }
                        }
                    }
                }
                Text(
                    "Rendered",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                MarkdownText(text = task.title, style = MaterialTheme.typography.bodyMedium)
            }

            Spacer(Modifier.padding(top = 4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = { confirmDelete = true }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text("Cancel") }
                Button(onClick = { onSave(title, due, scheduled, start, priority, reminderTime) }) { Text("Save") }
            }
        }
    }

    val field = dateField
    if (field != null) {
        key(field) {
            val initial = when (field) {
                DateField.DUE -> due
                DateField.SCHEDULED -> scheduled
                DateField.START -> start
            }
            val pickerState = rememberDatePickerState(
                initialSelectedDateMillis = initial
                    ?.atStartOfDay(ZoneOffset.UTC)
                    ?.toInstant()
                    ?.toEpochMilli()
            )
            DatePickerDialog(
                onDismissRequest = { dateField = null },
                confirmButton = {
                    TextButton(
                        onClick = {
                            pickerState.selectedDateMillis?.let { millis ->
                                val date = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                                when (field) {
                                    DateField.DUE -> due = date
                                    DateField.SCHEDULED -> scheduled = date
                                    DateField.START -> start = date
                                }
                            }
                            dateField = null
                        }
                    ) { Text("OK") }
                },
                dismissButton = {
                    TextButton(onClick = { dateField = null }) { Text("Cancel") }
                }
            ) {
                DatePicker(state = pickerState)
            }
        }
    }

    if (timePicker) {
        val pickerState = rememberTimePickerState(
            initialHour = reminderTime?.hour ?: 9,
            initialMinute = reminderTime?.minute ?: 0,
            is24Hour = true
        )
        AlertDialog(
            onDismissRequest = { timePicker = false },
            title = { Text("Reminder time") },
            text = { TimePicker(state = pickerState) },
            confirmButton = {
                TextButton(
                    onClick = {
                        val time = java.time.LocalTime.of(pickerState.hour, pickerState.minute)
                        reminderTime = time
                        timePicker = false
                    }
                ) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = { timePicker = false }) { Text("Cancel") }
            }
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete task?") },
            text = { Text("This removes the line from your task file. A backup is kept in the app.") },
            confirmButton = {
                TextButton(onClick = onDelete) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun StatusChip(task: Task) {
    val (label, container, content) = when (task.status) {
        TaskStatus.TODO -> Triple(
            "Open",
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer
        )
        TaskStatus.DONE -> Triple(
            "Done",
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer
        )
        TaskStatus.CANCELLED -> Triple(
            "Cancelled",
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer
        )
        TaskStatus.OTHER -> Triple(
            "Status '${task.statusChar}'",
            MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    val date = when (task.status) {
        TaskStatus.DONE -> task.done
        TaskStatus.CANCELLED -> task.cancelled
        else -> null
    }
    Surface(shape = RoundedCornerShape(50), color = container) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = content)
            date?.let {
                Text(
                    "· ${it.format(DETAIL_DATE)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = content.copy(alpha = 0.8f)
                )
            }
        }
    }
}

@Composable
private fun AccordionSection(
    title: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClick = onToggle)
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(title, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
            Icon(
                imageVector = if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                contentDescription = if (expanded) "Collapse $title" else "Expand $title",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        AnimatedVisibility(visible = expanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 4.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                content = content
            )
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(96.dp)
        )
        Text(value, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun DateRow(field: DateField, date: LocalDate?, onPick: () -> Unit, onClear: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onPick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(field.label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Text(
            date?.toString() ?: "None",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium
        )
        if (date != null) {
            IconButton(onClick = onClear) {
                Icon(Icons.Default.Close, contentDescription = "Clear ${field.label}")
            }
        }
    }
}

private fun priorityLabel(priority: Priority): String {
    val name = priority.name.lowercase().replaceFirstChar { it.titlecase() }
    return priority.emoji?.let { "$it $name" } ?: name
}

private fun copyToClipboard(context: Context, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText("Task", text))
}

private fun shareTask(context: Context, task: Task) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, task.raw.trim())
    }
    context.startActivity(Intent.createChooser(intent, "Share task"))
}
