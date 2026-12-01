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
    // A spring-forward day and the following day: daily boundaries, duplicates and measured zero.
    val next = dayRange(LocalDate.of(2026, 3, 30), zone)
    val span = Range(spring.from, next.until)
    val history = activityTrends(listOf(
        ActivityRecord(spring.from, 60, 2), ActivityRecord(spring.from, 60, 2),
        ActivityRecord(spring.from + 60_000, 80, 3), ActivityRecord(spring.from + 120_000, 255, null),
        ActivityRecord(spring.from + 180_000, 70, 5), ActivityRecord(spring.from + 180_000, 71, 6),
        ActivityRecord(next.from, null, 0), ActivityRecord(next.until, 100, 50)), span, zone)
    check(history.getValue(Metric.HEART) == listOf(Point(spring.from, 70.0)))
    check(history.getValue(Metric.STEPS) == listOf(Point(spring.from, 5.0), Point(next.from, 0.0)))
    check(activityTrends(emptyList(), span, zone).values.all { it.isEmpty() })
    val hrOptions = settingOptions(WatchSetting.HEART_INTERVAL, listOf("300", "60", "60", "-2", "garbage"))
    check(hrOptions.map { it.value } == listOf("60", "300"))
    check(settingOptions(WatchSetting.HEART_INTERVAL).isEmpty())
    check(settingOptions(WatchSetting.AOD, listOf("off", "automatic", "scheduled")).map { it.value } == listOf("off", "automatic"))
    val pref = WatchPreference(WatchSetting.HEART_INTERVAL, "300", hrOptions, true)
    check(pref.displayValue == "5 minutes")
    check(settingDecision(pref, "300", "60") == SettingDecision.SEND)
    check(settingDecision(pref, "60", "60") == SettingDecision.STALE)
    check(settingDecision(pref, "300", "300") == SettingDecision.NO_CHANGE)
    check(settingDecision(pref, "300", "900") == SettingDecision.UNAVAILABLE)
    check(settingDecision(pref.copy(editable=false), "300", "60") == SettingDecision.UNAVAILABLE)
    check(settingDecision(null, "300", "60") == SettingDecision.UNAVAILABLE)
    check(settingOptions(WatchSetting.OXYGEN).map { it.value } == listOf("false", "true"))
    println("PASS: DST, missing/zero readings, invalid BPM, duplicate/conflicting timestamps, chart gaps/decimation, daily activity history and capability/stale-request checks")
}
