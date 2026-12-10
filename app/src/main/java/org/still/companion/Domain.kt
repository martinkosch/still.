// SPDX-License-Identifier: AGPL-3.0-or-later
package org.still.companion

import java.time.*
import kotlin.math.roundToInt

enum class Metric(val title: String, val unit: String) {
    HEART("Heart rate", "bpm"), RESTING("Resting heart rate", "bpm"), HRV("HRV", "ms"),
    STEPS("Watch steps", "steps"), SLEEP("Total sleep", "min"), OXYGEN("Blood oxygen", "%"),
    RESPIRATION("Respiration", "/min"), TEMPERATURE("Skin temperature deviation", "°C"), STRESS("Stress", "/100"),
    WRIST_TEMPERATURE("Wrist temperature", "°C"), SLEEP_SCORE("Sleep score", "/100"),
    PAI("PAI", ""), INTENSITY("Moderate + high intensity", "min"), VO2("VO₂ max estimate", "ml/kg/min"),
    PHONE_STEPS("Phone steps", "steps");

    val isSteps get() = this == STEPS || this == PHONE_STEPS
}
fun metricTitle(metric: Metric, sleepOnlyRespiration: Boolean = false): String =
    if (metric == Metric.RESPIRATION && sleepOnlyRespiration) "Sleeping respiratory rate" else metric.title

enum class Availability(val label: String) {
    AVAILABLE("Recorded"), MISSING("No recorded samples"), UNSUPPORTED("Not supported"),
    UNVERIFIED("Not yet verified"), ERROR("Could not read data")
}
enum class Period(val label: String) { WEEK("Week"), MONTH("Month"), YEAR("Year") }
enum class Connection(val label: String) { NONE("No watch paired"), DISCONNECTED("Disconnected"), CONNECTING("Connecting"), CONNECTED("Connected"), INITIALIZING("Initializing") }
data class Point(val at: Long, val value: Double)
data class Reading(val availability: Availability, val value: Double? = null, val at: Long? = null, val source: String? = null) {
    init { require((availability == Availability.AVAILABLE) == (value != null)); require(value == null || value.isFinite()) }
}
data class Watch(
    val id: String, val name: String, val connection: Connection, val battery: Int?,
    val canSync: Boolean = false, val canReconnect: Boolean = false, val actions: Set<WatchAction> = emptySet(),
    val modelCode: String = "UNKNOWN", val canDisconnect: Boolean = false, val canForget: Boolean = false,
    val canSendWeather: Boolean = false, val busy: Boolean = false, val busyTask: String? = null,
    val lastFetchEnd: Long? = null, val canForwardNotifications: Boolean = false, val canControlMusic: Boolean = false,
    val supportsStepWearHistory: Boolean = false,
)
data class Range(val from: Long, val until: Long) { init { require(from < until) }; operator fun contains(at: Long) = at >= from && at < until }
/** The visual range stays a full calendar day; provider reads stop at the current clock. */
fun rangeThrough(range: Range, now: Long): Range = Range(range.from, minOf(range.until, (now + 1).coerceAtLeast(range.from + 1)))
data class ActivityRecord(val at: Long, val bpm: Int?, val steps: Int?, val offWrist: Boolean = false)
enum class SleepStage(val label: String) { AWAKE("Awake"), REM("REM"), LIGHT("Light"), DEEP("Deep"), UNCLASSIFIED("Asleep · stage unspecified") }
data class SleepSegment(val from: Long, val until: Long, val stage: SleepStage) { init { require(from < until) } }
data class SleepSummary(val from: Long, val until: Long, val segments: List<SleepSegment>)
data class Daily(val day: LocalDate, val range: Range, val readings: Map<Metric, Reading> = emptyMap(), val heart: List<Point> = emptyList(), val sleep: SleepSummary? = null, val series: Map<Metric,List<Point>> = emptyMap(), val additionalSleep: List<SleepSummary> = emptyList(), val sleepOnlyRespiration: Boolean = false)
data class Trend(val metric: Metric, val range: Range, val readings: List<Point> = emptyList(), val availability: Availability = Availability.UNVERIFIED,
                 val source: String? = null, val plot: List<PlotBucket> = emptyList())
data class LocalWeather(val location: String?, val condition: String?, val celsius: Double?, val at: Long,
    val lowCelsius: Double? = null, val highCelsius: Double? = null, val locationCount: Int = 1)
enum class WeatherFreshness { CURRENT, STALE, FUTURE, UNKNOWN }
fun weatherFreshness(at: Long, now: Long): WeatherFreshness = when {
    at <= 0 -> WeatherFreshness.UNKNOWN
    at > now + 15 * 60_000L -> WeatherFreshness.FUTURE
    now - at > 6 * 3_600_000L -> WeatherFreshness.STALE
    else -> WeatherFreshness.CURRENT
}
fun weatherCelsius(kelvin: Int): Double? = kelvin.takeIf { it in 180..350 }?.let { it - 273.15 }
fun weatherTemperature(celsius: Double, fahrenheit: Boolean) = if (fahrenheit) celsius * 9.0 / 5.0 + 32 else celsius
data class Snapshot(val watches: List<Watch> = emptyList(), val selected: Watch? = null, val daily: Daily, val trends: List<Trend> = emptyList(), val backendNote: String? = null, val weather: LocalWeather? = null, val settings: List<WatchPreference> = emptyList(), val shortcuts: Set<DeviceShortcut> = emptySet(),
    val offWristPeriods: List<Range> = emptyList())
data class Request(val deviceId: String?, val day: LocalDate, val period: Period, val zone: ZoneId = ZoneId.systemDefault(), val activityHistory: Boolean = false, val deviceOnly: Boolean = false, val allowDefaultSelection: Boolean = true)
interface StillRepository {
    suspend fun loadVitals(deviceId: String, day: LocalDate, zone: ZoneId): VitalsSummary
    suspend fun loadWatches(selectedId: String?): List<Watch>
    suspend fun load(request: Request): Snapshot
    suspend fun loadWorkoutPage(deviceId: String, range: Range, page: Int): WorkoutPage
    suspend fun loadWorkout(deviceId: String, id: Long): WorkoutDetail?
    suspend fun prepareExport(deviceId: String, selection: ExportSelection): HealthExport
    /** The result is a request acknowledgement, not a confirmed watch sync. */
    suspend fun sync(deviceId: String): RequestResult
    suspend fun reconnect(deviceId: String): RequestResult
    suspend fun disconnect(deviceId: String): RequestResult
    suspend fun sendCachedWeather(deviceId: String): String
    suspend fun changeSetting(deviceId: String, setting: WatchSetting, expected: String?, value: String): RequestResult
}
/** A missing explicit selection must never fall back to another person's/device's records. */
fun <T> selectDevice(devices: List<T>, requestedId: String?, id: (T) -> String, ready: (T) -> Boolean): T? =
    if (requestedId != null) devices.firstOrNull { id(it) == requestedId }
    else devices.firstOrNull(ready) ?: devices.firstOrNull()

fun dayRange(day: LocalDate, zone: ZoneId): Range = Range(day.atStartOfDay(zone).toInstant().toEpochMilli(), day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli())
/** Calendar periods use Monday–Sunday weeks, actual month lengths and leap years. */
fun periodStart(day: LocalDate, period: Period): LocalDate = when (period) {
    Period.WEEK -> day.minusDays((day.dayOfWeek.value - 1).toLong())
    Period.MONTH -> day.withDayOfMonth(1)
    Period.YEAR -> day.withDayOfYear(1)
}
fun shiftPeriod(day: LocalDate, period: Period, delta: Long): LocalDate = periodStart(day, period).let {
    when (period) { Period.WEEK -> it.plusWeeks(delta); Period.MONTH -> it.plusMonths(delta); Period.YEAR -> it.plusYears(delta) }
}
fun periodRange(day: LocalDate, period: Period, zone: ZoneId) = Range(dayRange(periodStart(day, period),zone).from, dayRange(shiftPeriod(day, period, 1),zone).from)
fun historyDate(day: LocalDate, period: Period, today: LocalDate): LocalDate? =
    periodStart(day, period).takeUnless { it >= periodStart(today, period) }

fun isValidBpm(value: Int?) = value != null && value in 1..254
fun readingsForActivity(records: List<ActivityRecord>, range: Range): Pair<Map<Metric,Reading>,List<Point>> =
    activityDay(records, range).let { it.readings to it.heart }

internal data class ActivityDay(val readings: Map<Metric, Reading>, val heart: List<Point>, val stepSamples: List<Point>)

private fun validActivityIntervals(records: List<ActivityRecord>, range: Range): List<ActivityRecord> =
    records.filter { it.at in range }.groupBy { it.at }.values
        .mapNotNull { group -> group.first().takeIf { first -> group.all { it == first } } }.sortedBy { it.at }

internal const val STEP_MINUTE_MS = 60_000L
internal const val STEP_HOUR_MS = 60 * STEP_MINUTE_MS

internal fun activityDay(records: List<ActivityRecord>, range: Range, withStepSamples: Boolean = false): ActivityDay {
    // Provider samples are per-period counts, not daily cumulative counts. Duplicate timestamps are rejected.
    val inRange = validActivityIntervals(records, range).filterNot { it.offWrist }
    val heart = inRange.filter { isValidBpm(it.bpm) }.map { Point(it.at,it.bpm!!.toDouble()) }
    val latest = heart.lastOrNull()
    val steps = inRange.filter { it.steps != null && it.steps >= 0 }
    val readings = mapOf(
        Metric.HEART to (latest?.let { Reading(Availability.AVAILABLE,it.value,it.at,"Watch activity samples") } ?: Reading(Availability.MISSING)),
        Metric.STEPS to (if (steps.isEmpty()) Reading(Availability.MISSING) else Reading(Availability.AVAILABLE,steps.sumOf { it.steps!!.toLong() }.toDouble(),steps.last().at,"Sum of recorded step intervals"))
    )
    val stepSamples = if (withStepSamples) steps.map { Point(it.at, it.steps!!.toDouble()) } else emptyList()
    return ActivityDay(readings, heart, stepSamples)
}

/** Do not connect samples across missing intervals. Keep original extremes and endpoints in each bin. */
fun chartSegments(points: List<Point>, range: Range, maxGapMs: Long, maxBuckets: Int = 160): List<List<Point>> {
    require(maxGapMs > 0 && maxBuckets > 0)
    val valid = points.filter { it.at in range && it.value.isFinite() }.distinctBy { it.at }.sortedBy { it.at }
    val segments = mutableListOf<MutableList<Point>>()
    for (p in valid) {
        val current = segments.lastOrNull()
        if (current == null || p.at - current.last().at > maxGapMs) segments.add(mutableListOf(p)) else current.add(p)
    }
    val width = ((range.until - range.from) / maxBuckets).coerceAtLeast(1L)
    return segments.map { segment -> segment.groupBy { (it.at - range.from) / width }.values.flatMap { bin ->
        listOf(bin.first(),bin.minBy { it.value },bin.maxBy { it.value },bin.last()).distinct().sortedBy { it.at }
    } }
}
fun formatValue(metric: Metric, value: Double): String = when(metric) {
    Metric.SLEEP -> { val m = value.roundToInt(); "${m/60}h ${m%60}m" }
    Metric.TEMPERATURE -> String.format(java.util.Locale.getDefault(), "%+.1f",value)
    Metric.RESPIRATION, Metric.WRIST_TEMPERATURE, Metric.VO2 -> String.format(java.util.Locale.getDefault(), "%.1f",value)
    Metric.HRV -> java.text.NumberFormat.getNumberInstance().apply { maximumFractionDigits = 1 }.format(value)
    else -> java.text.NumberFormat.getIntegerInstance().format(value.roundToInt())
}

/** Chunked provider reads can use this same local-calendar aggregation, including 23/25-hour days. */
fun activityTrends(
    records: List<ActivityRecord>, span: Range, zone: ZoneId,
    plotHeart: ((List<Point>) -> Unit)? = null, plotSteps: ((List<Point>) -> Unit)? = null,
): Map<Metric,List<Point>> {
    val grouped = records.filter { it.at in span }.groupBy { Instant.ofEpochMilli(it.at).atZone(zone).toLocalDate() }
    val heart = mutableListOf<Point>(); val steps = mutableListOf<Point>()
    for ((date, dayRecords) in grouped.toSortedMap()) {
        val range = dayRange(date, zone)
        val (readings, samples, stepSamples) = activityDay(dayRecords, range, withStepSamples = plotSteps != null)
        if (samples.isNotEmpty()) {
            heart.add(Point(range.from, samples.map { it.value }.average()))
            plotHeart?.invoke(samples)
        }
        readings[Metric.STEPS]?.value?.let { steps.add(Point(range.from, it)) }
        if (stepSamples.isNotEmpty()) plotSteps?.invoke(stepSamples)
    }
    return mapOf(Metric.HEART to heart, Metric.STEPS to steps)
}
