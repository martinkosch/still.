// SPDX-License-Identifier: AGPL-3.0-or-later
package org.still.companion

import android.content.Context
import nodomain.freeyourgadget.gadgetbridge.R
import nodomain.freeyourgadget.gadgetbridge.activities.charts.HeartRateZoneChartUtils
import nodomain.freeyourgadget.gadgetbridge.activities.charts.IntervalChartUtils
import nodomain.freeyourgadget.gadgetbridge.activities.charts.spec.ChartPoint
import nodomain.freeyourgadget.gadgetbridge.activities.workouts.LoadedWorkout
import nodomain.freeyourgadget.gadgetbridge.activities.workouts.WorkoutTabChartsFragment
import nodomain.freeyourgadget.gadgetbridge.activities.workouts.WorkoutValueFormatter
import nodomain.freeyourgadget.gadgetbridge.activities.workouts.entries.ActivitySummaryEntry
import nodomain.freeyourgadget.gadgetbridge.activities.workouts.entries.ActivitySummaryGroup
import nodomain.freeyourgadget.gadgetbridge.activities.workouts.entries.ActivitySummaryProgressEntry
import nodomain.freeyourgadget.gadgetbridge.activities.workouts.entries.ActivitySummarySimpleEntry
import nodomain.freeyourgadget.gadgetbridge.activities.workouts.entries.ActivitySummaryTableRowEntry
import nodomain.freeyourgadget.gadgetbridge.model.ActivityKind
import nodomain.freeyourgadget.gadgetbridge.model.ActivitySummaryEntries.*
import nodomain.freeyourgadget.gadgetbridge.model.heartratezones.DefaultHeartRateZones
import nodomain.freeyourgadget.gadgetbridge.model.heartratezones.HeartRateZonesResolver
import nodomain.freeyourgadget.gadgetbridge.model.workout.WorkoutChart
import nodomain.freeyourgadget.gadgetbridge.util.FileUtils
import org.apache.commons.lang3.tuple.Pair as SummaryEntryPair
import java.io.File
import java.text.NumberFormat
import kotlin.math.roundToLong

internal fun presentWorkout(
    context: Context,
    loaded: LoadedWorkout,
    record: WorkoutRecord,
    fallbackHeart: List<Point>,
): WorkoutDetail {
    val workout = loaded.workout
    val kind = ActivityKind.fromCode(workout.summary.activityKind)
    val formatter = WorkoutValueFormatter(kind)
    val groups = ActivitySummaryGroup.buildGroupedList(workout.data)
    val lapGroups = setOf(GROUP_LAPS, GROUP_INTERVALS)

    fun label(key: String) = if (key == GROUP_SPEED &&
        (ActivityKind.isPaceActivity(kind) || ActivityKind.isSwimActivity(kind) || ActivityKind.isRowingActivity(kind))
    ) context.getString(R.string.Pace) else formatter.getStringResourceByName(key)
    fun group(key: String, entries: List<SummaryEntryPair<String, ActivitySummaryEntry>>) = WorkoutGroup(
        label(key),
        entries.mapNotNull { (name, entry) -> workoutStat(label(name), entry, formatter) },
        entries.mapNotNull { (_, entry) ->
            (entry as? ActivitySummaryTableRowEntry)?.let { row ->
                WorkoutTableRow(row.columns.map { it.format(formatter) }, row.isHeader)
            }
        },
    )

    val overview = listOf(GROUP_ACTIVITY, SETS).map { group(it, groups[it].orEmpty()) }.filter { it.hasContent }
    val laps = groups.filterKeys { it in lapGroups }.map { (key, entries) -> group(key, entries) }.filter { it.hasContent }
    val details = groups.filterKeys { it !in lapGroups && it !in setOf(GROUP_ACTIVITY, SETS, GROUP_HEART_RATE_ZONES) }
        .map { (key, entries) -> group(key, entries) }.filter { it.hasContent }
    val zoneLabel = context.getString(R.string.workout_time_in_zones)
    val heartChart = workout.charts.firstOrNull { it.group == GROUP_HEART_RATE }
    val zones = heartChart?.zoneThresholds
    val zoneSeconds = heartChart?.secondsInZone
    val reportedZones = groups[GROUP_HEART_RATE_ZONES].orEmpty().mapNotNull { (key, entry) ->
        val index = WorkoutTabChartsFragment.ZONE_INDEX[key]
        val name = label(key)
        val zoneName = if (index != null && zones is DefaultHeartRateZones && zones.isReportedByDevice)
            HeartRateZoneChartUtils.formatZoneLabel(context, name, index, zones) else name
        workoutStat(zoneName, entry, formatter)
    }
    val zoneStats = if (reportedZones.isEmpty() && zones != null && zoneSeconds != null && zoneSeconds.size >= 6) {
        val total = (1..5).sumOf { zoneSeconds[it] }
        if (total > 0) (1..5).map { index ->
            val name = HeartRateZonesResolver.labelForZone(context, index)
            WorkoutStat(HeartRateZoneChartUtils.formatZoneLabel(context, name, index, zones),
                workoutElapsed(zoneSeconds[index] * 1000L), zoneSeconds[index].toFloat() / total)
        } else emptyList()
    } else reportedZones

    val intervals = if (IntervalChartUtils.hasIntervalPhases(workout.intervals)) workout.intervals.map {
        WorkoutInterval(it.startSeconds * 1000L, IntervalChartUtils.labelForType(context, it.type))
    } else emptyList()
    val breaks = if (workout.intervals.isNotEmpty()) workout.intervals.drop(1).map { it.startSeconds * 1000L } else emptyList()
    val rawCharts = if (heartChart == null && fallbackHeart.isNotEmpty()) workout.charts + WorkoutChart(
        "heart_rate", context.getString(R.string.heart_rate), GROUP_HEART_RATE,
        WorkoutChart.Series(fallbackHeart.map { ChartPoint((it.at - record.start) / 1000.0, it.value) }, 0),
        unitString = WorkoutValueFormatter.getUnitString(context, UNIT_BPM),
    ) else workout.charts
    val charts = rawCharts.mapNotNull { chart ->
        val statKeys = WorkoutTabChartsFragment.CHART_STAT_KEYS[chart.group].orEmpty()
        val stats = groups[chart.group].orEmpty().filter { (key, _) -> key in statKeys }
            .mapNotNull { (key, entry) -> workoutStat(label(key), entry, formatter) }
        workoutPlot(chart, record.elapsedRange, breaks, stats)
    }
    val route = loaded.track?.allPoints.orEmpty().mapNotNull { point ->
        val location = point.location ?: return@mapNotNull null
        if (location.latitude !in -90.0..90.0 || location.longitude !in -180.0..180.0 ||
            location.latitude == 0.0 && location.longitude == 0.0) return@mapNotNull null
        WorkoutRoutePoint(location.latitude, location.longitude)
    }
    val photoPath = workout.summary.headerPhoto?.let { FileUtils.tryFixPath(File(it)) }?.takeIf(File::canRead)?.path
    return WorkoutDetail(
        record, kind.icon, overview, laps, details, charts,
        chartStatus = when {
            charts.isNotEmpty() -> Availability.AVAILABLE
            loaded.trackTooLarge -> Availability.UNVERIFIED
            loaded.parseError != null || loaded.trackError -> Availability.ERROR
            else -> Availability.MISSING
        },
        zones = WorkoutGroup(zoneLabel, zoneStats).takeIf { it.hasContent },
        intervals = intervals,
        route = route,
        photoPath = photoPath,
    )
}

private fun workoutStat(label: String, entry: ActivitySummaryEntry, formatter: WorkoutValueFormatter): WorkoutStat? {
    val value = (entry as? ActivitySummarySimpleEntry)?.value ?: return null
    return WorkoutStat(label, formatter.formatTileValue(value, entry.unit),
        (entry as? ActivitySummaryProgressEntry)?.progress?.coerceIn(0, 100)?.let { it / 100f })
}

private val nonNegativeWorkoutGroups = setOf(
    GROUP_PACE, GROUP_SPEED, GROUP_CADENCE, GROUP_POWER, GROUP_HEART_RATE, GROUP_RECOVERY_HEART_RATE,
    GROUP_RESPIRATORY_RATE, GROUP_DISTANCE, GROUP_STEPS, GROUP_STROKES, GROUP_THROWS, GROUP_JUMPS,
    GROUP_RUNNING_FORM, GROUP_TRAINING_EFFECT,
)

private fun workoutPlot(chart: WorkoutChart, elapsed: Range, breaks: List<Long>, stats: List<WorkoutStat>): WorkoutPlot? {
    val recovery = chart.group == GROUP_RECOVERY_HEART_RATE
    // Diving depth is displayed below the surface, while gas load and toxicity are percentages.
    val nonNegative = chart.group in nonNegativeWorkoutGroups ||
        chart.id == "chart_cns_toxicity" || chart.id == "chart_n2_load"
    val points = chart.series.points.mapNotNull { sample ->
        val ms = sample.x * 1000.0
        if (!ms.isFinite() || ms < 0 || ms >= Long.MAX_VALUE.toDouble()) return@mapNotNull null
        if (nonNegative && sample.y < 0) return@mapNotNull null
        Point(ms.roundToLong(), sample.y)
    }
    if (points.isEmpty()) return null
    val range = if (recovery) Range(0, points.maxOf { it.at } + 1) else elapsed
    val (samples, interruptions) = workoutSamples(points, range, if (recovery) emptyList() else breaks)
    if (samples.isEmpty()) return null
    val minimum = samples.minOf { it.mean }
    val maximum = samples.maxOf { it.mean }
    val pulse = chart.group == GROUP_HEART_RATE || recovery
    val wholeNumbers = pulse || chart.group == GROUP_CADENCE || chart.group == GROUP_POWER
    val pad = ((maximum - minimum) * .1).coerceAtLeast(if (wholeNumbers) 1.0 else .1)
    val low = chart.minimum?.takeIf(Double::isFinite)?.let { minOf(it, minimum) } ?: (minimum - pad)
    val high = chart.maximum?.takeIf(Double::isFinite)?.let { maxOf(it, maximum) } ?: (maximum + pad)
    val numbers = NumberFormat.getNumberInstance().apply { maximumFractionDigits = 2 }
    val gap = chart.series.maxGap?.takeIf { it.isFinite() && it > 0 }?.let { (it * 1000).roundToLong() }
        ?: if (pulse && !recovery) plotConnectionGap(Metric.HEART, samples) else Long.MAX_VALUE
    return WorkoutPlot(chart.id, chart.title, chart.unitString.orEmpty(), range, samples, plotTicks(low, high, wholeNumbers, nonNegative),
        gap,
        chart.series.dots, recovery, stats, chart.labeler ?: numbers::format, interruptions)
}
