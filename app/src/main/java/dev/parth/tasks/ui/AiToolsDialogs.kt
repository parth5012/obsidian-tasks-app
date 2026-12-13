package dev.parth.tasks.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Brain dump: free text in, Obsidian Tasks lines out, with a checklist so the
 * user can drop the lines they do not want before adding them.
 *
 * Stateless: [input] and [results] live in the view model, the checkbox
 * selection is local to the dialog.
 */
@Composable
fun BrainDumpDialog(
    input: String,
    busy: Boolean,
    results: List<String>,
    onInputChange: (String) -> Unit,
    onConvert: () -> Unit,
    onAdd: (List<String>) -> Unit,
    onDismiss: () -> Unit
) {
    val checked = remember(results) {
        mutableStateListOf<Boolean>().apply { addAll(List(results.size) { true }) }
    }
    val selected = results.filterIndexed { index, _ -> checked.getOrElse(index) { true } }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Brain dump") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = input,
                    onValueChange = onInputChange,
                    label = { Text("Notes") },
                    placeholder = { Text("Everything on your mind…") },
                    minLines = 3,
                    maxLines = 6,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth()
                )
                if (busy) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                if (results.isNotEmpty()) {
                    Text(
                        "${results.size} tasks found",
                        style = MaterialTheme.typography.labelMedium
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 240.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        results.forEachIndexed { index, line ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(
                                    checked = checked.getOrElse(index) { true },
                                    onCheckedChange = { checked[index] = it }
                                )
                                Text(
                                    text = line,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (results.isEmpty()) {
                Button(onClick = onConvert, enabled = input.isNotBlank() && !busy) {
                    Text("Convert")
                }
            } else {
                Button(
                    onClick = { onAdd(selected) },
                    enabled = selected.isNotEmpty() && !busy
                ) {
                    Text(if (selected.size == 1) "Add 1 task" else "Add ${selected.size} tasks")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

/**
 * Weekly review: run the AI on the current task list, then read the markdown
 * answer inline. Stateless: [review] and [busy] come from the view model.
 */
@Composable
fun WeeklyReviewDialog(
    review: String?,
    busy: Boolean,
    onRun: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Weekly review") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (review == null) {
                    Text(
                        "Summarise this week's tasks into Now, Stuck and Next.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    if (busy) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 360.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        MarkdownText(text = review)
                    }
                }
            }
        },
        confirmButton = {
            if (review == null) {
                Button(onClick = onRun, enabled = !busy) {
                    Text(if (busy) "Running…" else "Run review")
                }
            } else {
                Button(onClick = onDismiss) { Text("Close") }
            }
        },
        dismissButton = {
            if (review == null) {
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )
}
