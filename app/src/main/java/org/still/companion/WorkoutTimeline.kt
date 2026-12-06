// SPDX-License-Identifier: AGPL-3.0-or-later
package org.still.companion

import kotlin.math.abs
import kotlin.math.roundToInt

const val WORKOUT_PAGE_SIZE = 50
const val MAX_WORKOUT_POINTS = 200_000
const val WORKOUT_SNAP_MS = 15_000L
const val WORKOUT_LINE_GAP_MS = 60_000L

/** Values are the upstream track's native units; display conversion happens only in the UI. */
enum class WorkoutField(val title: String, val unit: String) {
    HEART("Heart rate", "bpm"), SPEED("Speed", "km/h"), ELEVATION("Elevation", "m");
    fun valid(value: Double) = value.isFinite() && when (this) {
        HEART -> value in 1.0..254.0
        SPEED -> value >= 0.0
        ELEVATION -> value > -20_000.0
    }
    fun format(value: Double): String = when (this) {
        SPEED -> String.format(java.util.Locale.getDefault(), "%.1f", value * 3.6)
        else -> java.text.NumberFormat.getIntegerInstance().format(value.roundToInt())
    }
}

data class WorkoutRecord(val id: Long, val title: String, val start: Long, val end: Long) {
    init { require(start >= 0 && end > start && end < Long.MAX_VALUE) }
    val range get() = Range(start, end + 1)
    val elapsedMs get() = end - start
}
data class WorkoutPage(val records: List<WorkoutRecord>, val more: Boolean, val availability: Availability, val skipped: Int = 0)
data class WorkoutSample(val at: Long, val segment: Int, val values: Map<WorkoutField, Double>)
data class WorkoutFrame(val at: Long, val segment: Int?, val values: Map<WorkoutField, Double>)
data class WorkoutSelection(val at: Long, val frame: WorkoutFrame?)
data class WorkoutChart(val segments: List<List<Point>>, val min: Double, val max: Double)
enum class WorkoutExtra(val title: String, val unit: String) {
    VO2("VO₂ max estimate", "ml/kg/min"), LOAD("Workout load", ""), AEROBIC("Aerobic training effect", "/5"),
    ANAEROBIC("Anaerobic training effect", "/5"), PACE("Average pace", "/km"), CADENCE("Average cadence", "spm"),
    STRIDE("Average stride", "cm"), GAIN("Elevation gain", "m"), CALORIES("Active calories", "kcal");
    fun valid(value: Double) = value.isFinite() && when(this) {
        VO2 -> value in 1.0..100.0
        // These proto3 numeric fields have no presence bits in the upstream parser.
        // Omit ambiguous default zeros rather than claiming the watch measured zero effect.
        AEROBIC, ANAEROBIC -> value > 0 && value <= 5.0
        LOAD -> value > 0 && value <= 100_000
        PACE -> value > 0 && value <= 86_400
        CADENCE, STRIDE -> value > 0 && value <= 1000
        GAIN, CALORIES -> value > 0 && value <= 1_000_000
    }
    fun display(value: Double): String = when(this) {
        PACE -> workoutElapsed((value*1000).toLong()) + " /km"
        VO2, AEROBIC, ANAEROBIC -> "%.1f".format(value) + " " + unit
        else -> java.text.NumberFormat.getIntegerInstance().format(value.roundToInt()) + if(unit.isEmpty()) "" else " $unit"
    }
}
data class WorkoutDetail(val record: WorkoutRecord, val frames: List<WorkoutFrame>, val availability: Availability,
    val distanceMeters: Double? = null, val activeSeconds: Double? = null, val averageHeartRate: Double? = null, val extra: Map<WorkoutExtra,Double> = emptyMap()) {
    // Constructed on the repository IO dispatcher, not during chart drawing or pointer events.
    val charts: Map<WorkoutField, WorkoutChart> = WorkoutField.entries.mapNotNull { field ->
        val values = frames.mapNotNull { it.values[field] }
        if (values.isEmpty()) null else field to WorkoutChart(workoutChartSegments(frames, field, record.range), values.min(), values.max())
    }.toMap()
}

/** Merge only measurements recorded at the identical timestamp. Conflicting duplicates are unknown. */
fun workoutFrames(samples: List<WorkoutSample>, range: Range): List<WorkoutFrame> = samples.filter { it.at in range }
    .groupBy { it.at }.entries.sortedBy { it.key }.map { (at, group) ->
        val values = WorkoutField.entries.mapNotNull { field ->
            val candidates = group.mapNotNull { it.values[field]?.takeIf(field::valid) }.distinct()
            candidates.singleOrNull()?.let { field to it }
        }.toMap()
        // Even an all-invalid timestamp is an explicit gap between valid readings.
        WorkoutFrame(at, group.map { it.segment }.distinct().singleOrNull(), values)
    }.takeIf { frames -> frames.any { it.values.isNotEmpty() } }.orEmpty()

/** One cursor for every chart. Never use a different nearest timestamp for each metric. */
fun selectWorkoutFrame(frames: List<WorkoutFrame>, range: Range, target: Long): WorkoutSelection {
    val at = target.coerceIn(range.from, range.until - 1)
    val i = frames.binarySearchBy(at) { it.at }
    val insertion = if (i >= 0) i else -i - 1
    val near = listOfNotNull(frames.getOrNull(insertion - 1), frames.getOrNull(insertion))
        .minByOrNull { abs(it.at - at) }?.takeIf { abs(it.at - at) <= WORKOUT_SNAP_MS }
    return WorkoutSelection(near?.at ?: at, near?.takeIf { it.values.isNotEmpty() })
}

/** Preserve pause/segment boundaries and unrecorded intervals. Decimation is drawing-only. */
fun workoutChartSegments(frames: List<WorkoutFrame>, field: WorkoutField, range: Range): List<List<Point>> {
    val groups = mutableListOf<MutableList<Point>>()
    var previous: WorkoutFrame? = null
    for (frame in frames) {
        val value = frame.values[field]
        if (value == null) { previous = null; continue }
        val prev = previous
        if (prev == null || prev.segment == null || frame.segment == null || prev.segment != frame.segment || frame.at - prev.at > WORKOUT_LINE_GAP_MS) {
            groups.add(mutableListOf())
        }
        groups.last().add(Point(frame.at, value))
        previous = frame
    }
    val segments = groups.flatMap { chartSegments(it, range, WORKOUT_LINE_GAP_MS) }
    // A heavily fragmented track must not render hundreds of thousands of separate marks.
    // Preserve each drawn segment's identity; retain all original samples for selection.
    if (segments.size <= 1000 && segments.sumOf { it.size } <= 4000) return segments
    val flattened = segments.flatMapIndexed { index, points -> points.map { index to it } }
    val bucket = ((range.until - range.from) / 800).coerceAtLeast(1L)
    return flattened.groupBy { (_, point) -> (point.at - range.from) / bucket }.values
        .flatMap { bin -> listOf(bin.first(), bin.minBy { it.second.value }, bin.maxBy { it.second.value }, bin.last()).distinct() }
        .sortedBy { it.second.at }.groupBy { it.first }.values.map { group -> group.map { it.second } }
}

internal fun workoutChartInView(frames: List<WorkoutFrame>, field: WorkoutField, range: Range): List<List<Point>> {
    if (frames.isEmpty()) return emptyList()
    fun insertion(at: Long): Int {
        val index = frames.binarySearchBy(at) { it.at }
        return if (index >= 0) index else index.inv()
    }
    val first = maxOf(0, insertion(range.from) - 1)
    val end = minOf(frames.size, insertion(range.until) + 1)
    val adjacent = frames.subList(first, end)
    val drawRange = Range(minOf(range.from, adjacent.first().at), maxOf(range.until, adjacent.last().at + 1))
    return workoutChartSegments(adjacent, field, drawRange)
}

fun adjacentWorkoutFrame(frames: List<WorkoutFrame>, at: Long, delta: Int): WorkoutFrame? {
    require(delta == -1 || delta == 1)
    val index = frames.binarySearchBy(at) { it.at }
    val insertion = if (index >= 0) index else -index - 1
    var i = if (delta < 0) insertion - 1 else if (index >= 0) index + 1 else insertion
    while (i in frames.indices) {
        if (frames[i].values.isNotEmpty()) return frames[i]
        i += delta
    }
    return null
}

// Upstream daily stress plots treat zero and out-of-range values as missing, not a stress reading.
fun stressValue(raw: Int): Double? = raw.takeIf { it in 1..100 }?.toDouble()

fun workoutElapsed(ms: Long): String {
    val seconds = ms / 1000
    return if (seconds >= 3600) "%d:%02d:%02d".format(seconds / 3600, seconds / 60 % 60, seconds % 60)
    else "%d:%02d".format(seconds / 60, seconds % 60)
}
