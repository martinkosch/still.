// SPDX-License-Identifier: AGPL-3.0-or-later
package org.still.companion

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateCentroidSize
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/** A chart in the activity feed reserves horizontal drags for date navigation. */
@Composable
internal fun Modifier.scrub(
    axis: TimelineAxis,
    dragToSelect: Boolean = true,
    onPinch: ((focus: Double, pan: Double, scale: Double) -> Unit)? = null,
    onTarget: (Long) -> Unit,
): Modifier {
    val currentAxis by rememberUpdatedState(axis)
    val target by rememberUpdatedState(onTarget)
    val pinch by rememberUpdatedState(onPinch)
    return pointerInput(dragToSelect) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            var twoFingers = false
            var pinching = false
            var scrubbing = false
            var motion = 0f
            val slop = viewConfiguration.touchSlop
            while (true) {
                val event = awaitPointerEvent()
                if (event.changes.any { it.isConsumed }) break
                val width = size.width.coerceAtLeast(1).toDouble()
                if (event.changes.count { it.pressed } > 1) twoFingers = true
                if (twoFingers) {
                    if (pinch != null && event.changes.count { it.pressed && it.previousPressed } >= 2) {
                        val scale = event.calculateZoom()
                        val pan = event.calculatePan().x
                        motion += abs(pan) + abs(1f - scale) * event.calculateCentroidSize(useCurrent = false)
                        if (pinching || motion > slop) {
                            pinching = true
                            val focus = event.calculateCentroid(useCurrent = false).x / width
                            pinch?.invoke(focus, pan / width, scale.toDouble())
                            event.changes.filter { it.pressed }.forEach { it.consume() }
                        }
                    }
                } else {
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    val distance = change.position - down.position
                    if (!scrubbing && abs(distance.y) > slop && abs(distance.y) >= abs(distance.x)) break
                    if (abs(distance.x) > slop) {
                        if (!dragToSelect) break
                        scrubbing = true
                    }
                    if (scrubbing || !change.pressed) {
                        target(currentAxis.atFraction(change.position.x / width))
                        change.consume()
                    }
                }
                if (event.changes.none { it.pressed }) break
            }
        }
    }
}

@Composable
internal fun Modifier.swipePeriod(onSwipe: (Long) -> Unit): Modifier {
    val shift by rememberUpdatedState(onSwipe)
    return pointerInput(Unit) {
        val threshold = 56.dp.toPx()
        val slop = viewConfiguration.touchSlop
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            var swiping = false
            while (true) {
                val event = awaitPointerEvent()
                if (event.changes.any { it.isConsumed || it.id != down.id && it.pressed }) break
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                val distance = change.position - down.position
                if (!swiping && abs(distance.y) > slop && abs(distance.y) >= abs(distance.x)) break
                if (abs(distance.x) > slop) swiping = true
                if (swiping) change.consume()
                if (!change.pressed) {
                    if (swiping && abs(distance.x) >= threshold) shift(if (distance.x < 0) 1 else -1)
                    break
                }
            }
        }
    }
}
