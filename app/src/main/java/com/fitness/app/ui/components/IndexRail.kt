package com.fitness.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.fitness.app.ui.theme.FitnessShape
import com.fitness.app.ui.theme.Space

/**
 * A thin strip of jump targets down the side of a long list — the letter index
 * a phone contacts app has.
 *
 * Dragging is the point rather than a bonus: the whole reason to reach for this
 * instead of flinging the list is to sweep to roughly the right place in one
 * motion, so a press anywhere on the strip tracks continuously and reports each
 * new label it crosses.
 *
 * Placed with [Alignment.CenterEnd] by the caller, which resolves to the left
 * edge under RTL — the mirrored position, which is where it belongs in Hebrew.
 */
@Composable
fun IndexRail(
    labels: List<String>,
    onSelect: (index: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (labels.size < 2) return

    val haptics = LocalHapticFeedback.current
    var height by remember { mutableIntStateOf(0) }
    var active by remember { mutableStateOf(-1) }

    /** Which label sits under [y], or -1 before the strip has been measured. */
    fun labelAt(y: Float): Int {
        if (height <= 0) return -1
        val slot = height.toFloat() / labels.size
        return (y / slot).toInt().coerceIn(0, labels.lastIndex)
    }

    fun moveTo(y: Float) {
        val index = labelAt(y)
        if (index < 0 || index == active) return
        active = index
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        onSelect(index)
    }

    Column(
        modifier = modifier
            .width(RAIL_WIDTH)
            .background(
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.9f),
                shape = FitnessShape.pill,
            )
            .padding(vertical = Space.x2)
            .onSizeChanged { height = it.height }
            .pointerInput(labels) {
                // Drag and tap are separate detectors: a plain tap never
                // reaches detectVerticalDragGestures, and jumping by tapping a
                // letter is the obvious thing to try first.
                detectTapGestures { moveTo(it.y); active = -1 }
            }
            .pointerInput(labels) {
                detectVerticalDragGestures(
                    onDragStart = { moveTo(it.y) },
                    // Cleared so the next press re-reports even the same label.
                    onDragEnd = { active = -1 },
                    onDragCancel = { active = -1 },
                    onVerticalDrag = { change, _ -> moveTo(change.position.y) },
                )
            }
            .semantics { contentDescription = "ניווט מהיר ברשימה" },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(1.dp),
    ) {
        labels.forEach { label ->
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(RAIL_WIDTH),
            )
        }
    }
}

/**
 * Narrow on purpose: it overlays the list, and every dp it takes is a dp of
 * meal name that gets truncated behind it.
 */
private val RAIL_WIDTH = 22.dp
