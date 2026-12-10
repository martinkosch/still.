// SPDX-License-Identifier: AGPL-3.0-or-later
package org.still.companion

import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId

/** Called only after the existing generic receiver has validated the entire broadcast. Preserve presence. */
object DashboardWeatherInputJson {
    @JvmStatic fun fromPrimary(raw: JSONObject, acceptedTimestamp: Long, zone: ZoneId): DashboardWeatherInput? {
        fun number(o: JSONObject, key: String): Double? = (o.opt(key) as? Number)?.toDouble()?.takeIf(Double::isFinite)
        fun int(o: JSONObject, key: String): Int? = number(o,key)?.takeIf { it == kotlin.math.floor(it) && it in Int.MIN_VALUE.toDouble()..Int.MAX_VALUE.toDouble() }?.toInt()
        fun time(o: JSONObject, key: String) = int(o,key)?.toLong()?.takeIf { it > 0 }
        // A receipt-time fallback is valid for legacy native weather, but not a provider issuance timestamp.
        val observedAt = time(raw,"timestamp")?.takeIf { it == acceptedTimestamp } ?: return null
        val temp = int(raw,"currentTemp") ?: return null
        val rows = raw.optJSONArray("hourly")
        val hours = (0 until (rows?.length() ?: 0)).mapNotNull { i ->
            val row = rows?.optJSONObject(i) ?: return@mapNotNull null
            val at = time(row,"timestamp") ?: return@mapNotNull null
            DashboardHour(at,int(row,"temp"),int(row,"feelsLikeTemp"),int(row,"precipProbability"),number(row,"windSpeed"))
        }
        return DashboardWeatherInput(observedAt,temp,int(raw,"feelsLikeTemp"),int(raw,"todayMinTemp"),int(raw,"todayMaxTemp"),
            int(raw,"precipProbability"),number(raw,"windSpeed"),int(raw,"currentConditionCode"),time(raw,"sunRise"),time(raw,"sunSet"),hours,
            Instant.ofEpochSecond(observedAt).atZone(zone).toLocalDate(), zone.id,
            aqi = raw.optJSONObject("airQuality")?.let { int(it, "aqi") }?.takeIf { it >= 0 },
            uvIndex = number(raw, "uvIndex")?.takeIf { it in 0.0..50.0 })
    }
}
