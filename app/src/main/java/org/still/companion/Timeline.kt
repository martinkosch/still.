// SPDX-License-Identifier: AGPL-3.0-or-later
package org.still.companion

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToLong

/** A calendar axis allocates equal-width slots to local dates, even across DST. */
class TimelineAxis(val range: Range, val calendarZone: ZoneId? = null) {
    private val firstDay = calendarZone?.let { Instant.ofEpochMilli(range.from).atZone(it).toLocalDate() }
    val days: Int = calendarZone?.let {
        ChronoUnit.DAYS.between(firstDay, Instant.ofEpochMilli(range.until).atZone(it).toLocalDate()).toInt().coerceAtLeast(1)
    } ?: 0
    fun dayAt(index: Int): LocalDate = requireNotNull(firstDay).plusDays(index.toLong())
    fun index(at: Long): Int = ChronoUnit.DAYS.between(firstDay, Instant.ofEpochMilli(at).atZone(requireNotNull(calendarZone)).toLocalDate()).toInt()
    fun fraction(at: Long): Double = if (calendarZone != null) (index(at) + .5) / days
        else (at - range.from).toDouble() / (range.until - range.from)
    fun atFraction(fraction: Double): Long {
        val f = fraction.coerceIn(0.0, 1.0)
        return if (calendarZone != null) dayRange(dayAt(floor(f * days).toInt().coerceIn(0, days - 1)), calendarZone).from
        else (range.from + ((range.until - range.from) * f).roundToLong()).coerceIn(range.from, range.until - 1)
    }
}
data class TimelineSelection(val at: Long, val point: Point?)

/** Selection uses the original samples, never chart-decimated points or interpolation. */
fun timelinePoints(points: List<Point>, range: Range): List<Point> = points.filter { it.at in range && it.value.isFinite() }
    .groupBy { it.at }.values.mapNotNull { group -> group.first().takeIf { group.all { p -> p.value == it.value } } }.sortedBy { it.at }

fun selectTimelinePoint(points: List<Point>, axis: TimelineAxis, target: Long, maxGapMs: Long): TimelineSelection {
    require(maxGapMs > 0)
    val at = target.coerceIn(axis.range.from, axis.range.until - 1)
    if (axis.calendarZone != null) {
        val date = axis.index(at)
        val slot = dayRange(axis.dayAt(date), axis.calendarZone).from
        val point = points.singleOrNull { axis.index(it.at) == date }
        return TimelineSelection(slot, point)
    }
    // Binary search against the sorted, validated original samples.
    val i = points.binarySearchBy(at) { it.at }
    val insertion = if (i >= 0) i else -i - 1
    val nearest = listOfNotNull(points.getOrNull(insertion - 1), points.getOrNull(insertion))
        .minByOrNull { abs(it.at - at) }
        ?.takeIf { abs(it.at - at) <= maxGapMs / 2 }
    return TimelineSelection(nearest?.at ?: at, nearest)
}
fun calendarSegments(points: List<Point>, axis: TimelineAxis): List<List<Point>> {
    require(axis.calendarZone != null)
    val result = mutableListOf<MutableList<Point>>()
    for (point in points) {
        val last = result.lastOrNull()
        if (last == null || axis.index(point.at) != axis.index(last.last().at) + 1) result.add(mutableListOf(point))
        else last.add(point)
    }
    return result
}

/** Do not label conflicting or unrecorded stage intervals as a known stage. */
fun sleepSegmentAt(sleep: SleepSummary, at: Long): SleepSegment? = sleep.segments.singleOrNull { at >= it.from && at < it.until }
