// SPDX-License-Identifier: AGPL-3.0-or-later
package org.still.companion

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.text.NumberFormat
import java.util.Locale

enum class NotificationMetric(val label: String, internal val healthMetric: Metric? = null) {
    STEPS("Watch steps", Metric.STEPS), SLEEP("Sleep duration", Metric.SLEEP),
    INTENSITY("Intensity minutes", Metric.INTENSITY), AVERAGE_PULSE("Average heart rate", Metric.HEART),
    WORKOUT("Workout time"), RESTING("Resting heart rate", Metric.RESTING),
    PHONE_STEPS("Phone steps", Metric.PHONE_STEPS), PAI("PAI today", Metric.PAI),
    SLEEP_SCORE("Sleep score", Metric.SLEEP_SCORE), HRV("HRV", Metric.HRV), STRESS("Stress", Metric.STRESS),
    OXYGEN("Blood oxygen", Metric.OXYGEN), RESPIRATION("Respiratory rate", Metric.RESPIRATION),
    WRIST_TEMPERATURE("Wrist temperature", Metric.WRIST_TEMPERATURE), VO2("VO₂ max estimate", Metric.VO2),
    PULSE("Recent pulse", Metric.HEART), BATTERY("Watch battery"),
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
            val hiddenMetrics = if (order == null && hidden == null) setOf(NotificationMetric.PULSE) else parse(hidden).toSet()
            return NotificationLayout(merged, hiddenMetrics)
        }
    }
}

private const val RECENT_PULSE_MS = 15 * STEP_MINUTE_MS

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
    val latestBpmAt: Long? = null,
) {
    internal val pulseExpiresAt get() = latestBpmAt?.plus(RECENT_PULSE_MS)

    internal fun freshPulse(now: Long): Int? {
        val at = latestBpmAt ?: return null
        return latestBpm?.takeIf { it in 1..254 && now >= at && now - at < RECENT_PULSE_MS }
    }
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
                      workouts: List<NotificationWorkout>, day: Range, now: Long, sleepMinutes: Long? = null,
                      hrv: List<Point> = emptyList()): NotificationDaily {
    val (activity, pulse) = readingsForActivity(intervals.filter { it.at <= now }, day)
    val steps = activity[Metric.STEPS]?.value?.toLong()
    fun latest(points: List<Point>, valid: (Double) -> Boolean) =
        timelinePoints(points.filter { it.at <= now && valid(it.value) }, day).lastOrNull()?.value
    val lastPulse = pulse.lastOrNull()
    return NotificationDaily(
        steps = steps,
        intensityMinutes = latest(intensity) { it in 0.0..1500.0 }?.toLong(),
        paiToday = latest(pai) { it.isFinite() && it >= 0 },
        workoutMillis = notificationWorkoutMillis(workouts, day, now),
        restingBpm = latest(resting) { it in 1.0..254.0 }?.toInt(),
        sleepMinutes = sleepMinutes,
        latestBpm = lastPulse?.value?.toInt(),
        hrvMs = latest(hrv) { it.isFinite() && it > 0 },
        averageBpm = pulse.takeIf { it.size > 1 }?.map { it.value }?.average(),
        latestBpmAt = lastPulse?.at,
    )
}

/** The battery percentage remains a unit, not part of the numeric typography. */
const val BATTERY_UNIT = "\u00a0%"
fun notificationValues(
    daily: NotificationDaily?, battery: Int?, locale: Locale, phoneSteps: Long? = null,
    now: Long = System.currentTimeMillis(),
): List<NotificationMetricValue> {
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
        longValue(NotificationMetric.PULSE, daily?.freshPulse(now)?.toLong()),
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
    return (core + extra).sortedBy { it.metric.ordinal }
}

fun collapsedNotificationValues(values: List<NotificationMetricValue>): List<NotificationMetricValue> =
    values.filter { it.metric != NotificationMetric.BATTERY }.take(3)
