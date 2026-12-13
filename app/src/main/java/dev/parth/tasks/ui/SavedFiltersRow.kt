package dev.parth.tasks.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import dev.parth.tasks.data.SavedFilter
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Horizontal row of saved filter chips plus a trailing "+ Save" chip.
 *
 * Tapping a chip reapplies it, long-pressing one offers Delete, and "+ Save"
 * asks for a name and stores the current chip + search + project combination.
 * Stateless: the caller owns persistence and the active filter state.
 */
@Composable
fun SavedFiltersRow(
    filters: List<SavedFilter>,
    activeName: String?,
    onApply: (SavedFilter) -> Unit,
    onDelete: (SavedFilter) -> Unit,
    onSaveCurrent: (String) -> Unit
) {
    var menuFor by remember { mutableStateOf<SavedFilter?>(null) }
    var showSave by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        filters.forEach { filter ->
            Box {
                FilterChip(
                    selected = filter.name == activeName,
                    // A long press opens the menu on release, so skip the apply then.
                    onClick = { if (menuFor == null) onApply(filter) },
                    label = { Text(filter.name) },
                    modifier = Modifier.longPress(filter) { menuFor = filter }
                )
                DropdownMenu(
                    expanded = menuFor?.name == filter.name,
                    onDismissRequest = { menuFor = null }
                ) {
                    DropdownMenuItem(
                        text = { Text("Delete") },
                        onClick = {
                            menuFor = null
                            onDelete(filter)
                        }
                    )
                }
            }
        }
        FilterChip(
            selected = false,
            onClick = {
                name = ""
                showSave = true
            },
            label = { Text("+ Save") }
        )
    }

    if (showSave) {
        AlertDialog(
            onDismissRequest = { showSave = false },
            title = { Text("Save filter") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    placeholder = { Text("Filter name") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(
                    enabled = name.isNotBlank(),
                    onClick = {
                        onSaveCurrent(name.trim())
                        showSave = false
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showSave = false }) { Text("Cancel") }
            }
        )
    }
}

/**
 * Calls [onLongPress] when the pointer stays down, still, for the platform
 * long-press time. The chip's own clickable consumes the press first, so this
 * detector ignores consumption instead of competing with it; it gives up as
 * soon as the finger moves past touch slop (a scroll) or lifts (a tap).
 */
private fun Modifier.longPress(key: Any, onLongPress: () -> Unit): Modifier = pointerInput(key) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val releasedInTime = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
            var pressed = true
            var moved = false
            while (pressed) {
                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                pressed = change.pressed
                if (!moved && (change.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                    moved = true
                }
            }
            !moved
        }
        if (releasedInTime == null) onLongPress()
    }
}
