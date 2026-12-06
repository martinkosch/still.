// SPDX-License-Identifier: AGPL-3.0-or-later
package org.still.companion

import java.time.LocalDate
import java.time.Period

/** Optional reference inputs. Never populated through ActivityUser's default-valued getters. */
enum class ReferenceSex(val label: String) { FEMALE("Women"), MALE("Men") }
data class ReferenceProfile(val birth: LocalDate? = null, val sex: ReferenceSex? = null) {
    fun ageAt(date: LocalDate): Int? = birth?.let { b ->
        if (b > date) null else Period.between(b,date).years.takeIf { it in 0..120 }
    }
}
fun parseProfileBirth(raw: String?, today: LocalDate): LocalDate? = raw?.let {
    runCatching { LocalDate.parse(it) }.getOrNull()?.takeIf { b -> ReferenceProfile(b).ageAt(today) != null }
}
fun parseReferenceSex(raw: String?): ReferenceSex? = when(raw) { "0" -> ReferenceSex.FEMALE; "1" -> ReferenceSex.MALE; else -> null }
/** Explicitly reviewed values must still match the upstream profile; changed/imported values need review. */
fun confirmedProfile(rawBirth: String?, rawSex: String?, confirmedBirth: String?, confirmedSex: String?, today: LocalDate): ReferenceProfile =
    ReferenceProfile(parseProfileBirth(rawBirth,today).takeIf { rawBirth != null && rawBirth == confirmedBirth },
        parseReferenceSex(rawSex).takeIf { rawSex != null && rawSex == confirmedSex })

data class FriendReference(val ageFrom: Int, val sex: ReferenceSex, val p25: Double, val median: Double, val p75: Double) {
    val ageLabel get() = "$ageFrom–${ageFrom+9}"
}
// FRIEND 2022 treadmill CPX, RER >= 1.10. Published factual P25/P50/P75 values
// transcribed from study co-author James E. Peterman's FRIENDanalysis 2022 table.
// DOI 10.1016/j.mayocp.2021.08.020; https://rdrr.io/github/JimPeterman/FRIENDanalysis/src/R/FRIENDpercentile.R
// No interpolation, extrapolation or clinical fitness classification.
private val friendMen = listOf(
    Triple(37.3,45.4,52.6), Triple(31.3,38.6,46.5), Triple(28.4,34.8,41.8),
    Triple(23.9,29.4,35.5), Triple(19.7,24.4,29.9), Triple(16.8,20.6,25.0), Triple(15.9,17.7,20.9))
private val friendWomen = listOf(
    Triple(28.6,35.6,42.2), Triple(23.1,28.3,34.5), Triple(21.3,25.9,30.9),
    Triple(19.5,23.1,27.3), Triple(16.4,19.4,23.1), Triple(14.8,17.1,20.0), Triple(12.8,15.1,17.2))
fun friendReference(profile: ReferenceProfile, date: LocalDate): FriendReference? {
    val age = profile.ageAt(date)?.takeIf { it in 20..89 } ?: return null
    val sex = profile.sex ?: return null
    val decade=age/10*10
    val (lo,median,hi)=(if(sex==ReferenceSex.MALE) friendMen else friendWomen)[(decade-20)/10]
    return FriendReference(decade,sex,lo,median,hi)
}
data class SleepGuidance(val ageLabel: String, val minimumHours: Int, val maximumHours: Int? = null) {
    val hours: String get() = maximumHours?.let { "$minimumHours–$it hours" } ?: "$minimumHours or more hours"
}
/** CDC May 2024 age-group recommendations. Only adult groups are used in this app. */
fun sleepGuidance(age: Int?): SleepGuidance? = when(age) {
    in 18..60 -> SleepGuidance("18–60 years", 7)
    in 61..64 -> SleepGuidance("61–64 years", 7, 9)
    in 65..120 -> SleepGuidance("65 years and older", 7, 8)
    else -> null
}

internal data class PlotGuide(val label: String, val low: Double, val high: Double = low)

internal data class PlotGuides(val profile: ReferenceProfile, val stepGoal: Int) {
    fun forMetric(metric: Metric, date: LocalDate, calendar: Boolean): PlotGuide? = when {
        metric.isSteps && calendar -> PlotGuide("Daily step goal", stepGoal.toDouble())
        metric == Metric.SLEEP && calendar -> sleepGuidance(profile.ageAt(date))?.let { sleep ->
            PlotGuide("CDC sleep guidance · ${sleep.hours}", sleep.minimumHours * 60.0,
                (sleep.maximumHours ?: sleep.minimumHours) * 60.0)
        }
        metric == Metric.VO2 -> friendReference(profile, date)?.let { ref ->
            PlotGuide("FRIEND lab reference · middle 50%", ref.p25, ref.p75)
        }
        else -> null
    }
}
