// SPDX-License-Identifier: AGPL-3.0-or-later
package org.still.companion

import java.time.Instant
import java.time.ZoneId

internal const val WATCH_AND_PHONE_STEPS_SOURCE = "Watch steps with phone fallback"

/** Coalesce only minutes with an explicit, unambiguous off-wrist record. */
internal fun confirmedOffWristPeriods(records: List<ActivityRecord>, range: Range): List<Range> {
    if (records.none(ActivityRecord::offWrist)) return emptyList()
    val minutes = records.filter { it.at in range }.groupBy(ActivityRecord::at)
    val times = minutes.keys.sorted()
    val periods = mutableListOf<Range>()
    for ((index, at) in times.withIndex()) {
        val end = at + STEP_MINUTE_MS
        if (end > range.until || minutes.getValue(at).any { !it.offWrist }) continue
        // A shifted or conflicting watch interval makes the overlapping minute ambiguous.
        if (times.getOrNull(index - 1)?.let { it + STEP_MINUTE_MS > at } == true ||
            times.getOrNull(index + 1)?.let { it < end } == true) continue
        val previous = periods.lastOrNull()
        if (previous?.until == at) periods[periods.lastIndex] = Range(previous.from, end)
        else periods.add(Range(at, end))
    }
    return periods
}

/** A counter delta can contain several steps with unknown individual timestamps. */
internal fun phoneStepsFitOffWrist(window: Range, periods: List<Range>): Boolean {
    val index = periods.binarySearch { it.until.compareTo(window.until) }
    return periods.getOrNull(if (index < 0) index.inv() else index)?.let { window.from >= it.from } == true
}

internal fun Trend.withPhoneStepFallback(phone: List<PlotBucket>, zone: ZoneId, period: Period?): Trend {
    if (phone.isEmpty() || availability == Availability.ERROR || availability == Availability.UNSUPPORTED) return this
    val storage = stepStorageInterval(period)
    val watch = plot.ifEmpty { plotBuckets(readings, zone, if (period == null) storage else PLOT_DAY_MS) }
    val merged = stepPlotBuckets((watch + phone).sortedBy { it.range.from }, zone, storage)
    val totals = if (period == null) merged.map { Point(it.lastAt, it.total) } else {
        val byDay = readings.associate { it.at to it.value }.toMutableMap()
        for (window in phone) {
            val date = Instant.ofEpochMilli(window.firstAt).atZone(zone).toLocalDate()
            val day = dayRange(date, zone).from
            byDay[day] = (byDay[day] ?: 0.0) + window.total
        }
        byDay.entries.sortedBy { it.key }.map { Point(it.key, it.value) }
    }
    return copy(readings = totals, availability = Availability.AVAILABLE, source = WATCH_AND_PHONE_STEPS_SOURCE, plot = merged)
}
