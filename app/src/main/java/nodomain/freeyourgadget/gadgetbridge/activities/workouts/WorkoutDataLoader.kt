// SPDX-License-Identifier: AGPL-3.0-or-later
package nodomain.freeyourgadget.gadgetbridge.activities.workouts

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import nodomain.freeyourgadget.gadgetbridge.activities.charts.IntervalChartUtils
import nodomain.freeyourgadget.gadgetbridge.activities.workouts.charts.DefaultWorkoutCharts
import nodomain.freeyourgadget.gadgetbridge.entities.BaseActivitySummary
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice
import nodomain.freeyourgadget.gadgetbridge.model.ActivityKind
import nodomain.freeyourgadget.gadgetbridge.model.ActivitySummaryData
import nodomain.freeyourgadget.gadgetbridge.model.ActivityTrack
import nodomain.freeyourgadget.gadgetbridge.model.workout.Workout
import nodomain.freeyourgadget.gadgetbridge.util.elevation.ElevationTiles
import org.slf4j.LoggerFactory
import kotlin.coroutines.coroutineContext

internal data class LoadedWorkout(
    val workout: Workout,
    val track: ActivityTrack? = null,
    val parseError: Exception? = null,
    val trackError: Boolean = false,
    val trackTooLarge: Boolean = false,
)

/** Reuse the device parser and the standard track-derived charts for both detail screens. */
internal suspend fun loadRecordedWorkout(
    context: Context,
    device: GBDevice,
    summary: BaseActivitySummary,
    includeRoute: Boolean = false,
    maxTrackPoints: Int = Int.MAX_VALUE,
): LoadedWorkout {
    val coordinator = device.deviceCoordinator
    var parseError: Exception? = null
    val parsed = try {
        coordinator.getActivitySummaryParser(device, context).parseWorkout(summary, true, true)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        parseError = e
        Workout(summary, ActivitySummaryData.fromJson(summary.summaryData))
    }

    coroutineContext.ensureActive()
    if (parsed.charts.isNotEmpty() && !(includeRoute && (parsed.data.hasGps() || parsed.summary.gpxTrack != null))) {
        return LoadedWorkout(parsed, parseError = parseError)
    }
    return try {
        val track = coordinator.getActivityTrackProvider(device, context)?.getActivityTrack(parsed.summary)
            ?: return LoadedWorkout(parsed, parseError = parseError)
        if (track.segments.sumOf { it.size.toLong() } > maxTrackPoints) {
            return LoadedWorkout(parsed, parseError = parseError, trackTooLarge = true)
        }
        coroutineContext.ensureActive()
        val points = track.allPoints
        if (parsed.charts.isNotEmpty() || points.isEmpty()) return LoadedWorkout(parsed, track, parseError)

        val activity = ActivityKind.fromCode(parsed.summary.activityKind)
        if (ElevationTiles.correct(context, device, activity, points)) {
            ElevationTiles.applyToSummary(parsed.data, points)
        }
        val intervals = IntervalChartUtils.deriveIntervals(track.segments, track.segmentInfos)
        IntervalChartUtils.addToSummaryData(context, parsed.data, intervals)
        val charts = DefaultWorkoutCharts.buildDefaultCharts(context, points, activity, parsed.data, device)
        LoadedWorkout(parsed.copy(charts = charts, intervals = intervals), track, parseError)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        LoggerFactory.getLogger(LoadedWorkout::class.java).error("Failed to load recorded workout track", e)
        LoadedWorkout(parsed, parseError = parseError, trackError = true)
    }
}
