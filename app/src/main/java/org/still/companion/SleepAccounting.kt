// SPDX-License-Identifier: AGPL-3.0-or-later
package org.still.companion

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Includes only intervals identified as asleep by the provider, never awake or unknown gaps. */
val SleepSummary.asleepMillis: Long get() = segments.filter { it.stage != SleepStage.AWAKE }.sumOf { it.until - it.from }

/** A missing stage is zero only when all of the session is covered by classified stages. */
fun stageMillis(session: SleepSummary, stage: SleepStage): Long? {
    val duration = session.segments.filter { it.stage == stage }.sumOf { it.until - it.from }
    val covered = session.segments.sumOf { it.until - it.from } == session.until - session.from
    val fullyClassified = covered && session.segments.none { it.stage == SleepStage.UNCLASSIFIED }
    return duration.takeIf { it > 0 || fullyClassified }
}

/** Merge duplicate/same-stage intervals, preserve gaps, and reject contradictory stages. */
fun normalizeSleep(session: SleepSummary): SleepSummary? {
    if (session.from >= session.until || session.segments.any { it.from < session.from || it.until > session.until }) return null
    val clean = mutableListOf<SleepSegment>()
    for (segment in session.segments.sortedWith(compareBy<SleepSegment> { it.from }.thenBy { it.until })) {
        val last = clean.lastOrNull()
        if (last != null && segment.from < last.until && segment.stage != last.stage) return null
        if (last != null && segment.from <= last.until && segment.stage == last.stage) {
            clean[clean.lastIndex] = last.copy(until = maxOf(last.until, segment.until))
        } else clean.add(segment)
    }
    return session.copy(segments = clean.toList())
}

data class SleepDay(val status: Availability, val main: SleepSummary? = null, val additional: List<SleepSummary> = emptyList()) {
    val totalMinutes: Double? get() = if (status == Availability.AVAILABLE) (listOfNotNull(main) + additional).sumOf { it.asleepMillis } / 60_000.0 else null
    val lastEnd: Long? get() = (listOfNotNull(main) + additional).maxOfOrNull { it.until }
}

/** Whole sessions belong to their local END date. The longest is main sleep; others are not assumed to be naps.
 * Identical sessions are deduplicated. Contradictory/overlapping session records make the affected days unavailable,
 * rather than inflating sleep or silently choosing a potentially obsolete report. */
fun sleepDays(sessions: List<SleepSummary>, zone: ZoneId): Map<LocalDate, SleepDay> {
    fun date(session: SleepSummary) = Instant.ofEpochMilli(session.until).atZone(zone).toLocalDate()
    val invalidDays = mutableSetOf<LocalDate>()
    val invalidSessions = mutableListOf<SleepSummary>()
    val valid = sessions.mapNotNull { session ->
        normalizeSleep(session) ?: run { invalidDays.add(date(session)); invalidSessions.add(session); null }
    }.filter { it.asleepMillis > 0 }.distinct().sortedBy { it.from }
    for ((i, session) in valid.withIndex()) {
        if (invalidSessions.any { it.from < it.until && it.from < session.until && session.from < it.until }) invalidDays.add(date(session))
        for (j in i + 1 until valid.size) {
            val next = valid[j]
            if (next.from >= session.until) break
            invalidDays.add(date(session)); invalidDays.add(date(next))
        }
    }
    val result = valid.groupBy(::date).mapValues { (day, entries) ->
        if (day in invalidDays) SleepDay(Availability.ERROR)
        else {
            val main = entries.maxBy { it.asleepMillis }
            SleepDay(Availability.AVAILABLE, main, entries.filterNot { it == main }.sortedBy { it.from })
        }
    }.toMutableMap()
    invalidDays.forEach { result[it] = SleepDay(Availability.ERROR) }
    return result
}

const val SLEEP_SOURCE = "Sum of non-overlapping provider sleep sessions ending on local date; excludes awake and unrecorded intervals; estimates"
