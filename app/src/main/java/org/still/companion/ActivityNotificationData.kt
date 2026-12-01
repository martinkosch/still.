// SPDX-License-Identifier: AGPL-3.0-or-later
package org.still.companion

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.text.NumberFormat
import java.util.Locale

enum class NotificationMetric { STEPS, INTENSITY, BATTERY, PAI, WORKOUT, RESTING }

/** Values are from a single watch and local calendar day. Null is not zero. */
data class NotificationDaily(
    val steps: Long? = null,
    val intensityMinutes: Long? = null,
    val paiToday: Double? = null,
    val workoutMillis: Long? = null,
    val restingBpm: Int? = null,
) {
    fun hasActivity() = steps != null || intensityMinutes != null || paiToday != null || workoutMillis != null || restingBpm != null
}

data class NotificationWorkout(val start: Long, val end: Long)
data class NotificationMetricValue(val metric: NotificationMetric, val value: String)
data class NotificationDayKey(val deviceId: String, val date: LocalDate, val zone: ZoneId)

fun notificationDayKey(deviceId: String, now: Long, zone: ZoneId) =
    NotificationDayKey(deviceId, Instant.ofEpochMilli(now).atZone(zone).toLocalDate(), zone)

/** Only an explicitly selected watch, or the sole available watch before first selection. */
fun notificationDeviceId(selection: WatchSelection, available: List<String>): String? = when {
    selection.id != null -> selection.id.takeIf { it in available }
    selection.needsChoice -> null
    else -> available.singleOrNull()
}

/** Elapsed duration of completed recorded sessions within today. Merge overlaps, never count a
 * session twice, and never assume zero when there is no synced workout evidence. */
fun notificationWorkoutMillis(workouts: List<NotificationWorkout>, day: Range, now: Long): Long? {
    val intervals = workouts.filter { it.start >= 0 && it.end > it.start && it.end <= now }
        .mapNotNull { val from = maxOf(day.from, it.start); val until = minOf(day.until, it.end)
            if (from < until) NotificationWorkout(from, until) else null }.sortedBy { it.start }
    if (intervals.isEmpty()) return null
    var from = intervals.first().start
    var until = intervals.first().end
    var total = 0L
    for (session in intervals.drop(1)) {
        if (session.start <= until) until = maxOf(until, session.end)
        else { total += until - from; from = session.start; until = session.end }
    }
    return total + until - from
}

/** Ignore missing, future and conflicting samples; preserve actual zero readings. */
fun notificationDaily(intervals: List<ActivityRecord>, intensity: List<Point>, pai: List<Point>, resting: List<Point>,
                      workouts: List<NotificationWorkout>, day: Range, now: Long): NotificationDaily {
    val steps = readingsForActivity(intervals.filter { it.at <= now }, day).first[Metric.STEPS]?.value?.toLong()
    fun latest(points: List<Point>, valid: (Double) -> Boolean) =
        timelinePoints(points.filter { it.at <= now && valid(it.value) }, day).lastOrNull()?.value
    return NotificationDaily(steps, latest(intensity) { it in 0.0..1500.0 }?.toLong(),
        latest(pai) { it.isFinite() && it >= 0 }, notificationWorkoutMillis(workouts, day, now),
        latest(resting) { it in 1.0..254.0 }?.toInt())
}

/** The battery percentage remains a unit, not part of the numeric typography. */
const val BATTERY_UNIT = "\u00a0%"
fun notificationValues(daily: NotificationDaily?, battery: Int?, locale: Locale): List<NotificationMetricValue> {
    val integers = NumberFormat.getIntegerInstance(locale)
    fun longValue(metric: NotificationMetric, number: Long?): NotificationMetricValue? =
        number?.takeIf { it >= 0 }?.let { NotificationMetricValue(metric, integers.format(it)) }
    return listOfNotNull(
        longValue(NotificationMetric.STEPS, daily?.steps),
        longValue(NotificationMetric.INTENSITY, daily?.intensityMinutes),
        battery?.takeIf { it in 0..100 }?.let { NotificationMetricValue(NotificationMetric.BATTERY, integers.format(it.toLong())) },
        daily?.paiToday?.takeIf { it.isFinite() && it >= 0 }?.let { NotificationMetricValue(NotificationMetric.PAI, integers.format(it)) },
        daily?.workoutMillis?.takeIf { it > 0 }?.let { NotificationMetricValue(NotificationMetric.WORKOUT, if (it < 60_000) "<1" else integers.format(it / 60_000)) },
        longValue(NotificationMetric.RESTING, daily?.restingBpm?.takeIf { it in 1..254 }?.toLong()),
    )
}
