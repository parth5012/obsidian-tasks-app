package dev.parth.tasks.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.sign

/** Green background revealed by a right swipe (complete). */
private val SwipeComplete = Color(0xFF2E7D32)

/** Red background revealed by a left swipe (delete). */
private val SwipeDelete = Color(0xFFC62828)

/** Row must travel this far (or 35% of its width) before a swipe counts. */
private val SwipeThreshold = 120.dp

/** Background stays revealed this wide while the finger holds a passed swipe. */

/**
 * Adds or removes [lineIndex] from [selected].
 *
 * Pure so selection logic can be unit-tested without a Compose runtime. The
 * parent identifies tasks by their markdown line index, which is stable while
 * the file is open.
 */
fun toggleSelection(selected: Set<Int>, lineIndex: Int): Set<Int> =
    if (lineIndex in selected) selected - lineIndex else selected + lineIndex

/**
 * Contextual bar for selection mode: "N selected", close, Complete and Delete.
 *
 * Stateless; the parent owns [count] and the selected set. Sits above the list
 * (inside the same Column as the LazyColumn). Every action is also reachable
 * from a row's own checkbox or menu, so nothing is swipe-only.
 */
@Composable
fun SelectionActionBar(
    count: Int,
    onClose: () -> Unit,
    onComplete: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(start = 4.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            IconButton(onClick = onClose) {
                Icon(Icons.Default.Close, contentDescription = "Exit selection mode")
            }
            Text(
                text = "$count selected",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onComplete, enabled = count > 0) { Text("Complete") }
            TextButton(onClick = onDelete, enabled = count > 0) {
                Text("Delete", color = MaterialTheme.colorScheme.error)
            }
        }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
}

/**
 * Wraps a list row with horizontal swipe gestures.
 *
 * Swiping right past [SwipeThreshold] (or 35% of the row width) calls
 * [onComplete]; swiping left past it calls [onDelete]. The caller shows any
 * confirmation dialog. The drag is only claimed once it is clearly horizontal,
 * so vertical list scrolling still wins.
 *
 * [content] receives the modifier that must be applied to the row, so the row
 * moves while the colored background stays put behind it.
 */
@Composable
fun SwipeableRow(
    onComplete: () -> Unit,
    onDelete: () -> Unit,
    content: @Composable (Modifier) -> Unit
) {
    val density = LocalDensity.current
    val thresholdPx = with(density) { SwipeThreshold.toPx() }
    var widthPx by remember { mutableIntStateOf(0) }
    var offsetPx by remember { mutableIntStateOf(0) }
    val complete by rememberUpdatedState(onComplete)
    val delete by rememberUpdatedState(onDelete)
    val anim = remember { Animatable(0f) }
    val effectiveThreshold = maxOf(thresholdPx, widthPx * 0.35f)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .onSizeChanged { widthPx = it.width }
    ) {
        if (offsetPx != 0) {
            val right = offsetPx > 0
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .background(if (right) SwipeComplete else SwipeDelete)
                    .padding(horizontal = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = if (right) Arrangement.Start else Arrangement.End
            ) {
                Icon(
                    imageVector = if (right) Icons.Default.CheckCircle else Icons.Default.Delete,
                    contentDescription = if (right) "Complete" else "Delete",
                    tint = Color.White,
                    modifier = Modifier.size(28.dp)
                )
            }
        }
        content(
            Modifier
                .offset { IntOffset(offsetPx, 0) }
                .pointerInput(effectiveThreshold) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        var dragging = false
                        var claimed = false
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            val delta = change.position - down.position
                            if (!dragging) {
                                if (delta.getDistance() > viewConfiguration.touchSlop) {
                                    // Only claim a clearly horizontal drag; a mostly
                                    // vertical one belongs to the list's scrolling.
                                    if (abs(delta.x) > abs(delta.y)) {
                                        dragging = true
                                        claimed = true
                                        change.consume()
                                    } else {
                                        break
                                    }
                                }
                            } else {
                                offsetPx = delta.x.toInt()
                                change.consume()
                            }
                            if (!change.pressed) break
                        }
                        if (claimed) {
                            if (abs(offsetPx) >= effectiveThreshold) {
                                val direction = sign(offsetPx.toFloat())
                                offsetPx = 0
                                if (direction > 0) complete() else delete()
                            } else {
                                offsetPx = 0
                            }
                        }
                    }
                }
        )
    }
}
