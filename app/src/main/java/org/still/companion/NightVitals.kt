// SPDX-License-Identifier: AGPL-3.0-or-later
package org.still.companion

import java.time.LocalDate
import kotlin.math.floor
import kotlin.math.ceil

const val VITALS_BASELINE_DAYS = 28L
const val VITALS_MIN_NIGHTS = 14

/** Descriptive, per-watch reference; not clinical cutoffs or a recovery score. */
data class TypicalRange(val low: Double, val median: Double, val high: Double, val nights: Int) {
    fun relation(value: Double) = when { value < low -> "Below usual"; value > high -> "Above usual"; else -> "Typical" }
}
data class NightValue(val value: Double, val samples: Int)
data class Vital(val metric: Metric, val current: NightValue, val typical: TypicalRange?, val priorNights: Int)
data class VitalsSummary(val day: LocalDate, val session: SleepSummary?, val values: List<Vital> = emptyList(), val status: Availability = Availability.MISSING, val history: Map<LocalDate,Map<Metric,NightValue>> = emptyMap())
val vitalMetrics = listOf(Metric.SLEEP, Metric.HEART, Metric.HRV, Metric.OXYGEN, Metric.RESPIRATION, Metric.WRIST_TEMPERATURE)
fun vitalTitle(metric: Metric) = when(metric) {
    Metric.SLEEP -> "Main sleep duration"
    Metric.HEART -> "Sleeping heart rate"
    Metric.HRV -> "Sleeping HRV"
    Metric.OXYGEN -> "Sleeping blood oxygen"
    Metric.RESPIRATION -> "Sleeping respiratory rate"
    Metric.WRIST_TEMPERATURE -> "Sleeping wrist temperature"
    else -> metric.title
}
private fun percentile(sorted: List<Double>, fraction: Double): Double {
    val index = fraction * (sorted.size - 1)
    val lo = floor(index).toInt(); val hi = ceil(index).toInt()
    return sorted[lo] + (sorted[hi] - sorted[lo]) * (index - lo)
}
fun typicalRange(values: List<Double>): TypicalRange? {
    val sorted = values.filter(Double::isFinite).sorted()
    if (sorted.size < VITALS_MIN_NIGHTS) return null
    return TypicalRange(percentile(sorted,.10), percentile(sorted,.50), percentile(sorted,.90), sorted.size)
}
/** Use actual asleep intervals, not a calendar midnight-to-morning approximation. */
fun nightlyValues(session: SleepSummary, series: Map<Metric,List<Point>>): Map<Metric,NightValue> {
    val normalized = normalizeSleep(session) ?: return emptyMap()
    val asleep = normalized.segments.filter { it.stage != SleepStage.AWAKE }
    if (normalized.asleepMillis < 3 * 3_600_000L) return emptyMap()
    val values = mutableMapOf<Metric,NightValue>()
    // Do not infer total duration across an unrecorded gap.
    if (normalized.segments.sumOf { it.until-it.from } == normalized.until-normalized.from)
        values[Metric.SLEEP] = NightValue(normalized.asleepMillis/60_000.0, 0)
    val range = Range(normalized.from,normalized.until)
    for (metric in vitalMetrics.filterNot { it == Metric.SLEEP }) {
        val selected = timelinePoints(series[metric].orEmpty().filter { p ->
            // Every sample must belong to a measured asleep interval, not an awake segment.
            asleep.any { p.at >= it.from && p.at < it.until }
        },range).filter { p -> when(metric) {
            Metric.HEART -> p.value in 1.0..254.0
            Metric.HRV, Metric.RESPIRATION -> p.value > 0
            Metric.OXYGEN -> p.value in 1.0..100.0
            Metric.WRIST_TEMPERATURE -> validWristTemperature(p.value) != null
            else -> false
        } }
        if (selected.isEmpty()) continue
        // Dense sensors require multiple readings spanning at least 30 minutes. Sparse sensors
        // retain the actual count; a single sparse reading is not a full-night measurement.
        if (metric in listOf(Metric.HEART,Metric.WRIST_TEMPERATURE) &&
            (selected.size < 3 || selected.last().at-selected.first().at < 30*60_000L)) continue
        values[metric] = NightValue(percentile(selected.map { it.value }.sorted(),.5),selected.size)
    }
    return values
}
fun buildVitals(day: LocalDate, nights: Map<LocalDate,Map<Metric,NightValue>>, session: SleepSummary?): VitalsSummary {
    val current = nights[day].orEmpty()
    val previous = nights.filterKeys { it >= day.minusDays(VITALS_BASELINE_DAYS) && it < day }
    val values = vitalMetrics.mapNotNull { metric ->
        val reading = current[metric] ?: return@mapNotNull null
        val past = previous.values.mapNotNull { it[metric]?.value }
        Vital(metric,reading,typicalRange(past),past.size)
    }
    return VitalsSummary(day,session,values,if(values.isEmpty()) Availability.MISSING else Availability.AVAILABLE,previous + (day to current))
}
// Absolute skin temperature, not body temperature or weather. Reject sentinel/implausible values.
fun validWristTemperature(value: Double): Double? = value.takeIf { it.isFinite() && it in 10.0..45.0 }
fun validSleepScore(value: Int): Double? = value.takeIf { it in 1..100 }?.toDouble()
fun validPai(value: Double): Double? = value.takeIf { it.isFinite() && it >= 0 }
fun intensityMinutes(moderate: Int, high: Int): Double? =
    if (moderate >= 0 && high >= 0 && moderate.toLong()+high.toLong() <= 1500) moderate.toDouble()+high else null

/** Ratio within a fully recorded sleep session, not a clinical estimate of time in bed. */
fun recordedSleepEfficiency(session: SleepSummary): Double? {
    val clean = normalizeSleep(session) ?: return null
    val duration = clean.until-clean.from
    if (clean.segments.sumOf { it.until-it.from } != duration) return null
    return clean.asleepMillis * 100.0 / duration
}
fun recordedAwakenings(session: SleepSummary): Int? {
    val clean = normalizeSleep(session) ?: return null
    if (clean.segments.sumOf { it.until-it.from } != clean.until-clean.from) return null
    // Count only awake intervals between two recorded asleep intervals, not initial/final wake time.
    return clean.segments.indices.count { i -> i>0 && i<clean.segments.lastIndex && clean.segments[i].stage==SleepStage.AWAKE &&
        clean.segments[i-1].stage!=SleepStage.AWAKE && clean.segments[i+1].stage!=SleepStage.AWAKE }
}

/** Historical points have the same overnight semantics as the selected value and reference. */
fun vitalHistory(summary: VitalsSummary, metric: Metric, zone: java.time.ZoneId): List<Point> =
    summary.history.entries.sortedBy { it.key }.mapNotNull { (date,values) ->
        values[metric]?.value?.takeIf(Double::isFinite)?.let { Point(dayRange(date,zone).from,it) }
    }
