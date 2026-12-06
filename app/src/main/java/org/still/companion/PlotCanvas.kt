// SPDX-License-Identifier: AGPL-3.0-or-later
package org.still.companion

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal class PlotCoordinates(
    val axis: TimelineAxis,
    private val size: Size,
    val top: Float,
    val weight: Float,
    private val ticks: List<Double>,
) {
    val bottom = size.height - top
    fun x(at: Long) = (axis.fraction(at) * size.width).toFloat()
    fun y(value: Double, scale: List<Double> = ticks) =
        top + ((scale.first() - value) / (scale.first() - scale.last()) * (bottom - top)).toFloat()
}

internal fun DrawScope.drawTimeline(
    axis: TimelineAxis, ticks: List<Double>, inset: Dp, cursor: Long?,
    plot: DrawScope.(PlotCoordinates) -> Unit,
) {
    val coordinates = PlotCoordinates(axis, size, inset.toPx(), 1.7.dp.toPx(), ticks)
    ticks.forEach {
        val y = coordinates.y(it)
        drawLine(Line, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
    }
    clipRect(left = 0f, top = coordinates.top - coordinates.weight, right = size.width,
        bottom = coordinates.bottom + coordinates.weight) {
        plot(coordinates)
        if (cursor != null && cursor in axis.range) {
            val x = coordinates.x(cursor)
            drawLine(TextGreen.copy(alpha = .55f), Offset(x, coordinates.top), Offset(x, coordinates.bottom), 1.dp.toPx())
        }
    }
}

internal fun DrawScope.drawTimelineMarks(coordinates: PlotCoordinates, marks: List<PlotMark>, dots: Boolean = false) {
    val path = Path()
    marks.forEachIndexed { index, mark ->
        val x = coordinates.x(mark.at)
        val y = coordinates.y(mark.value)
        if (mark.connected && !dots) {
            path.lineTo(x, y)
        } else {
            path.moveTo(x, y)
            if (mark.at in coordinates.axis.range && (dots || marks.getOrNull(index + 1)?.connected != true)) {
                drawCircle(ChartGreen, coordinates.weight / 2, Offset(x, y))
            }
        }
    }
    if (!dots) drawPath(path, ChartGreen, style = Stroke(coordinates.weight))
}
