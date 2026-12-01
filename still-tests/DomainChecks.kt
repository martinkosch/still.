// SPDX-License-Identifier: AGPL-3.0-or-later
package org.still.companion

import java.time.LocalDate
import java.time.Instant
import java.io.File
import java.time.ZoneId

fun main(args: Array<String>) {
    val connected = Watch("fixture", "Test watch", Connection.CONNECTED, 70, canSync = true, canDisconnect = true)
    val disconnected = connected.copy(connection = Connection.DISCONNECTED, canSync = false, canReconnect = true, canDisconnect = false)
    check(devicePrimary(null, false) == DevicePrimary.NONE)
    check(devicePrimary(null, true) == DevicePrimary.PAIR)
    check(devicePrimary(connected, true) == DevicePrimary.SYNC)
    check(devicePrimary(disconnected, true) == DevicePrimary.RECONNECT)
    check(devicePrimary(connected.copy(canSync = false), true) == DevicePrimary.NONE)
    check(devicePrimary(disconnected.copy(canReconnect = false, connection = Connection.CONNECTING), true) == DevicePrimary.NONE)
    check(devicePrimary(connected, false) == DevicePrimary.NONE)
    check(DeviceSection.entries.size == 8 && DeviceSection.entries.map { it.title }.distinct().size == 8)
    check(WatchSetting.entries.all { s -> DeviceSection.entries.count { it.title == s.group } == 1 })
    check(WatchAction.entries.all { s -> DeviceSection.entries.count { it.title == s.group } == 1 })
    check(DeviceShortcut.entries.map { it.screenKey }.distinct().size == DeviceShortcut.entries.size)
    println("PASS: device status primary actions, no premature pairing, distinct settings groups and shortcut keys")
    val now = 1_800_000_000_000L
    check(weatherFreshness(now, now) == WeatherFreshness.CURRENT)
    check(weatherFreshness(now - 6 * 3_600_000L, now) == WeatherFreshness.CURRENT)
    check(weatherFreshness(now - 6 * 3_600_000L - 1, now) == WeatherFreshness.STALE)
    check(weatherFreshness(now + 15 * 60_000L + 1, now) == WeatherFreshness.FUTURE)
    check(weatherFreshness(0, now) == WeatherFreshness.UNKNOWN)
    check(weatherCelsius(0) == null && weatherCelsius(351) == null)
    check(kotlin.math.abs(weatherCelsius(273)!! + 0.15) < .001)
    check(weatherTemperature(20.0, true) == 68.0 && weatherTemperature(-40.0, true) == -40.0)
    println("PASS: weather freshness boundaries, invalid timestamps, Kelvin sentinel and Celsius/Fahrenheit conversion")
    val zone = ZoneId.of("Europe/Berlin")
    val spring = dayRange(LocalDate.of(2026, 3, 29), zone)
    val autumn = dayRange(LocalDate.of(2026, 10, 25), zone)
    check(spring.until - spring.from == 23 * 3_600_000L)
    check(autumn.until - autumn.from == 25 * 3_600_000L)
    val leap = LocalDate.of(2028, 2, 29)
    val month = TimelineAxis(periodRange(leap, Period.MONTH, zone), zone)
    check(month.days == 29 && month.dayAt(0) == LocalDate.of(2028,2,1) && month.dayAt(28)==leap)
    check(TimelineAxis(periodRange(leap, Period.YEAR, zone),zone).days == 366)
    val week = TimelineAxis(periodRange(LocalDate.of(2026,3,29),Period.WEEK,zone),zone)
    check(week.days == 7 && week.dayAt(0)==LocalDate.of(2026,3,23) && week.dayAt(6)==LocalDate.of(2026,3,29))
    check(week.range.until-week.range.from == 167*3_600_000L)
    check(week.index(week.atFraction(1.0))==6 && week.index(week.atFraction(0.0))==0)
    check(week.fraction(week.atFraction(0.5))==0.5)
    check(shiftPeriod(leap,Period.MONTH,1)==LocalDate.of(2028,3,1))
    check(historyDate(LocalDate.of(2026,11,30),Period.WEEK,LocalDate.of(2026,11,30))==null)
    val calendarPoints=timelinePoints(listOf(Point(week.atFraction(0.0),0.0),Point(week.atFraction(0.4),54.0),Point(week.atFraction(1.0),57.0)),week.range)
    check(selectTimelinePoint(calendarPoints,week,week.atFraction(0.0),1).point?.value==0.0)
    check(selectTimelinePoint(calendarPoints,week,week.atFraction(0.2),1).point==null)
    check(calendarSegments(calendarPoints,week).size==3)
    val intraday=TimelineAxis(Range(0,1000))
    val exact=timelinePoints(listOf(Point(100,50.0),Point(100,50.0),Point(200,40.0),Point(200,42.0),Point(900,70.0),Point(1000,90.0)),intraday.range)
    check(exact==listOf(Point(100,50.0),Point(900,70.0)))
    check(selectTimelinePoint(exact,intraday,110,40)==TimelineSelection(100,exact.first()))
    check(selectTimelinePoint(exact,intraday,500,40)==TimelineSelection(500,null))
    check(intraday.atFraction(1.0)==999L)
    val night=SleepSummary(0,1000,listOf(SleepSegment(0,200,SleepStage.LIGHT),SleepSegment(200,400,SleepStage.DEEP),SleepSegment(500,1000,SleepStage.REM)))
    check(sleepSegmentAt(night,199)?.stage==SleepStage.LIGHT && sleepSegmentAt(night,200)?.stage==SleepStage.DEEP && sleepSegmentAt(night,400)==null && sleepSegmentAt(night,1000)==null)
    println("PASS: calendar periods, leap years, DST slots, original-sample selection, missing days, zero, duplicates and sleep boundaries")
    val minute=60_000L
    val wake=spring.from+6*60*minute
    val main=SleepSummary(wake-420*minute,wake,listOf(
        SleepSegment(wake-420*minute,wake-300*minute,SleepStage.LIGHT),
        SleepSegment(wake-420*minute,wake-300*minute,SleepStage.LIGHT), // duplicate stage
        SleepSegment(wake-300*minute,wake-280*minute,SleepStage.AWAKE),
        SleepSegment(wake-280*minute,wake-180*minute,SleepStage.DEEP),
        SleepSegment(wake-180*minute,wake-60*minute,SleepStage.REM),
        SleepSegment(wake-50*minute,wake,SleepStage.UNCLASSIFIED)))
    val nap=SleepSummary(wake+300*minute,wake+330*minute,listOf(SleepSegment(wake+300*minute,wake+330*minute,SleepStage.UNCLASSIFIED)))
    val normalized=normalizeSleep(main)!!
    check(normalized.asleepMillis==390*minute && normalized.segments.size==5)
    check(stageMillis(normalized,SleepStage.UNCLASSIFIED)==50*minute)
    check(stageMillis(nap,SleepStage.DEEP)==null)
    check(stageMillis(nap.copy(segments=listOf(SleepSegment(nap.from,nap.until,SleepStage.LIGHT))),SleepStage.REM)==0L)
    val total=sleepDays(listOf(main,nap,main),zone).getValue(LocalDate.of(2026,3,29))
    check(total.main==normalized && total.additional==listOf(nap) && total.totalMinutes==420.0 && total.lastEnd==nap.until)
    check(sleepDays(listOf(main,nap.copy(from=main.from,segments=listOf(SleepSegment(main.from,nap.until,SleepStage.LIGHT)))),zone).values.single().status==Availability.ERROR)
    val conflicting=main.copy(segments=main.segments+SleepSegment(main.from,main.from+minute,SleepStage.DEEP))
    check(normalizeSleep(conflicting)==null)
    check(sleepDays(listOf(conflicting,nap),zone).values.single().totalMinutes==null)
    check(sleepDays(listOf(nap.copy(segments=emptyList())),zone).isEmpty())
    check(sleepDays(listOf(nap.copy(segments=listOf(SleepSegment(nap.from,nap.until,SleepStage.AWAKE)))),zone).isEmpty())
    val midnightSession=SleepSummary(spring.until-minute,spring.until,listOf(SleepSegment(spring.until-minute,spring.until,SleepStage.LIGHT)))
    check(sleepDays(listOf(midnightSession),zone).keys.single()==LocalDate.of(2026,3,30))
    val crossDay=SleepSummary(spring.until-2*minute,spring.until+minute,listOf(SleepSegment(spring.until-2*minute,spring.until+minute,SleepStage.LIGHT)))
    val beforeMidnight=SleepSummary(spring.until-3*minute,spring.until-minute,listOf(SleepSegment(spring.until-3*minute,spring.until-minute,SleepStage.LIGHT)))
    check(sleepDays(listOf(crossDay,beforeMidnight),zone).values.all{it.status==Availability.ERROR})
    check(metricTitle(Metric.RESPIRATION,true)=="Sleeping respiratory rate" && metricTitle(Metric.RESPIRATION,false)=="Respiration")
    println("PASS: sleep totals, main/additional sessions, unspecified stages, duplicate and overlapping intervals, missing vs zero stages, wake dates and DST")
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
    val watches = listOf(Watch("test-a", "Test A", Connection.DISCONNECTED, null), Watch("test-b", "Test B", Connection.CONNECTED, null))
    fun select(id: String?) = selectDevice(watches, id, { it.id }, { it.connection == Connection.CONNECTED })
    check(select(null)?.id == "test-b")
    check(select("test-a")?.id == "test-a")
    check(select("missing") == null)
    check(selectDevice(emptyList<Watch>(), null, { it.id }, { true }) == null)
    val defaultLayout = DashboardLayout.decode()
    check(defaultLayout.visible == dashboardMetrics && defaultLayout.showNight && Metric.TEMPERATURE !in defaultLayout.visible)
    val migrated = DashboardLayout.decode("STEPS,BOGUS,STEPS,HRV,HEART", "HEART,HRV,UNKNOWN", false)
    check(migrated.order == listOf(Metric.STEPS, Metric.HRV, Metric.SLEEP, Metric.OXYGEN, Metric.RESPIRATION))
    check(migrated.hidden == setOf(Metric.HRV) && !migrated.showNight)
    check(migrated.toggle(Metric.HEART) == migrated)
    check(migrated.toggle(Metric.HRV).visible == migrated.order)
    check(migrated.move(Metric.STEPS, -1) == migrated)
    check(migrated.move(Metric.STEPS, 3) == migrated)
    check(migrated.move(Metric.HRV, -1).order.first() == Metric.HRV)
    check(migrated.night(true).showNight)
    val reordered = migrated.move(Metric.SLEEP, -1).toggle(Metric.STEPS)
    check(DashboardLayout.decode(reordered.order.joinToString(",") { it.name }, reordered.hidden.joinToString(",") { it.name }, reordered.showNight) == reordered)
    val today = LocalDate.of(2026, 11, 30)
    check(parseExportSelection("2026-03-29", "2026-03-29", zone, today)?.days == 1L)
    check(parseExportSelection("2026-03-01", "2026-03-31", zone, today)?.days == 31L)
    check(parseExportSelection("2026-03-01", "2026-04-01", zone, today) == null)
    check(parseExportSelection("2026-03-30", "2026-03-29", zone, today) == null)
    check(parseExportSelection("2026-02-30", "2026-03-01", zone, today) == null)
    check(parseExportSelection("2026-11-30", "2026-12-01", zone, today) == null)
    check(parseExportSelection("1969-12-31", "1970-01-03", zone, today) == null)
    check(runCatching { ExportSelection(LocalDate.of(2040, 1, 1), LocalDate.of(2040, 1, 1), zone) }.isFailure)
    val selection = ExportSelection(LocalDate.of(2026, 3, 29), LocalDate.of(2026, 3, 30), zone)
    check(selection.filename(ExportFormat.CSV) == "still-daily-2026-03-29-to-2026-03-30.csv")
    val created = Instant.parse("2026-11-30T12:00:00Z")
    val first = Daily(selection.first, spring, mapOf(
        Metric.HEART to Reading(Availability.AVAILABLE, 72.0, spring.from + 60_000, "Recorded, \"quoted\"\nline · 😀"),
        Metric.STEPS to Reading(Availability.AVAILABLE, 0.0, spring.from + 60_000, "Step intervals"),
        Metric.HRV to Reading(Availability.ERROR),
        Metric.OXYGEN to Reading(Availability.UNSUPPORTED),
        Metric.SLEEP to Reading(Availability.AVAILABLE, total.totalMinutes!!, total.lastEnd, SLEEP_SOURCE),
        Metric.RESPIRATION to Reading(Availability.UNVERIFIED),
        Metric.TEMPERATURE to Reading(Availability.AVAILABLE, -0.5, spring.from + 60_000, "=synthetic_formula")),
        heart = listOf(Point(spring.from + 60_000, 199.0)))
    val second = Daily(selection.last, next, mapOf(Metric.HEART to Reading(Availability.MISSING)))
    val export = HealthExport("AMAZFITACTIVE2ROUND", selection, created, listOf(first, second))
    check(export.rowCount == 16 && export.recordedCount == 4 && export.errorCount == 1)
    check(runCatching { HealthExport("Alias with private name", selection, created, listOf(first, second)) }.isFailure)
    check(runCatching { HealthExport("MODEL", selection, created, listOf(second, first)) }.isFailure)
    check(runCatching { HealthExport("MODEL", selection, created, listOf(first, second.copy(range=spring))) }.isFailure)
    check(csvCell("=1+1") == "\"'=1+1\"")
    check(csvCell("  @command") == "\"'  @command\"")
    check(csvCell("-0.5") == "\"-0.5\"")
    check(csvCell(null) == "")
    check(jsonString("a\n\t\u0000\"") == "\"a\\n\\t\\u0000\\\"\"")
    val csv = export.serialize(ExportFormat.CSV)
    val json = export.serialize(ExportFormat.JSON)
    check(!csv.contains("199.0") && !json.contains("199.0"))
    if (args.isNotEmpty()) {
        File(args[0], "fixture.csv").writeText(csv, Charsets.UTF_8)
        File(args[0], "fixture.json").writeText(json, Charsets.UTF_8)
    }
    println("PASS: strict device selection, dashboard migration, visibility, reorder, reset, range bounds, schema invariants, safe CSV/JSON escaping, status/zero and export scope")
    println("PASS: DST, missing/zero readings, invalid BPM, duplicate/conflicting timestamps, chart gaps/decimation, daily activity history and capability/stale-request checks")
}
