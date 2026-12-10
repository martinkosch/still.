// SPDX-License-Identifier: AGPL-3.0-or-later
package org.still.companion

import nodomain.freeyourgadget.gadgetbridge.util.gson.GsonSerialized
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

/** Narrow, presence-aware input from an accepted generic weather broadcast. No location or credentials. */
@GsonSerialized
data class DashboardHour(val at: Long, val tempK: Int?, val feelsK: Int?, val rain: Int?, val wind: Double?)
@GsonSerialized
data class DashboardWeatherInput(val observedAt: Long, val tempK: Int, val feelsK: Int?, val lowK: Int?, val highK: Int?,
    val rain: Int?, val wind: Double?, val code: Int?, val sunrise: Long?, val sunset: Long?, val hours: List<DashboardHour>,
    val localDate: LocalDate, val zoneId: String, val aqi: Int? = null, val uvIndex: Double? = null)
/** Main session only. A nullable HRV is a genuine session-matched value, not stress or a daytime value. */
data class DashboardNight(val date: LocalDate, val endedAt: Long, val durationMin: Int?, val avgHrBpm: Int?,
    val hrvMs: Int? = null, val respPerMin: Double? = null, val skinTempDeltaC: Double? = null)

private fun kelvin(k: Int?, low: Int = -80, high: Int = 70): Int? = k?.takeIf { it in 180..350 }
    ?.let { (it - 273.15).roundToInt() }?.takeIf { it in low..high }
private fun wind(v: Double?): Int? = v?.takeIf { it.isFinite() && it in 0.0..300.0 }?.roundToInt()
private fun probability(v: Int?): Int? = v?.takeIf { it in 0..100 }
private fun condition(code: Int?) = when(code ?: -1) {
    in 200..232 -> "storm"
    in 300..321, in 500..531 -> "rain"
    in 600..622 -> "snow"
    701,741 -> "fog"
    800 -> "clear"
    801,802 -> "partly-cloudy"
    803,804 -> "cloudy"
    else -> "unknown"
}
private fun ageOk(at: Long, now: Long, maxAge: Long) = at > 0 && at <= now + 120 && now - at <= maxAge
private fun localDate(at: Long, zone: ZoneId) = Instant.ofEpochSecond(at).atZone(zone).toLocalDate()
private fun minute(at: Long?, today: LocalDate, zone: ZoneId): Int? = at?.takeIf { it > 0 }?.let {
    Instant.ofEpochSecond(it).atZone(zone).takeIf { value -> value.toLocalDate() == today }?.let { value -> value.hour * 60 + value.minute }
}
private fun MutableMap<String, Any>.optional(key: String, value: Any?) { if (value != null) put(key, value) }

/** Produce only schema-1 fields understood by the supplied v0.2.8 watch parser. UTC seconds on wire. */
fun dashboardSnapshot(weather: DashboardWeatherInput?, nights: List<DashboardNight>, now: Long, zone: ZoneId): Map<String, Any> = buildMap {
    put("schema", 1)
    val today = localDate(now, zone)
    if (weather != null && ageOk(weather.observedAt, now, 21600) && kelvin(weather.tempK) != null) {
        val sameDay = weather.localDate == today && weather.zoneId == zone.id
        put("weather", buildMap<String, Any> {
            put("observedAt", weather.observedAt)
            optional("tempC", kelvin(weather.tempK))
            optional("feelsLikeC", kelvin(weather.feelsK, -100, 85))
            val lo = kelvin(weather.lowK); val hi = kelvin(weather.highK)
            if (sameDay && lo != null && hi != null && lo <= hi) { put("lowC", lo); put("highC", hi) }
            optional("windKmh", wind(weather.wind)); optional("rainPct", probability(weather.rain)); put("condition", condition(weather.code))
            optional("aqi", weather.aqi?.takeIf { it >= 0 })
            optional("uvIndex", weather.uvIndex?.takeIf { it in 0.0..50.0 })
        })
        val hours = weather.hours.filter { it.at >= maxOf(now - 3600, weather.observedAt - 3600) && it.at <= now + 43200 }
            .groupBy { it.at }.values.filter { it.size == 1 }.map { it.single() }.sortedBy { it.at }.take(24).mapNotNull { h ->
                buildMap<String, Any> {
                    put("at", h.at); optional("tempC", kelvin(h.tempK)); optional("feelsLikeC", kelvin(h.feelsK, -100, 85))
                    optional("rainPct", probability(h.rain)); optional("windKmh", wind(h.wind))
                }.takeIf { it.size > 1 }
            }
        if (hours.isNotEmpty() || sameDay) put("forecast", buildMap<String, Any> {
            put("issuedAt", weather.observedAt); put("hours", hours)
            if (sameDay) { put("localDate", today.toString()); optional("sunriseMinute", minute(weather.sunrise, today, zone)); optional("sunsetMinute", minute(weather.sunset, today, zone)) }
        })
    }
    val valid = nights.filter { it.date in today.minusDays(6)..today && it.endedAt in 1..now && localDate(it.endedAt, zone) == it.date }
        .groupBy { it.date }.values.filter { it.size == 1 }.map { it.single() }.sortedBy { it.date }
    fun hr(n: DashboardNight) = n.avgHrBpm?.takeIf { it in 25..250 }
    fun hrv(n: DashboardNight) = n.hrvMs?.takeIf { it in 1..1000 }
    val latest = valid.lastOrNull()?.takeIf { ageOk(it.endedAt, now, 129600) }
    if (latest != null) {
        hrv(latest)?.let { put("hrv", mapOf("kind" to "nightly", "measuredAt" to latest.endedAt, "ms" to it)) }
        if (hr(latest) != null || hrv(latest) != null) put("sleep", buildMap<String, Any> {
            put("endedAt", latest.endedAt); optional("avgHrBpm", hr(latest)); optional("hrvMs", hrv(latest))
        })
    }
    if (valid.isNotEmpty()) put("nightHistory", mapOf("generatedAt" to now, "throughDate" to today.toString(), "nights" to valid.map { n ->
        buildMap<String, Any> {
            put("date", n.date.toString()); put("endedAt", n.endedAt)
            optional("durationMin", n.durationMin?.takeIf { it in 1..1440 }); optional("avgHrBpm", hr(n)); optional("hrvMs", hrv(n))
            optional("respPerMin", n.respPerMin?.takeIf { it.isFinite() && it in 1.0..80.0 }); optional("skinTempDeltaC", n.skinTempDeltaC?.takeIf { it.isFinite() && it in -20.0..20.0 })
        }
    }))
}

/** Mean of recorded samples actually inside asleep intervals, never resting HR or a median mislabeled as mean. */
fun dashboardNight(session: SleepSummary, heart: List<Point>, respiration: List<Point>, nowMillis: Long, zone: ZoneId, hrv: List<Point> = emptyList()): DashboardNight? {
    val s = normalizeSleep(session) ?: return null
    if (s.until > nowMillis || s.asleepMillis < 3 * 3_600_000L) return null
    val asleep = s.segments.filter { it.stage != SleepStage.AWAKE }
    val range = Range(s.from, s.until)
    fun recorded(points: List<Point>, low: Double, high: Double) = timelinePoints(points, range).filter { p -> p.value in low..high && asleep.any { p.at >= it.from && p.at < it.until } }
    val h = recorded(heart,25.0,250.0)
    val r = recorded(respiration,1.0,80.0)
    val hrvPoints = recorded(hrv,1.0,1000.0)
    // Sparse measurements do not establish an overnight mean. Require a modest recorded span.
    fun sufficient(p: List<Point>) = p.size >= 3 && p.last().at-p.first().at >= 30*60_000L
    fun mean(p: List<Point>): Double? = p.takeIf(::sufficient)?.map { it.value }?.average()
    // Match the phone Vitals median when enough real HRV-in-ms samples exist.
    val nightlyHrv = hrvPoints.takeIf(::sufficient)?.let { points ->
        val v=points.map { it.value }.sorted(); ((v[(v.size-1)/2]+v[v.size/2])/2).roundToInt()
    }
    val duration = (s.asleepMillis / 60_000L).toInt().takeIf { s.segments.sumOf { it.until-it.from } == s.until-s.from }
    return DashboardNight(localDate(s.until/1000,zone),s.until/1000,duration,mean(h)?.roundToInt(),hrvMs=nightlyHrv,respPerMin=mean(r))
}

/** Serialize exactly the allowlisted schema produced above. This is also the host-tested byte encoder. */
fun encodeDashboardSnapshot(weather: DashboardWeatherInput?, nights: List<DashboardNight>, now: Long, zone: ZoneId): ByteArray {
    fun json(value: Any?): String = when(value) {
        is String -> jsonString(value)
        is Number -> value.toString().also { require(value.toDouble().isFinite()) }
        is Map<*, *> -> value.entries.joinToString(",", "{", "}") { (k,v) -> jsonString(k as String) + ":" + json(v) }
        is List<*> -> value.joinToString(",", "[", "]") { json(it) }
        else -> error("Unexpected dashboard field")
    }
    return json(dashboardSnapshot(weather,nights,now,zone)).toByteArray(Charsets.UTF_8).also { require(it.size <= 16*1024) }
}
