// SPDX-License-Identifier: AGPL-3.0-or-later
package org.still.companion

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.text.NumberFormat
import java.util.Locale

enum class NotificationMetric(val label: String) {
    STEPS("Watch steps"), SLEEP("Sleep duration"), PULSE("Heart rate"), STRESS("Stress"),
    PHONE_STEPS("Phone steps"), WORKOUT("Workout time"), PAI("PAI today"), INTENSITY("Intensity minutes"),
    RESTING("Resting heart rate"), AVERAGE_PULSE("Average heart rate"), OXYGEN("Blood oxygen"), HRV("HRV"), RESPIRATION("Respiratory rate"),
    SLEEP_SCORE("Sleep score"), WRIST_TEMPERATURE("Wrist temperature"), VO2("VO₂ max estimate"), BATTERY("Watch battery"),
}

internal data class NotificationLayout private constructor(val order: List<NotificationMetric>, val hidden: Set<NotificationMetric>) {
    fun withVisibility(metric: NotificationMetric, shown: Boolean) = copy(hidden = if (shown) hidden - metric else hidden + metric)

    fun move(metric: NotificationMetric, to: NotificationMetric): NotificationLayout {
        if (metric == to) return this
        val index = order.indexOf(to)
        val reordered = order.toMutableList()
        reordered.remove(metric)
        reordered.add(index, metric)
        return copy(order = reordered)
    }

    fun values(available: List<NotificationMetricValue>): List<NotificationMetricValue> {
        val byMetric = available.associateBy { it.metric }
        return order.filterNot { it in hidden }.mapNotNull(byMetric::get)
    }

    companion object {
        fun decode(order: String? = null, hidden: String? = null): NotificationLayout {
            fun parse(value: String?) = value.orEmpty().split(',').mapNotNull { name ->
                NotificationMetric.entries.firstOrNull { it.name == name }
            }.distinct()
            val known = parse(order)
            val newMetrics = NotificationMetric.entries.filterNot { it in known }
            val merged = if (known.lastOrNull() == NotificationMetric.BATTERY)
                known.dropLast(1) + newMetrics + NotificationMetric.BATTERY else known + newMetrics
            return NotificationLayout(merged, parse(hidden).toSet())
        }
    }
}

/** Values are from a single watch and local calendar day. Null is not zero. */
data class NotificationDaily(
    val steps: Long? = null,
    val intensityMinutes: Long? = null,
    val paiToday: Double? = null,
    val workoutMillis: Long? = null,
    val restingBpm: Int? = null,
    val sleepMinutes: Long? = null,
    val latestBpm: Int? = null,
    val hrvMs: Double? = null,
    val averageBpm: Double? = null,
    val measurements: Map<NotificationMetric, Double> = emptyMap(),
)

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
                      workouts: List<NotificationWorkout>, day: Range, now: Long, sleepMinutes: Long? = null,
                      hrv: List<Point> = emptyList()): NotificationDaily {
    val (activity, pulse) = readingsForActivity(intervals.filter { it.at <= now }, day)
    val steps = activity[Metric.STEPS]?.value?.toLong()
    fun latest(points: List<Point>, valid: (Double) -> Boolean) =
        timelinePoints(points.filter { it.at <= now && valid(it.value) }, day).lastOrNull()?.value
    return NotificationDaily(steps, latest(intensity) { it in 0.0..1500.0 }?.toLong(),
        latest(pai) { it.isFinite() && it >= 0 }, notificationWorkoutMillis(workouts, day, now),
        latest(resting) { it in 1.0..254.0 }?.toInt(), sleepMinutes,
        pulse.lastOrNull()?.value?.toInt(), latest(hrv) { it.isFinite() && it > 0 },
        pulse.takeIf { it.size > 1 }?.map { it.value }?.average())
}

/** The battery percentage remains a unit, not part of the numeric typography. */
const val BATTERY_UNIT = "\u00a0%"
fun notificationValues(daily: NotificationDaily?, battery: Int?, locale: Locale, phoneSteps: Long? = null): List<NotificationMetricValue> {
    val integers = NumberFormat.getIntegerInstance(locale)
    val decimals = NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 1 }
    fun longValue(metric: NotificationMetric, number: Long?): NotificationMetricValue? =
        number?.takeIf { it >= 0 }?.let { NotificationMetricValue(metric, integers.format(it)) }
    val core = listOfNotNull(
        longValue(NotificationMetric.STEPS, daily?.steps),
        longValue(NotificationMetric.PHONE_STEPS, phoneSteps),
        longValue(NotificationMetric.INTENSITY, daily?.intensityMinutes),
        daily?.sleepMinutes?.takeIf { it > 0 }?.let { minutes -> NotificationMetricValue(NotificationMetric.SLEEP,
            "${integers.format(minutes / 60)}h ${integers.format(minutes % 60)}m") },
        daily?.workoutMillis?.takeIf { it > 0 }?.let { NotificationMetricValue(NotificationMetric.WORKOUT, if (it < 60_000) "<1" else integers.format(it / 60_000)) },
        longValue(NotificationMetric.RESTING, daily?.restingBpm?.takeIf { it in 1..254 }?.toLong()),
        longValue(NotificationMetric.PULSE, daily?.latestBpm?.takeIf { it in 1..254 }?.toLong()),
        daily?.averageBpm?.takeIf { it in 1.0..254.0 }?.let { NotificationMetricValue(NotificationMetric.AVERAGE_PULSE, integers.format(it)) },
        daily?.hrvMs?.takeIf { it.isFinite() && it > 0 }?.let { NotificationMetricValue(NotificationMetric.HRV, integers.format(it)) },
        daily?.paiToday?.takeIf { it.isFinite() && it >= 0 }?.let { NotificationMetricValue(NotificationMetric.PAI, integers.format(it)) },
        longValue(NotificationMetric.BATTERY, battery?.takeIf { it in 0..100 }?.toLong()),
    )
    val extra = daily?.measurements.orEmpty().map { (metric, value) ->
        val format = when (metric) {
            NotificationMetric.WRIST_TEMPERATURE, NotificationMetric.RESPIRATION, NotificationMetric.VO2 -> decimals
            else -> integers
        }
        NotificationMetricValue(metric, format.format(value))
    }
    return NotificationLayout.decode().values(core + extra)
}

fun collapsedNotificationValues(values: List<NotificationMetricValue>): List<NotificationMetricValue> =
    values.filter { it.metric != NotificationMetric.BATTERY }.take(3)
