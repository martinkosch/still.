// SPDX-License-Identifier: AGPL-3.0-or-later
package org.still.companion

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class RecordedDataTest {
    @Test fun fitKeepsWholeDatesAndDoesNotFillAnInteriorGap() {
        val zone = ZoneId.of("Europe/Berlin")
        val date = LocalDate.of(2026, 10, 24)
        val full = periodRange(date, Period.MONTH, zone)
        val first = Point(dayRange(date, zone).from, 60.0)
        val last = Point(dayRange(date.plusDays(2), zone).from, 59.0)
        val fit = recordedPlotRange(plotBuckets(listOf(first, last), zone, PLOT_DAY_MS), full, wholeBins = true)
        val axis = TimelineAxis(fit, zone)
        assertEquals(3, axis.days)
        assertEquals(listOf(listOf(first), listOf(last)), calendarSegments(listOf(first, last), axis))
        assertEquals(full, recordedPlotRange(emptyList(), full, wholeBins = true))
    }

    @Test fun stepBinsPreserveRecordedZerosAndExcludeConflictsAndOffWristSamples() {
        val range = Range(0, 4 * 3_600_000L)
        val records = listOf(ActivityRecord(0, null, 2), ActivityRecord(0, null, 3), ActivityRecord(1, null, 0),
            ActivityRecord(STEP_HOUR_MS, null, 9, offWrist = true), ActivityRecord(2 * STEP_HOUR_MS, null, 20))
        val day = activityDay(records, range, withStepSamples = true)
        val bins = plotBuckets(day.stepSamples, ZoneId.of("UTC"), STEP_HOUR_MS)
        assertEquals(listOf(0L, 2 * STEP_HOUR_MS), bins.map { it.range.from })
        assertEquals(listOf(0.0, 20.0), bins.map { it.total })
        assertEquals(20.0, stepRunningTotal(bins, range).last().value, 0.0)
        assertEquals(20.0, day.readings.getValue(Metric.STEPS).value!!, 0.0)
    }

    @Test fun stepHistoryRetainsRecordedDetailAndCombinesWholeIntervals() {
        val zone = ZoneId.of("Europe/Berlin")
        val day = dayRange(LocalDate.of(2026, 3, 29), zone)
        val start = day.from + 8 * STEP_HOUR_MS
        val records = listOf(ActivityRecord(start, null, 2), ActivityRecord(start + 10 * STEP_MINUTE_MS, null, 0),
            ActivityRecord(start + 40 * STEP_MINUTE_MS, null, 5), ActivityRecord(start + 2 * STEP_HOUR_MS, null, 3))
        val recorded = mutableListOf<PlotBucket>()
        val totals = activityTrends(records, day, zone, plotSteps = {
            recorded.addAll(plotBuckets(it, zone, STEP_MINUTE_MS))
        }).getValue(Metric.STEPS)
        val fine = stepPlotBuckets(recorded, zone, stepResolution(recorded))
        val coarse = stepPlotBuckets(recorded, zone, STEP_HOUR_MS)
        assertEquals(10 * STEP_MINUTE_MS, stepResolution(recorded))
        assertEquals(listOf(2.0, 0.0, 5.0, 3.0), fine.map { it.total })
        assertEquals(listOf(7.0, 3.0), coarse.map { it.total })
        assertEquals(listOf(start, start + 2 * STEP_HOUR_MS), coarse.map { it.range.from })
        assertEquals(totals.single().value, stepRunningTotal(fine, day).last().value, 0.0)
    }

    @Test fun phoneBatchesRequireCompleteConfirmedOffWristCoverage() {
        val minute = STEP_MINUTE_MS
        val records = listOf(
            ActivityRecord(0, null, 0),
            ActivityRecord(minute, null, null, offWrist = true),
            ActivityRecord(2 * minute, null, null, offWrist = true),
            ActivityRecord(3 * minute, null, null, offWrist = true),
            ActivityRecord(3 * minute, 70, 5),
            ActivityRecord(5 * minute, null, null, offWrist = true),
            ActivityRecord(6 * minute, null, null, offWrist = true),
            ActivityRecord(6 * minute + 1, 68, 0),
        )
        val periods = confirmedOffWristPeriods(records, Range(0, 7 * minute))
        assertEquals(listOf(Range(minute, 3 * minute), Range(5 * minute, 6 * minute)), periods)
        assertTrue(phoneStepsFitOffWrist(Range(minute, 3 * minute), periods))
        assertFalse(phoneStepsFitOffWrist(Range(0, 2 * minute), periods))
        assertFalse(phoneStepsFitOffWrist(Range(2 * minute, 5 * minute), periods))
        assertFalse(phoneStepsFitOffWrist(Range(4 * minute, 5 * minute), periods))
        assertFalse(phoneStepsFitOffWrist(Range(minute, 2 * minute), emptyList()))
    }

    @Test fun combinedStepsKeepWatchZerosAndThePhoneShareInDayAndHistoryPlots() {
        val zone = ZoneId.of("UTC")
        val minute = STEP_MINUTE_MS
        val day = dayRange(LocalDate.of(2026, 12, 8), zone)
        val window = Range(day.from + minute, day.from + 3 * minute)
        val phone = listOf(PlotBucket(window, window.from, window.until - 1, 1, 12.0, fallbackSteps = 12.0))
        val watch = listOf(Point(day.from, 0.0), Point(day.from + 5 * minute, 20.0))
        val daily = Trend(Metric.STEPS, day, watch, Availability.AVAILABLE)
        val merged = daily.withPhoneStepFallback(phone, zone, null)
        assertEquals(listOf(0.0, 12.0, 20.0), merged.plot.map { it.total })
        assertEquals(window, merged.plot[1].range)
        assertEquals(32.0, stepRunningTotal(merged.plot, day).last().value, 0.0)
        val history = daily.copy(readings = listOf(Point(day.from, 20.0)), plot = plotBuckets(watch, zone, minute))
            .withPhoneStepFallback(phone, zone, Period.WEEK)
        assertEquals(listOf(Point(day.from, 32.0)), history.readings)
        val bar = stepPlotBuckets(history.plot, zone, PLOT_DAY_MS).single()
        assertEquals(12.0, bar.fallbackSteps, 0.0)
        assertEquals(32.0, bar.total, 0.0)
        assertSame(daily, daily.withPhoneStepFallback(emptyList(), zone, null))
        val failed = daily.copy(availability = Availability.ERROR)
        assertSame(failed, failed.withPhoneStepFallback(phone, zone, null))
    }

    @Test fun nonNegativeScalesKeepLowValuesAndSignedScalesKeepTheirNegativeRange() {
        assertEquals(0.0, plotTicks(-0.2, 1.0, nonNegative = true).last(), 0.0)
        assertEquals(0.0, plotTicks(-1.0, 0.0, wholeNumbers = true, nonNegative = true).last(), 0.0)
        assertTrue(plotTicks(-0.2, 1.0).last() < 0)
    }

    @Test fun phoneStepBarsUseBatchEndsAndKeepTimedCountsOnPartialDays() {
        val zone = ZoneId.of("UTC")
        val day = dayRange(LocalDate.of(2026, 12, 1), zone)
        val daily = plotBuckets(listOf(Point(day.from, 28.0)), zone, PLOT_DAY_MS).single()
        val resumed = day.from + 2 * STEP_HOUR_MS + 12 * STEP_MINUTE_MS - 1
        val batches = listOf(
            Point(day.from + 9 * STEP_MINUTE_MS - 1, 3.0),
            Point(resumed, 10.0),
            Point(resumed + STEP_MINUTE_MS, 4.0),
        )
        val minutes = phoneStepDay(daily, batches, zone, STEP_MINUTE_MS)
        assertEquals(batches.map { it.at }, minutes.map { it.lastAt })
        assertEquals(STEP_MINUTE_MS, stepResolution(minutes))
        val hours = stepPlotBuckets(minutes, zone, STEP_HOUR_MS)
        assertEquals(listOf(day.from, day.from + 2 * STEP_HOUR_MS), hours.map { it.range.from })
        assertTrue(hours.all { it.range.until - it.range.from == STEP_HOUR_MS })
        assertEquals(listOf(3.0, 14.0), hours.map { it.total })
        assertEquals(17.0, stepRunningTotal(minutes, day).last().value, 0.0)
        assertEquals(listOf(daily), phoneStepDay(daily, emptyList(), zone, STEP_MINUTE_MS))
        assertEquals(listOf(daily), phoneStepDay(daily, listOf(Point(resumed, 29.0)), zone, STEP_MINUTE_MS))
    }

    @Test fun stepRunningTotalStaysFlatDuringGapsAndStopsAtElapsedTime() {
        val hour = STEP_HOUR_MS
        val bins = plotBuckets(listOf(Point(hour, 5.0), Point(3 * hour, 10.0)), ZoneId.of("UTC"), hour)
        val elapsed = Range(0, 3 * hour + hour / 2)
        assertEquals(listOf(Point(0, 0.0), Point(hour, 0.0), Point(2 * hour, 5.0),
            Point(3 * hour, 5.0), Point(elapsed.until, 15.0)), stepRunningTotal(bins, elapsed))
        assertEquals(listOf(Point(4 * hour, 15.0), Point(5 * hour, 15.0)),
            stepRunningTotal(bins, Range(0, 5 * hour)).takeLast(2))
        assertTrue(stepRunningTotal(emptyList(), elapsed).isEmpty())
    }

    @Test fun finerPlotsKeepOriginalSamplesAndCoarseMeansUseObservationCounts() {
        val zone = ZoneId.of("Europe/Berlin")
        val day = dayRange(LocalDate.of(2026, 10, 25), zone)
        val points = listOf(Point(day.from + 1_000, 60.0), Point(day.from + 2_000, 80.0), Point(day.from + STEP_MINUTE_MS, 100.0))
        val minute = plotBuckets(points, zone, STEP_MINUTE_MS, sampled = true)
        assertEquals(listOf(2, 1), minute.map { it.count })
        assertEquals(points.last().at, minute.last().center)
        assertEquals(80.0, plotMarks(minute, TimelineAxis(day), columns = 1).single().value, 0.0)
        val zoomed = TimelineAxis(Range(day.from, day.from + 2 * STEP_MINUTE_MS))
        assertEquals(listOf(70.0, 100.0), plotMarks(minute, zoomed, columns = 100).map { it.value })
        assertSame(minute.last(), selectPlotBucket(minute, points.last().at, snap = true))
        assertEquals(minute.takeLast(1), visiblePlotBuckets(minute, Range(day.from + 50_000, day.from + 70_000)))
        assertEquals(day, plotBuckets(points, zone, PLOT_DAY_MS).single().range)
        assertEquals(listOf(100.0, 75.0, 50.0, 25.0, 0.0), plotTicks(0.0, 100.0, true))
    }

    @Test fun missingSamplesStillBreakTheLineInsideAnHourlyBin() {
        val zone = ZoneId.of("UTC")
        val range = Range(0, STEP_HOUR_MS)
        val points = listOf(Point(0, 70.0), Point(STEP_MINUTE_MS, 90.0), Point(30 * STEP_MINUTE_MS, 60.0))
        val buckets = plotBuckets(points, zone, STEP_HOUR_MS, sampled = true)
        assertEquals(listOf(80.0, 60.0), buckets.map { it.mean })
        assertEquals(listOf(false, false), plotMarks(buckets, TimelineAxis(range), 100).map { it.connected })
        assertNull(selectPlotBucket(buckets, 15 * STEP_MINUTE_MS, snap = true))
        assertTrue(visiblePlotBuckets(buckets, Range(10 * STEP_MINUTE_MS, 20 * STEP_MINUTE_MS)).isEmpty())
    }

    @Test fun zoomedLineKeepsBothEdgeReadingsAndLeavesLongGapsBlank() {
        val crop = Range(4 * STEP_MINUTE_MS, 6 * STEP_MINUTE_MS)
        val axis = TimelineAxis(crop)
        val samples = listOf(Point(0, 60.0), Point(10 * STEP_MINUTE_MS, 90.0)).map(Point::asPlotBucket)
        assertTrue(visiblePlotBuckets(samples, crop).isEmpty())
        val drawing = visiblePlotBuckets(samples, crop, includeNeighbors = true)
        val regular = plotMarks(drawing, axis, columns = 1, gapMs = 16 * STEP_MINUTE_MS)
        assertEquals(listOf(60.0, 90.0), regular.map { it.value })
        assertEquals(listOf(false, true), regular.map { it.connected })
        assertEquals(listOf(false, false), plotMarks(drawing, axis, columns = 1).map { it.connected })
        assertEquals(10 * STEP_MINUTE_MS, linePlotResolution(drawing))
        val workout = listOf(Point(0, 80.0), Point(5_000, 83.0)).map(Point::asPlotBucket)
        assertEquals(5_000L, linePlotResolution(workout))
    }

    @Test fun gapsInTheSameScreenColumnKeepBothRecordedRuns() {
        val axis = TimelineAxis(Range(0, STEP_HOUR_MS))
        val samples = listOf(Point(0, 70.0), Point(2 * STEP_MINUTE_MS, 72.0), Point(32 * STEP_MINUTE_MS, 90.0))
            .map(Point::asPlotBucket)
        val marks = plotMarks(samples, axis, columns = 1)
        assertEquals(listOf(71.0, 90.0), marks.map { it.value })
        assertEquals(listOf(false, false), marks.map { it.connected })
    }

    @Test fun zoomedWorkoutClipsDrawnSegmentsWithoutCrossingPauses() {
        val points = listOf(Point(1_000, 80.0), Point(6_000, 90.0))
        val axis = TimelineAxis(Range(2_000, 4_000))
        val (samples, breaks) = workoutSamples(points + Point(3_000, Double.NaN), Range(0, 7_000), emptyList())
        val visible = visiblePlotBuckets(samples, axis.range, includeNeighbors = true)
        val connected = plotMarks(visible, axis, columns = 200)
        assertEquals(listOf(1_000L, 6_000L), connected.map { it.at })
        assertEquals(listOf(false, true), connected.map { it.connected })
        assertEquals(listOf(false, false), plotMarks(visible, axis, columns = 200, breaks = breaks).map { it.connected })
    }

    @Test fun repeatingSlowMeasurementsUseLinesAndKeepLongGaps() {
        val axis = TimelineAxis(Range(0, 180 * STEP_MINUTE_MS))
        val pulse = listOf(0, 10, 20, 30, 40, 100).map { Point(it * STEP_MINUTE_MS, 70.0).asPlotBucket() }
        val stress = listOf(0, 30, 60, 90, 150).map { Point(it * STEP_MINUTE_MS, 35.0).asPlotBucket() }
        assertEquals(listOf(false, true, true, true, true, false),
            plotMarks(pulse, axis, 100, plotConnectionGap(Metric.HEART, pulse)).map { it.connected })
        assertEquals(listOf(false, true, true, true, false),
            plotMarks(stress, axis, 100, plotConnectionGap(Metric.STRESS, stress)).map { it.connected })
        assertEquals(PLOT_GAP_MS, plotConnectionGap(Metric.OXYGEN, stress))
    }

    @Test fun layoutMigrationKeepsASingleCustomizedOrderAndVisibility() {
        val day = DashboardLayout.decode("HEART,STEPS,SLEEP", "SLEEP", showNight = false)
        val history = DashboardLayout.decode("STEPS,RESTING,HEART", "RESTING")
        val combined = DashboardLayout.migrate(day, history)
        assertEquals(day.order, combined.order)
        assertEquals(setOf(Metric.SLEEP, Metric.RESTING), combined.hidden)
        assertFalse(combined.showNight)
        assertEquals(history.order, DashboardLayout.migrate(DashboardLayout.decode(), history).order)
    }

    @Test fun newlyAvailableNotificationMetricsRespectTheDefaultBatteryPosition() {
        assertEquals(NotificationMetric.BATTERY, NotificationLayout.decode().order.last())
        assertEquals(NotificationMetric.BATTERY, NotificationLayout.decode("STEPS,BATTERY").order.last())
        assertEquals(NotificationMetric.BATTERY, NotificationLayout.decode("BATTERY,STEPS").order.first())
    }

    @Test fun phoneCounterStartsAtABaselineAndNeverAssignsStepsAcrossMidnightOrReset() {
        val day = LocalDate.of(2026, 12, 6)
        val initial = PhoneStepObservation(day, 5000, 100)
        assertNull(phoneStepDelta(null, initial))
        assertEquals(15L, phoneStepDelta(initial, initial.copy(counter = 5015, elapsedNanos = 200)))
        assertNull(phoneStepDelta(initial, PhoneStepObservation(day.plusDays(1), 5015, 200)))
        assertNull(phoneStepDelta(initial, initial.copy(counter = 2, elapsedNanos = 200)))
        assertNull(phoneStepDelta(initial, initial.copy(counter = 5015, elapsedNanos = 90)))
    }

    @Test fun notificationOrdersRecordedMetricsAndKeepsPhoneAndWatchStepsSeparate() {
        val layout = NotificationLayout.decode("BATTERY,PHONE_STEPS,STRESS,STEPS,SLEEP", "SLEEP")
        val values = notificationValues(NotificationDaily(steps = 5230, sleepMinutes = 450, latestBpm = 64, latestBpmAt = 1000),
            83, java.util.Locale.US, phoneSteps = 700, now = 2000)
        val expanded = layout.values(values)
        assertEquals(listOf(NotificationMetric.BATTERY, NotificationMetric.PHONE_STEPS, NotificationMetric.STEPS,
            NotificationMetric.PULSE), expanded.map { it.metric })
        assertEquals(listOf("700", "5,230", "64"), collapsedNotificationValues(expanded).map { it.value })
    }

    @Test fun notificationDefaultsFavorDailyMetricsAndRecentPulseExpires() {
        val daily = NotificationDaily(steps = 3_000, sleepMinutes = 450, intensityMinutes = 23,
            latestBpm = 72, latestBpmAt = 1000)
        val values = notificationValues(daily, 70, java.util.Locale.US, now = 2000)
        val default = NotificationLayout.decode().values(values)
        assertEquals(listOf(NotificationMetric.STEPS, NotificationMetric.SLEEP, NotificationMetric.INTENSITY),
            collapsedNotificationValues(default).map { it.metric })
        assertTrue(NotificationLayout.decode().withVisibility(NotificationMetric.PULSE, true).values(values)
            .any { it.metric == NotificationMetric.PULSE })
        assertNull(daily.freshPulse(1000 + 15 * STEP_MINUTE_MS))
        assertNull(daily.freshPulse(999))
    }

    @Test fun dailyStepGuideUsesDailyBarsAndSleepGuideUsesReviewedAge() {
        val date = LocalDate.of(2026, 12, 6)
        val guides = PlotGuides(ReferenceProfile(date.minusYears(62)), stepGoal = 8000)
        assertNull(guides.forMetric(Metric.STEPS, date, calendar = false))
        assertEquals(8000.0, requireNotNull(guides.forMetric(Metric.PHONE_STEPS, date, calendar = true)).low, 0.0)
        val sleep = requireNotNull(guides.forMetric(Metric.SLEEP, date, calendar = true))
        assertEquals(420.0, sleep.low, 0.0)
        assertEquals(540.0, sleep.high, 0.0)
        assertNull(PlotGuides(ReferenceProfile(), 8000).forMetric(Metric.SLEEP, date, calendar = true))
    }

    @Test fun phoneTimestampsKeepTheUncertaintyOfBatchedCounts() {
        val day = LocalDate.of(2026, 12, 6)
        val previous = PhoneStepObservation(day, 100, 1_000_000_000, 30_000)
        val current = PhoneStepObservation(day, 105, 121_000_000_000, 150_000)
        assertEquals(Range(120_000, 180_000), phoneStepWindow(previous, current, 1))
        assertEquals(Range(0, 180_000), phoneStepWindow(previous, current, 5))
        assertNull(phoneStepWindow(previous, current.copy(at = 180_000), 5))
    }

    @Test fun pinchAnchorsTheTimeUnderTheGestureAndBoundsTheViewport() {
        val axis = TimelineAxis(Range(0, 1_000_000))
        val zoom = PlotWindow().transform(focus = .4, pan = 0.0, scale = 2.0, minimum = .1)
        val crop = axis.crop(zoom)
        assertEquals(Range(200_000, 700_000), crop)
        assertEquals(400_000L, TimelineAxis(crop).atFraction(.4))
        val panned = zoom.transform(focus = .4, pan = -2.0, scale = 1.0, minimum = .1)
        assertEquals(Range(500_000, 1_000_000), axis.crop(panned))
    }

    @Test fun batteryStaysOutOfTheCollapsedNotificationEvenWithOnlyOneMetric() {
        val values = notificationValues(NotificationDaily(steps = 5230), 83, java.util.Locale.US)
        assertEquals(listOf(NotificationMetric.STEPS, NotificationMetric.BATTERY), values.map { it.metric })
        assertEquals(listOf(NotificationMetric.STEPS), collapsedNotificationValues(values).map { it.metric })
    }
}
