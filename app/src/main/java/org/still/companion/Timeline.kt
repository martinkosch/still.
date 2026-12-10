// SPDX-License-Identifier: AGPL-3.0-or-later
package org.still.companion

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlin.math.roundToInt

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

    internal fun window(view: Range): PlotWindow {
        if (calendarZone != null) {
            val start = index(view.from).toDouble() / days
            return PlotWindow(start, index(view.until).toDouble() / days - start)
        }
        return PlotWindow(fraction(view.from), fraction(view.until) - fraction(view.from))
    }

    internal fun crop(window: PlotWindow): Range {
        if (calendarZone != null) {
            val count = (window.width * days).roundToInt().coerceIn(1, days)
            val first = (window.start * days).roundToInt().coerceIn(0, days - count)
            return Range(dayRange(dayAt(first), calendarZone).from, dayRange(dayAt(first + count - 1), calendarZone).until)
        }
        val duration = range.until - range.from
        val from = range.from + (duration * window.start).roundToLong().coerceIn(0, duration - 1)
        val until = maxOf(from + 1, range.from + (duration * (window.start + window.width)).roundToLong())
        return Range(from, minOf(until, range.until))
    }
}
data class TimelineSelection(val at: Long, val point: Point?)

/** Use fractional positions during gestures so sub-day pinch movement is not rounded away. */
internal data class PlotWindow(val start: Double = 0.0, val width: Double = 1.0) {
    fun transform(focus: Double, pan: Double, scale: Double, minimum: Double): PlotWindow {
        val nextWidth = (width / scale).coerceIn(minimum, 1.0)
        val anchor = focus.coerceIn(0.0, 1.0)
        val nextStart = start + anchor * width - (anchor + pan) * nextWidth
        return PlotWindow(nextStart.coerceIn(0.0, 1.0 - nextWidth), nextWidth)
    }
}

/** Selection uses the original samples, never chart-decimated points or interpolation. */
fun timelinePoints(points: List<Point>, range: Range): List<Point> = points.filter { it.at in range && it.value.isFinite() }
    .groupBy { it.at }.values.mapNotNull { group -> group.first().takeIf { group.all { p -> p.value == it.value } } }.sortedBy { it.at }

/** Trim empty edges while retaining holes inside the recording and whole calendar slots. */
internal fun recordedPlotRange(buckets: List<PlotBucket>, full: Range, wholeBins: Boolean): Range {
    val first = buckets.firstOrNull() ?: return full
    val last = buckets.last()
    if (wholeBins) return Range(maxOf(full.from, first.range.from), minOf(full.until, last.range.until))
    val padding = ((last.lastAt - first.firstAt) / 20).coerceAtLeast(PLOT_GAP_MS)
    return Range(maxOf(full.from, first.firstAt - padding), minOf(full.until, last.lastAt + padding + 1))
}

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

internal const val PLOT_DAY_MS = 24 * STEP_HOUR_MS
internal const val PLOT_GAP_MS = 5 * STEP_MINUTE_MS

internal val Metric.averagePlot: Boolean
    get() = when (this) {
        Metric.HEART, Metric.HRV, Metric.OXYGEN, Metric.RESPIRATION, Metric.STRESS, Metric.WRIST_TEMPERATURE -> true
        else -> false
    }

data class PlotBucket(val range: Range, val firstAt: Long, val lastAt: Long, val count: Int, val total: Double, val fallbackSteps: Double = 0.0) {
    internal val mean get() = total / count
    internal val center get() = firstAt + (lastAt - firstAt) / 2
    internal fun combine(other: PlotBucket) = PlotBucket(Range(range.from, maxOf(range.until, other.range.until)),
        minOf(firstAt, other.firstAt), maxOf(lastAt, other.lastAt), count + other.count, total + other.total,
        fallbackSteps + other.fallbackSteps)
}

internal fun Point.asPlotBucket() = PlotBucket(Range(at, at + 1), at, at, 1, value)

private fun plotBucketRange(day: Range, at: Long, interval: Long): Range {
    if (interval == PLOT_DAY_MS) return day
    val start = day.from + ((at - day.from) / interval) * interval
    return Range(start, minOf(day.until, start + interval))
}

/** Leave empty intervals absent. For sampled lines, preserve gaps even inside a single time bin. */
internal fun plotBuckets(points: List<Point>, zone: ZoneId, interval: Long, sampled: Boolean = false): List<PlotBucket> {
    val result = mutableListOf<PlotBucket>()
    var day: Range? = null
    var previousSlot: Range? = null
    for (point in points) {
        val currentDay = day?.takeIf { point.at in it }
            ?: dayRange(Instant.ofEpochMilli(point.at).atZone(zone).toLocalDate(), zone).also { day = it }
        val slot = plotBucketRange(currentDay, point.at, interval)
        val next = if (sampled) point.asPlotBucket() else PlotBucket(slot, point.at, point.at, 1, point.value)
        val previous = result.lastOrNull()
        if (previous != null && previousSlot == slot && (!sampled || point.at - previous.lastAt <= PLOT_GAP_MS)) {
            result[result.lastIndex] = previous.combine(next)
        } else {
            result.add(next)
        }
        previousSlot = slot
    }
    return result
}

internal fun stepStorageInterval(period: Period?): Long = when (period) {
    Period.MONTH -> 5 * STEP_MINUTE_MS
    Period.YEAR -> 15 * STEP_MINUTE_MS
    else -> STEP_MINUTE_MS
}

private val stepIntervals = listOf(1, 2, 5, 10, 15, 30, 60, 120, 240, 360, 720, 1440).map { it * STEP_MINUTE_MS }

internal fun stepPlotInterval(minimum: Long): Long = stepIntervals.firstOrNull { it >= minimum } ?: PLOT_DAY_MS

/** Leave room for the recorded interval and the spacing between successive observations. */
internal fun stepResolution(buckets: List<PlotBucket>): Long = when (buckets.size) {
    0 -> PLOT_DAY_MS
    1 -> stepPlotInterval(buckets[0].range.until - buckets[0].range.from)
    else -> {
        var shortest = PLOT_DAY_MS
        for (index in 1 until buckets.size) {
            val before = buckets[index - 1]
            val after = buckets[index]
            shortest = minOf(shortest, maxOf(before.range.until - before.range.from, after.range.until - after.range.from,
                after.firstAt - before.lastAt))
        }
        stepPlotInterval(shortest)
    }
}

internal fun localDaysCovering(range: Range, zone: ZoneId): Range {
    val first = Instant.ofEpochMilli(range.from).atZone(zone).toLocalDate()
    val last = Instant.ofEpochMilli(range.until - 1).atZone(zone).toLocalDate()
    return Range(dayRange(first, zone).from, dayRange(last, zone).until)
}

/** Sum whole recorded windows. A batch that crosses a bin boundary joins the bins it overlaps. */
internal fun stepPlotBuckets(windows: List<PlotBucket>, zone: ZoneId, interval: Long): List<PlotBucket> {
    val result = mutableListOf<PlotBucket>()
    var day: Range? = null
    for (window in windows) {
        val currentDay = day?.takeIf { window.range.from in it }
            ?: localDaysCovering(window.range, zone).also { day = it }
        val first = plotBucketRange(currentDay, window.range.from, interval)
        val last = plotBucketRange(currentDay, window.range.until - 1, interval)
        val bucket = window.copy(range = Range(first.from, last.until))
        val previous = result.lastOrNull()
        if (previous != null && previous.range.until > bucket.range.from) {
            result[result.lastIndex] = previous.combine(bucket)
        } else {
            result.add(bucket)
        }
    }
    return result
}

/** Keep timestamped batches even when part of the saved total has no timestamp. */
internal fun phoneStepDay(daily: PlotBucket, batches: List<Point>, zone: ZoneId, interval: Long): List<PlotBucket> =
    if (batches.isNotEmpty() && batches.sumOf { it.value } <= daily.total) {
        plotBuckets(batches, zone, interval)
    } else listOf(daily)

internal fun visiblePlotBuckets(buckets: List<PlotBucket>, range: Range, includeNeighbors: Boolean = false): List<PlotBucket> {
    val first = buckets.binarySearch { if (it.range.until <= range.from) -1 else 1 }.inv()
    val end = buckets.binarySearch(fromIndex = first) { if (it.range.from < range.until) -1 else 1 }.inv()
    return if (includeNeighbors) buckets.subList(maxOf(0, first - 1), minOf(buckets.size, end + 1))
        else buckets.subList(first, end)
}

internal const val MIN_LINE_WINDOW_MS = 1_000L

/** A zoomed line needs room for real adjacent readings or the span of a stored average. */
internal fun linePlotResolution(buckets: List<PlotBucket>): Long {
    val first = buckets.firstOrNull() ?: return PLOT_GAP_MS
    if (buckets.size == 1) return maxOf(PLOT_GAP_MS, first.range.until - first.range.from)
    var closest = Long.MAX_VALUE
    var before = first
    for (index in 1 until buckets.size) {
        val after = buckets[index]
        closest = minOf(closest, maxOf(before.range.until - before.range.from, after.range.until - after.range.from,
            after.center - before.center))
        before = after
    }
    return maxOf(MIN_LINE_WINDOW_MS, closest)
}

internal fun selectPlotBucket(buckets: List<PlotBucket>, at: Long, snap: Boolean, gapMs: Long = PLOT_GAP_MS): PlotBucket? {
    val index = buckets.binarySearch {
        when {
            it.range.until <= at -> -1
            it.range.from > at -> 1
            else -> 0
        }
    }
    if (index >= 0) return buckets[index]
    if (!snap) return null
    val insertion = index.inv()
    fun distance(bucket: PlotBucket) = maxOf(bucket.firstAt - at, at - bucket.lastAt, 0)
    return listOfNotNull(buckets.getOrNull(insertion - 1), buckets.getOrNull(insertion))
        .minByOrNull(::distance)?.takeIf { distance(it) <= gapMs / 2 }
}

/** Only extend pulse or stress lines when several recorded intervals establish a cadence. */
internal fun plotConnectionGap(metric: Metric, buckets: List<PlotBucket>): Long {
    val maxMinutes = when (metric) {
        Metric.HEART -> 30
        Metric.STRESS -> 60
        else -> return PLOT_GAP_MS
    }
    val matches = IntArray(maxMinutes + 1)
    var before = 0L
    var previous = 0L
    for (index in 1 until buckets.size) {
        val gap = buckets[index].firstAt - buckets[index - 1].lastAt
        val shortest = minOf(before, previous, gap)
        val longest = maxOf(before, previous, gap)
        if (shortest >= PLOT_GAP_MS && longest <= maxMinutes * STEP_MINUTE_MS && longest - shortest <= shortest / 3) {
            val middle = before + previous + gap - shortest - longest
            matches[((middle + STEP_MINUTE_MS / 2) / STEP_MINUTE_MS).toInt()]++
        }
        before = previous
        previous = gap
    }
    val cadence = matches.indices.maxBy { matches[it] }
    return if (matches[cadence] == 0) PLOT_GAP_MS else cadence * STEP_MINUTE_MS * 8 / 5
}

/** Rise through recorded bins and carry the recorded total through empty time. */
internal fun stepRunningTotal(buckets: List<PlotBucket>, elapsed: Range): List<Point> {
    if (buckets.isEmpty()) return emptyList()
    return buildList {
        var total = 0.0
        var cursor = elapsed.from
        add(Point(cursor, total))
        for (bucket in buckets) {
            val start = maxOf(bucket.range.from, cursor)
            val end = minOf(bucket.range.until, elapsed.until)
            if (start >= elapsed.until) break
            if (end <= start) continue
            if (start > cursor) add(Point(start, total))
            total += bucket.total
            add(Point(end, total))
            cursor = end
        }
        if (cursor < elapsed.until) add(Point(elapsed.until, total))
    }
}

internal data class PlotMark(val at: Long, val value: Double, val connected: Boolean)

/** Reduce drawing work to the visible columns while keeping readings and gaps independent of zoom. */
internal fun plotMarks(buckets: List<PlotBucket>, axis: TimelineAxis, columns: Int, gapMs: Long = PLOT_GAP_MS,
                       breaks: List<Long> = emptyList()): List<PlotMark> {
    if (axis.calendarZone != null) return buckets.mapIndexed { index, bucket ->
        PlotMark(bucket.center, bucket.mean, buckets.getOrNull(index - 1)?.range?.until == bucket.range.from)
    }
    val first = buckets.firstOrNull() ?: return emptyList()
    val marks = mutableListOf<PlotMark>()
    fun column(at: Long) = floor(axis.fraction(at) * columns).toInt().coerceIn(-1, columns)
    var firstAt = first.firstAt
    var lastAt = first.lastAt
    var total = first.total
    var count = first.count
    var currentColumn = column(first.center)
    var connected = false
    val breakAtStart = breaks.binarySearch(first.lastAt + 1)
    var nextBreak = if (breakAtStart >= 0) breakAtStart else breakAtStart.inv()
    for (index in 1 until buckets.size) {
        val next = buckets[index]
        val nextColumn = column(next.center)
        val breakIndex = nextBreak
        while (nextBreak < breaks.size && breaks[nextBreak] <= next.firstAt) nextBreak++
        val gap = next.firstAt - lastAt > gapMs || nextBreak != breakIndex
        if (nextColumn == currentColumn && nextColumn in 0 until columns && !gap) {
            total += next.total
            count += next.count
        } else {
            marks.add(PlotMark(firstAt + (lastAt - firstAt) / 2, total / count, connected))
            connected = !gap
            currentColumn = nextColumn
            firstAt = next.firstAt
            total = next.total
            count = next.count
        }
        lastAt = next.lastAt
    }
    marks.add(PlotMark(firstAt + (lastAt - firstAt) / 2, total / count, connected))
    return marks
}

/** Nice numbers keep the axis readable while including recorded extremes and guides. */
internal fun plotTicks(low: Double, high: Double, wholeNumbers: Boolean = false, nonNegative: Boolean = false): List<Double> {
    val minimum = if (nonNegative) low.coerceAtLeast(0.0) else low
    val ideal = ((high - minimum) / 4).coerceAtLeast(if (wholeNumbers) 1.0 else 0.001)
    val magnitude = 10.0.pow(floor(log10(ideal)))
    val step = listOf(1.0, 2.0, 2.5, 5.0, 10.0).map { it * magnitude }
        .first { it >= ideal && (!wholeNumbers || it % 1.0 == 0.0) }
    val first = floor(minimum / step).toLong()
    val last = ceil(high / step).toLong().coerceAtLeast(first + 1)
    return (last downTo first).map { it * step }
}

/** Do not label conflicting or unrecorded stage intervals as a known stage. */
fun sleepSegmentAt(sleep: SleepSummary, at: Long): SleepSegment? = sleep.segments.singleOrNull { at >= it.from && at < it.until }
