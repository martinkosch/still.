// SPDX-License-Identifier: AGPL-3.0-or-later
package org.still.companion

const val WORKOUT_PAGE_SIZE = 50
internal const val MAX_WORKOUT_POINTS = 200_000
internal const val WORKOUT_SNAP_MS = 15_000L

data class WorkoutRecord(val id: Long, val title: String, val start: Long, val end: Long) {
    init { require(start >= 0 && end > start && end < Long.MAX_VALUE) }
    val elapsedMs get() = end - start
    val elapsedRange get() = Range(0, elapsedMs + 1)
}

data class WorkoutPage(val records: List<WorkoutRecord>, val more: Boolean, val availability: Availability, val skipped: Int = 0)
data class WorkoutStat(val label: String, val value: String, val progress: Float? = null)
data class WorkoutTableRow(val cells: List<String>, val header: Boolean)
data class WorkoutGroup(
    val title: String,
    val stats: List<WorkoutStat> = emptyList(),
    val table: List<WorkoutTableRow> = emptyList(),
) {
    val hasContent get() = stats.isNotEmpty() || table.isNotEmpty()
}

data class WorkoutInterval(val at: Long, val title: String)
data class WorkoutRoutePoint(val latitude: Double, val longitude: Double)
data class WorkoutPlot(
    val id: String,
    val title: String,
    val unit: String,
    val range: Range,
    val samples: List<PlotBucket>,
    val ticks: List<Double>,
    val gapMs: Long,
    val dots: Boolean,
    val recovery: Boolean,
    val stats: List<WorkoutStat>,
    val format: (Double) -> String,
    val breaks: List<Long>,
)

data class WorkoutDetail(
    val record: WorkoutRecord,
    val activityIcon: Int,
    val overview: List<WorkoutGroup>,
    val laps: List<WorkoutGroup>,
    val details: List<WorkoutGroup>,
    val charts: List<WorkoutPlot>,
    val chartStatus: Availability,
    val zones: WorkoutGroup? = null,
    val intervals: List<WorkoutInterval> = emptyList(),
    val route: List<WorkoutRoutePoint> = emptyList(),
    val photoPath: String? = null,
)

internal fun validWorkoutVo2(value: Double): Boolean = value in 1.0..100.0

/** Leave conflicting readings and explicit track interruptions visible as gaps. */
internal fun workoutSamples(points: List<Point>, range: Range, interruptions: List<Long>): Pair<List<PlotBucket>, List<Long>> {
    val breaks = interruptions.toMutableSet()
    val buckets = points.filter { it.at in range }.groupBy { it.at }.values.mapNotNull { readings ->
        val first = readings.first()
        if (first.value.isFinite() && readings.all { it.value == first.value }) {
            first.asPlotBucket()
        } else {
            breaks.add(first.at)
            null
        }
    }.sortedBy { it.firstAt }
    return buckets to breaks.sorted()
}

// Upstream daily stress plots treat zero and out-of-range values as missing, not a stress reading.
fun stressValue(raw: Int): Double? = raw.takeIf { it in 1..100 }?.toDouble()

fun workoutElapsed(ms: Long): String {
    val seconds = ms / 1000
    return if (seconds >= 3600) "%d:%02d:%02d".format(seconds / 3600, seconds / 60 % 60, seconds % 60)
    else "%d:%02d".format(seconds / 60, seconds % 60)
}
