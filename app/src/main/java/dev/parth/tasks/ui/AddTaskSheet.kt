package dev.parth.tasks.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import dev.parth.tasks.data.Priority
import dev.parth.tasks.data.TasksEditor
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** What the add-task sheet collects before the line is composed. */
data class NewTaskInput(
    val title: String,
    val due: LocalDate?,
    val scheduled: LocalDate?,
    val start: LocalDate?,
    val priority: Priority,
    val recurrence: String?,
    val startWork: Boolean
)

private enum class AddDateField(val label: String) {
    DUE("Due"),
    SCHEDULED("Scheduled"),
    START("Start")
}

private val RECURRENCE_OPTIONS: List<Pair<String?, String>> = listOf(
    null to "None",
    "every day" to "Daily",
    "every week" to "Weekly",
    "every month" to "Monthly",
    "every year" to "Yearly"
)

/**
 * Full task-creation sheet, modelled on the Obsidian Tasks "Create task"
 * modal: title, dates, priority, recurrence and a start-work toggle, with a
 * live preview of the exact markdown line that will be written.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddTaskSheet(
    initialTitle: String,
    defaultTag: String,
    knownTags: List<String> = emptyList(),
    defaultScheduled: LocalDate? = null,
    onDismiss: () -> Unit,
    onAdd: (NewTaskInput) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var title by remember { mutableStateOf(initialTitle) }
    var due by remember { mutableStateOf<LocalDate?>(null) }
    var scheduled by remember { mutableStateOf(defaultScheduled) }
    var start by remember { mutableStateOf<LocalDate?>(null) }
    var priority by remember { mutableStateOf(Priority.NORMAL) }
    var recurrence by remember { mutableStateOf<String?>(null) }
    var startWork by remember { mutableStateOf(false) }
    var dateField by remember { mutableStateOf<AddDateField?>(null) }

    val preview = TasksEditor.composeTask(
        title = title.ifBlank { "Task title" },
        defaultTag = defaultTag,
        due = due,
        scheduled = scheduled,
        start = start,
        priority = priority,
        recurrence = recurrence,
        startWork = startWork
    )

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("New task", style = MaterialTheme.typography.titleLarge)

            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("Title") },
                placeholder = { Text("What needs doing?") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            val tagQuery = InputSuggestions.trailingTag(title)
            if (tagQuery != null) {
                val matches = InputSuggestions.matchingTags(knownTags, tagQuery)
                if (matches.isNotEmpty()) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        matches.forEach { tag ->
                            SuggestionChip(
                                onClick = { title = InputSuggestions.applyTag(title, tag) },
                                label = { Text(tag) }
                            )
                        }
                    }
                }
            }
            val shortcut = InputSuggestions.findDateShortcut(title)
            if (shortcut != null) {
                SuggestionChip(
                    onClick = {
                        title = shortcut.remaining
                        due = shortcut.date
                    },
                    label = {
                        Text("${shortcut.token} → ${InputSuggestions.formatDate(shortcut.date)} · set due")
                    }
                )
            }

            DateRow(AddDateField.DUE, due, onPick = { dateField = AddDateField.DUE }, onClear = { due = null })
            DateRow(AddDateField.SCHEDULED, scheduled, onPick = { dateField = AddDateField.SCHEDULED }, onClear = { scheduled = null })
            DateRow(AddDateField.START, start, onPick = { dateField = AddDateField.START }, onClear = { start = null })

            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val tomorrow = LocalDate.now().plusDays(1)
                FilterChip(
                    selected = scheduled == tomorrow,
                    onClick = { scheduled = if (scheduled == tomorrow) null else tomorrow },
                    label = { Text("⏳ Tomorrow") }
                )
                FilterChip(
                    selected = due == tomorrow,
                    onClick = { due = if (due == tomorrow) null else tomorrow },
                    label = { Text("📅 Tomorrow") }
                )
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

            Text("Repeat", style = MaterialTheme.typography.labelMedium)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                RECURRENCE_OPTIONS.forEach { (value, label) ->
                    FilterChip(
                        selected = recurrence == value,
                        onClick = { recurrence = value },
                        label = { Text(label) }
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Start work now", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "Adds #working so it shows up under Working",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = startWork, onCheckedChange = { startWork = it })
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant
            ) {
                Text(
                    text = preview,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    style = MaterialTheme.typography.labelMedium,
                    fontFamily = FontFamily.Monospace
                )
            }

            Spacer(Modifier.padding(top = 2.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text("Cancel") }
                Button(
                    onClick = {
                        onAdd(NewTaskInput(title.trim(), due, scheduled, start, priority, recurrence, startWork))
                    },
                    enabled = title.isNotBlank()
                ) { Text("Add task") }
            }
        }
    }

    val field = dateField
    if (field != null) {
        key(field) {
            val initial = when (field) {
                AddDateField.DUE -> due
                AddDateField.SCHEDULED -> scheduled
                AddDateField.START -> start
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
                                    AddDateField.DUE -> due = date
                                    AddDateField.SCHEDULED -> scheduled = date
                                    AddDateField.START -> start = date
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
}

@Composable
private fun DateRow(field: AddDateField, date: LocalDate?, onPick: () -> Unit, onClear: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(field.label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Surface(shape = RoundedCornerShape(50), onClick = onPick) {
            Text(
                text = date?.toString() ?: "None",
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (date != null) {
            IconButton(onClick = onClear) {
                Icon(Icons.Default.Close, contentDescription = "Clear ${field.label}")
            }
        } else {
            Spacer(Modifier.padding(horizontal = 16.dp))
        }
    }
}
