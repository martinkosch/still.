// SPDX-License-Identifier: AGPL-3.0-or-later
package org.still.companion

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.text.NumberFormat
import java.util.Locale

enum class NotificationMetric { STEPS, CALORIES, BATTERY, DISTANCE, INTENSITY, FLOORS }

/** Values are from a single watch and local calendar day. Null is not zero. */
data class NotificationDaily(
    val steps: Long? = null,
    val activeCalories: Long? = null, // upstream small calories, not kcal
    val distanceCm: Long? = null,
    val intensityMinutes: Long? = null,
    val floors: Long? = null,
) {
    fun hasActivity() = listOf(steps, activeCalories, distanceCm, intensityMinutes, floors).any { it != null && it >= 0 }
}

data class NotificationInterval(val at: Long, val steps: Int?, val bpm: Int?, val calories: Int?, val distanceCm: Int?)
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

/** Ignore missing, future and conflicting samples; preserve actual zero readings. */
fun notificationDaily(intervals: List<NotificationInterval>, intensity: List<Point>, day: Range, now: Long): NotificationDaily {
    val inRange = intervals.filter { it.at in day && it.at <= now }
    // Match the existing Today step calculation, including its duplicate handling.
    val steps = readingsForActivity(inRange.map { ActivityRecord(it.at, it.bpm, it.steps) }, day)
        .first[Metric.STEPS]?.value?.toLong()
    fun sumField(value: (NotificationInterval) -> Int?): Long? {
        val valid = inRange.groupBy { it.at }.values.mapNotNull { group ->
            // A missing value is not a recorded zero. Conflicting interval values are discarded.
            group.map(value).distinct().singleOrNull()?.takeIf { it >= 0 }?.toLong()
        }
        return valid.takeIf { it.isNotEmpty() }?.sum()
    }
    val latestIntensity = timelinePoints(intensity.filter { it.at <= now && it.value in 0.0..1500.0 }, day).lastOrNull()
    return NotificationDaily(steps, sumField { it.calories }, sumField { it.distanceCm }, latestIntensity?.value?.toLong())
}

/** The battery percentage remains a unit, not part of the numeric typography. */
const val BATTERY_UNIT = "\u00a0%"
fun notificationValues(daily: NotificationDaily?, battery: Int?, locale: Locale): List<NotificationMetricValue> {
    val integers = NumberFormat.getIntegerInstance(locale)
    val decimals = NumberFormat.getNumberInstance(locale).apply { minimumFractionDigits = 1; maximumFractionDigits = 1 }
    fun longValue(metric: NotificationMetric, number: Long?): NotificationMetricValue? =
        number?.takeIf { it >= 0 }?.let { NotificationMetricValue(metric, integers.format(it)) }
    // Approved order: compact row of steps, calories, battery; expanded row of distance, intensity, floors.
    // Missing values are omitted, so remaining values flow into the available cells.
    return listOfNotNull(
        longValue(NotificationMetric.STEPS, daily?.steps),
        daily?.activeCalories?.takeIf { it >= 0 }?.let { NotificationMetricValue(NotificationMetric.CALORIES, integers.format(it / 1000.0)) },
        battery?.takeIf { it in 0..100 }?.let { NotificationMetricValue(NotificationMetric.BATTERY, integers.format(it.toLong())) },
        daily?.distanceCm?.takeIf { it >= 0 }?.let { NotificationMetricValue(NotificationMetric.DISTANCE, decimals.format(it / 100_000.0)) },
        longValue(NotificationMetric.INTENSITY, daily?.intensityMinutes),
        longValue(NotificationMetric.FLOORS, daily?.floors),
    )
}
