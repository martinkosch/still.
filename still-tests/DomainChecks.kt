// SPDX-License-Identifier: AGPL-3.0-or-later
package org.still.companion

import java.time.LocalDate
import java.time.ZoneId

fun main() {
    val zone = ZoneId.of("Europe/Berlin")
    val spring = dayRange(LocalDate.of(2026, 3, 29), zone)
    val autumn = dayRange(LocalDate.of(2026, 10, 25), zone)
    check(spring.until - spring.from == 23 * 3_600_000L)
    check(autumn.until - autumn.from == 25 * 3_600_000L)
    val r = Range(0, 1000000)
    val (readings, points) = readingsForActivity(listOf(
        ActivityRecord(0, 72, 10), ActivityRecord(0, 72, 10),
        ActivityRecord(60000, 255, 0), ActivityRecord(120000, 76, 20),
        ActivityRecord(120000, 77, 21), ActivityRecord(360000, 82, 5),
        ActivityRecord(1000000, 90, 99)), r)
    check(readings[Metric.HEART]?.value == 82.0)
    check(readings[Metric.STEPS]?.value == 15.0)
    check(points.map { it.value } == listOf(72.0, 82.0))
    check(chartSegments(points, r, 300000).size == 2)
    val (missing, empty) = readingsForActivity(emptyList(), r)
    check(empty.isEmpty() && missing[Metric.HEART]?.availability == Availability.MISSING)
    check(missing[Metric.STEPS]?.availability == Availability.MISSING)
    check(readingsForActivity(listOf(ActivityRecord(0, null, 0)), r).first[Metric.STEPS]?.value == 0.0)
    val binned = chartSegments(listOf(Point(1, 50.0), Point(2, 20.0), Point(3, 100.0), Point(4, 60.0), Point(5, 65.0)), r, 10, 1).flatten()
    check(binned.map { it.value } == listOf(50.0, 20.0, 100.0, 65.0))
    check(runCatching { Reading(Availability.AVAILABLE) }.isFailure)
    check(runCatching { Reading(Availability.AVAILABLE, Double.NaN) }.isFailure)
    check(runCatching { Reading(Availability.MISSING, 1.0) }.isFailure)
    println("PASS: DST, missing/zero readings, invalid BPM, duplicate/conflicting timestamps, chart gaps/decimation and reading invariants")
}
