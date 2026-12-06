// SPDX-License-Identifier: AGPL-3.0-or-later
package org.still.companion

import java.time.LocalDate
import java.time.Instant
import java.io.File
import java.time.ZoneId

fun main(args: Array<String>) {
    // Notification values stay scoped to the current day and selected watch.
    val notificationRange = Range(100_000L, 10_000_000L)
    val notificationSamples = listOf(
        ActivityRecord(99_999,60,99), ActivityRecord(100_000,60,10),
        ActivityRecord(100_000,60,10), ActivityRecord(200_000,60,0),
        ActivityRecord(300_000,60,2), ActivityRecord(300_000,60,3),
        ActivityRecord(400_000,70,20), ActivityRecord(9_000_000,65,100))
    val intensity = listOf(Point(100_000,0.0),Point(200_000,20.0),Point(200_000,21.0),Point(500_000,38.0),Point(9_000_000,99.0))
    val pai = listOf(Point(100_000,0.0),Point(200_000,4.0),Point(500_000,12.0),Point(500_001,-1.0),Point(9_000_000,99.0))
    val resting = listOf(Point(99_999,50.0),Point(100_000,58.0),Point(200_000,0.0),Point(500_000,55.0),Point(500_001,255.0),Point(9_000_000,70.0))
    val workouts = listOf(NotificationWorkout(40_000,160_000),NotificationWorkout(100_000,160_000),NotificationWorkout(140_000,220_000),NotificationWorkout(300_000,420_000),NotificationWorkout(300_000,420_000),NotificationWorkout(500_000,9_000_000),NotificationWorkout(70_000,90_000),NotificationWorkout(500_000,400_000))
    val notificationDay = notificationDaily(notificationSamples,intensity,pai,resting,workouts,notificationRange,6_000_000)
    check(notificationDay == NotificationDaily(30,38,12.0,240_000,55,latestBpm=70,averageBpm=190.0/3,latestBpmAt=400_000))
    check(notificationDaily(emptyList(),emptyList(),emptyList(),emptyList(),emptyList(),notificationRange,6_000_000) == NotificationDaily())
    check(notificationDaily(listOf(ActivityRecord(100_000,null,0)),listOf(Point(100_000,0.0)),listOf(Point(100_000,0.0)),emptyList(),emptyList(),notificationRange,6_000_000) == NotificationDaily(0,0,0.0))
    check(notificationDaily(emptyList(),emptyList(),listOf(Point(100_000,5.0),Point(200_000,6.0),Point(200_000,7.0)),emptyList(),emptyList(),notificationRange,6_000_000).paiToday==5.0)
    check(notificationWorkoutMillis(listOf(NotificationWorkout(50_000,120_000)),notificationRange,6_000_000)==20_000L)
    check(notificationWorkoutMillis(listOf(NotificationWorkout(500_000,9_000_000)),notificationRange,6_000_000)==null)
    check(notificationDeviceId(WatchSelection("A"),listOf("B"))==null)
    check(notificationDeviceId(WatchSelection("B"),listOf("A","B"))=="B")
    check(notificationDeviceId(WatchSelection(needsChoice=true),listOf("B"))==null)
    check(notificationDeviceId(WatchSelection(),listOf("A","B"))==null)
    check(notificationDeviceId(WatchSelection(),listOf("B"))=="B")
    val fullNotification = notificationValues(NotificationDaily(6842,38,12.0,2_040_000,55,462,64,48.0,latestBpmAt=100_000),82,java.util.Locale.US,now=200_000)
    check(fullNotification.map { it.value } == listOf("6,842","7h 42m","38","34","55","12","48","64","82"))
    check(collapsedNotificationValues(NotificationLayout.decode().values(fullNotification)).map { it.metric } ==
        listOf(NotificationMetric.STEPS,NotificationMetric.SLEEP,NotificationMetric.INTENSITY))
    check(collapsedNotificationValues(notificationValues(null,82,java.util.Locale.US)).isEmpty())
    check(notificationValues(NotificationDaily(0,0,0.0),0,java.util.Locale.GERMANY).map { it.value }==listOf("0","0","0","0"))
    check(notificationValues(NotificationDaily(steps=6842,workoutMillis=30_000),-1,java.util.Locale.GERMANY).map { it.value }==listOf("6.842","<1"))
    check(notificationValues(null,101,java.util.Locale.US).isEmpty())
    check(BATTERY_UNIT=="\u00a0%")
    val localZone = ZoneId.of("Europe/Berlin")
    val notificationBeforeMidnight = Instant.parse("2026-12-01T22:59:59Z").toEpochMilli()
    check(notificationDayKey("A",notificationBeforeMidnight,localZone).date==LocalDate.of(2026,12,1))
    check(notificationDayKey("A",notificationBeforeMidnight+1000,localZone).date==LocalDate.of(2026,12,2))
    check(notificationDayKey("A",notificationBeforeMidnight+1000,ZoneId.of("UTC")).date==LocalDate.of(2026,12,1))
    println("PASS: notification daily PAI, resting rate, overlapping and midnight workouts, missing/zero, future/conflict exclusion, watch selection and formatting")
    // Workout selection must share one exact timestamp across all metrics, including sparse data.
    val workoutRange = Range(1000L, 200_001L)
    val h = WorkoutField.HEART; val speed = WorkoutField.SPEED; val elevation = WorkoutField.ELEVATION
    val frames = workoutFrames(listOf(
        WorkoutSample(1000,0,mapOf(h to 80.0, speed to 0.0, elevation to -12.0)),
        WorkoutSample(6000,0,mapOf(h to 95.0)),
        WorkoutSample(6000,0,mapOf(speed to 2.5, elevation to -20_000.0)),
        WorkoutSample(6000,0,mapOf(h to 96.0)), // conflicting HR, speed still usable
        WorkoutSample(11000,0,mapOf(h to 110.0,speed to 3.0)),
        WorkoutSample(21000,1,mapOf(h to 120.0,speed to -1.0,elevation to Double.NaN)),
        WorkoutSample(190000,1,mapOf(h to 85.0,elevation to 15.0)),
        WorkoutSample(200002,1,mapOf(h to 99.0)),
        WorkoutSample(999,0,mapOf(h to 99.0)),
        WorkoutSample(22000,1,mapOf(h to 0.0,speed to -1.0,elevation to -20_000.0))
    ),workoutRange)
    check(frames.map { it.at } == listOf(1000L,6000L,11000L,21000L,22000L,190000L))
    check(frames[0].values[speed] == 0.0 && frames[0].values[elevation] == -12.0)
    check(frames[1].values == mapOf(speed to 2.5))
    check(selectWorkoutFrame(frames,workoutRange,6500).frame?.values == mapOf(speed to 2.5))
    check(selectWorkoutFrame(frames,workoutRange,100000) == WorkoutSelection(100000,null))
    check(selectWorkoutFrame(frames,workoutRange,21000).frame?.values == mapOf(h to 120.0))
    check(selectWorkoutFrame(frames,workoutRange,22000) == WorkoutSelection(22000,null))
    val emptyGap=workoutFrames(listOf(WorkoutSample(1000,0,mapOf(h to 80.0)),WorkoutSample(2000,0,emptyMap()),WorkoutSample(3000,0,mapOf(h to 90.0))),workoutRange)
    check(workoutChartSegments(emptyGap,h,workoutRange).map { it.single().at } == listOf(1000L,3000L))
    check(workoutFrames(listOf(WorkoutSample(1000,0,emptyMap())),workoutRange).isEmpty())
    check(rangeThrough(Range(1000,2000),1499) == Range(1000,1500))
    check(rangeThrough(Range(1000,2000),3000) == Range(1000,2000))
    val hrSegments = workoutChartSegments(frames,h,workoutRange)
    check(hrSegments.map { it.single().at } == listOf(1000L,11000L,21000L,190000L))
    val boundary = workoutFrames(listOf(WorkoutSample(1000,0,mapOf(h to 100.0)),WorkoutSample(1000,1,mapOf(speed to 0.0))),workoutRange)
    check(boundary.single().segment == null && boundary.single().values.size == 2)
    check(adjacentWorkoutFrame(frames,6000,1)?.at == 11000L)
    check(adjacentWorkoutFrame(frames,6000,-1)?.at == 1000L)
    check(adjacentWorkoutFrame(frames,100000,1)?.at == 190000L && adjacentWorkoutFrame(frames,100000,-1)?.at == 21000L)
    check(adjacentWorkoutFrame(frames,1000,-1)==null && adjacentWorkoutFrame(frames,190000,1)==null)
    val fragmented=(0 until 5000).map { i->WorkoutFrame(1000L+i*1000L,i,mapOf(h to (70+i%100).toDouble())) }
    val fragmentedChart=workoutChartSegments(fragmented,h,Range(1000,5_001_000))
    check(fragmentedChart.sumOf { it.size } <= 3210 && fragmentedChart.all { it.size==1 })
    val details=WorkoutDetail(WorkoutRecord(1,"Run",1000,200000),frames,Availability.AVAILABLE)
    check(details.charts.keys==setOf(h,speed,elevation) && details.charts.getValue(speed).min==0.0)
    check(listOf(-1,0,101,255).all { stressValue(it)==null } && stressValue(1)==1.0 && stressValue(100)==100.0)
    check(workoutElapsed(3_661_000)=="1:01:01" && workoutElapsed(65_000)=="1:05")
    check(runCatching { WorkoutRecord(1,"Incomplete",2000,2000) }.isFailure)
    println("PASS: workout exact-time selection, conflicting and missing fields, segment gaps, zero speed, below-sea-level elevation, stress bounds")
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
    val huaweiScreens = setOf("pref_screen_health", "pref_screen_notifications")
    check(DeviceShortcut.HEALTH.availableScreen(huaweiScreens::contains) == "pref_screen_health")
    check(DeviceShortcut.CALLS.availableScreen(huaweiScreens::contains) == "pref_screen_notifications")
    check(DeviceShortcut.CALENDAR.availableScreen(huaweiScreens::contains) == null)
    val zeppScreens = setOf("pref_screen_heartrate_monitoring", "pref_screen_calls_and_notifications", "pref_screen_calendar")
    check(DeviceShortcut.HEALTH.availableScreen(zeppScreens::contains) == "pref_screen_heartrate_monitoring")
    check(DeviceShortcut.CALLS.availableScreen(zeppScreens::contains) == "pref_screen_calls_and_notifications")
    check(DeviceShortcut.CALENDAR.availableScreen(zeppScreens::contains) == "pref_screen_calendar")
    println("PASS: device status, pairing, settings groups, and capability-specific shortcut keys")
    val other = disconnected.copy(id="other")
    check(reconcileWatchSelection(WatchSelection(), listOf(other, connected)).id == connected.id)
    check(reconcileWatchSelection(WatchSelection(other.id), listOf(connected,other)).id == other.id)
    val removed = reconcileWatchSelection(WatchSelection(connected.id), listOf(other))
    check(removed.id == null && removed.needsChoice)
    check(reconcileWatchSelection(removed, listOf(other)) == removed)
    check(reconcileWatchSelection(removed, emptyList()) == removed)
    check(reconcileWatchSelection(WatchSelection(), emptyList()) == WatchSelection())
    check(reportedFetchEnd(0,100) == null && reportedFetchEnd(101,100) == null && reportedFetchEnd(100,100) == 100L)
    val pending = PendingConnection(connected.id, ConnectionRequest.SYNC, 10L)
    val baseline = connected.copy(lastFetchEnd=10L)
    check(!pending.observed(baseline) && pending.observed(baseline.copy(busy=true)) && pending.observed(baseline.copy(lastFetchEnd=11L)))
    check(pending.outcome(disconnected) == ConnectionObservation.INTERRUPTED && pending.outcome(null) == ConnectionObservation.INTERRUPTED && pending.outcome(other) == ConnectionObservation.INTERRUPTED)
    check(pending.outcome(baseline.copy(lastFetchEnd=null)) == ConnectionObservation.WAITING)
    check(pending.outcome(baseline.copy(lastFetchEnd=9L)) == ConnectionObservation.WAITING)
    check(!PendingConnection(connected.id, ConnectionRequest.RECONNECT,null).observed(disconnected))
    check(PendingConnection(connected.id, ConnectionRequest.RECONNECT,null).observed(disconnected.copy(connection=Connection.CONNECTING)))
    check(!PendingConnection(connected.id, ConnectionRequest.DISCONNECT,null).observed(connected))
    check(PendingConnection(connected.id, ConnectionRequest.DISCONNECT,null).observed(disconnected))
    println("PASS: persistent selection reconciliation, explicit reselection after removal, fetch-end validation and pending request observation")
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
    check(DashboardLayout.decode("HRV,STEPS,SLEEP,OXYGEN,RESPIRATION,STRESS").order == dashboardMetrics)
    val migrated = DashboardLayout.decode("STEPS,BOGUS,STEPS,HRV,TEMPERATURE", "TEMPERATURE,HRV,UNKNOWN", false)
    val pinnedOrder = listOf(Metric.HEART, Metric.RESTING, Metric.STEPS, Metric.PHONE_STEPS, Metric.HRV)
    check(migrated.order == pinnedOrder + dashboardMetrics.filterNot { it in pinnedOrder })
    check(migrated.hidden == setOf(Metric.HRV) && !migrated.showNight)
    check(migrated.toggle(Metric.TEMPERATURE) == migrated)
    check(Metric.HEART !in migrated.toggle(Metric.HEART).visible)
    check(migrated.toggle(Metric.HRV).visible == migrated.order)
    check(migrated.move(Metric.HEART, -1) == migrated)
    check(migrated.move(Metric.STEPS, 3) == migrated)
    check(migrated.move(Metric.HRV, -1).order[3] == Metric.HRV)
    check(migrated.night(true).showNight)
    val reordered = migrated.move(Metric.HEART, 1).toggle(Metric.HEART)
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
        Metric.STRESS to Reading(Availability.AVAILABLE, 42.0, spring.from + 60_000, "Watch stress samples (latest per day)"),
        Metric.TEMPERATURE to Reading(Availability.AVAILABLE, -0.5, spring.from + 60_000, "=synthetic_formula"),
        Metric.WRIST_TEMPERATURE to Reading(Availability.AVAILABLE, 32.5, spring.from + 60_000, "Watch wrist skin temperature"),
        Metric.SLEEP_SCORE to Reading(Availability.AVAILABLE, 85.0, spring.from + 60_000, "Watch sleep score estimate"),
        Metric.PAI to Reading(Availability.AVAILABLE, 0.0, spring.from + 60_000, "Watch PAI total"),
        Metric.INTENSITY to Reading(Availability.AVAILABLE, 30.0, spring.from + 60_000, "Watch PAI intensity minutes"),
        Metric.VO2 to Reading(Availability.AVAILABLE, 42.5, spring.from + 60_000, "Watch workout VO2 max estimate")),
        heart = listOf(Point(spring.from + 60_000, 199.0)))
    val second = Daily(selection.last, next, mapOf(Metric.HEART to Reading(Availability.MISSING)))
    val export = HealthExport("AMAZFITACTIVE2ROUND", selection, created, listOf(first, second))
    check(export.rowCount == 28 && export.recordedCount == 10 && export.errorCount == 1)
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
    // Vitals reference excludes the current and future dates, and uses one value per prior night.
    val nightDay=LocalDate.of(2026,11,30)
    val nightEnd=dayRange(nightDay,zone).from+7*3_600_000L
    val nightStart=nightEnd-8*3_600_000L
    val testNight=SleepSummary(nightStart,nightEnd,listOf(
        SleepSegment(nightStart,nightStart+3*3_600_000L,SleepStage.LIGHT),
        SleepSegment(nightStart+3*3_600_000L,nightStart+4*3_600_000L,SleepStage.AWAKE),
        SleepSegment(nightStart+4*3_600_000L,nightEnd,SleepStage.UNCLASSIFIED)))
    val pulse=listOf(Point(nightStart,54.0),Point(nightStart+30*60_000L,58.0),Point(nightStart+60*60_000L,56.0),
        Point(nightStart+3*3_600_000L,220.0),Point(nightEnd,230.0),Point(nightStart+60*60_000L,56.0))
    val overnight=nightlyValues(testNight,mapOf(Metric.HEART to pulse,Metric.HRV to listOf(Point(nightStart,42.0)),
        Metric.OXYGEN to listOf(Point(nightStart,0.0),Point(nightEnd-1,98.0)),Metric.WRIST_TEMPERATURE to listOf(Point(nightStart,31.0))))
    check(overnight[Metric.HEART]==NightValue(56.0,3) && overnight[Metric.SLEEP]?.value==420.0)
    check(overnight[Metric.OXYGEN]==NightValue(98.0,1) && overnight[Metric.WRIST_TEMPERATURE]==null)
    check(overnight[Metric.HRV]==NightValue(42.0,1))
    check(recordedSleepEfficiency(testNight)==87.5 && recordedAwakenings(testNight)==1)
    val gapNight=testNight.copy(segments=testNight.segments.drop(1))
    check(recordedSleepEfficiency(gapNight)==null && recordedAwakenings(gapNight)==null)
    check(Metric.SLEEP !in nightlyValues(gapNight,emptyMap()))
    val prior=(1..28).associate { n -> nightDay.minusDays(n.toLong()) to mapOf(Metric.HEART to NightValue(40.0+n,3)) }
    val summary=buildVitals(nightDay,prior+(nightDay to overnight)+(nightDay.plusDays(1) to mapOf(Metric.HEART to NightValue(200.0,4))),testNight)
    val nowDate=LocalDate.of(2026,11,30)
    check(confirmedProfile(null,null,null,null,nowDate)==ReferenceProfile())
    check(confirmedProfile("2000-01-01","0",null,null,nowDate)==ReferenceProfile())
    val reviewed=confirmedProfile("1986-12-01","1","1986-12-01","1",nowDate)
    check(reviewed.ageAt(nowDate)==39 && reviewed.ageAt(nowDate.plusDays(1))==40)
    check(friendReference(reviewed,nowDate)==FriendReference(30,ReferenceSex.MALE,31.3,38.6,46.5))
    check(friendReference(reviewed,nowDate.plusDays(1))==FriendReference(40,ReferenceSex.MALE,28.4,34.8,41.8))
    check(confirmedProfile("1986-12-01","0","1986-12-01","1",nowDate).sex==null)
    check(confirmedProfile("1986-12-02","1","1986-12-01","1",nowDate).birth==null)
    check(parseProfileBirth("2026-12-01",nowDate)==null && parseProfileBirth("2000-02-30",nowDate)==null)
    check(parseReferenceSex("2")==null && parseReferenceSex(null)==null)
    check(friendReference(ReferenceProfile(LocalDate.of(2007,1,1),ReferenceSex.MALE),nowDate)==null)
    check(friendReference(ReferenceProfile(LocalDate.of(1936,1,1),ReferenceSex.FEMALE),nowDate)==null)
    check(friendReference(ReferenceProfile(LocalDate.of(1937,1,1),ReferenceSex.FEMALE),nowDate)==FriendReference(80,ReferenceSex.FEMALE,12.8,15.1,17.2))
    for (sex in ReferenceSex.entries) for (age in 20..89) {
        val ref=friendReference(ReferenceProfile(nowDate.minusYears(age.toLong()),sex),nowDate)!!
        check(ref.ageFrom==age/10*10 && ref.p25<ref.median && ref.median<ref.p75)
    }
    check(sleepGuidance(null)==null && sleepGuidance(17)==null && sleepGuidance(18)?.hours=="7 or more hours")
    check(sleepGuidance(60)?.hours=="7 or more hours" && sleepGuidance(61)?.hours=="7–9 hours" && sleepGuidance(64)?.hours=="7–9 hours" && sleepGuidance(65)?.hours=="7–8 hours")
    check(summary.history.size==29 && nightDay.plusDays(1) !in summary.history)
    val historical=vitalHistory(summary,Metric.HEART,zone)
    check(historical.size==29 && historical.last().at==dayRange(nightDay,zone).from && historical.last().value==overnight.getValue(Metric.HEART).value)
    check(vitalHistory(summary,Metric.PAI,zone).isEmpty())
    println("PASS: explicitly reviewed profile, exact birthdays and FRIEND decades, absent/changed demographics, adult sleep age groups, matching overnight chart points")
    val personal=summary.values.single{it.metric==Metric.HEART}.typical!!
    check(personal.nights==28 && personal.median==54.5 && personal.low==43.7 && personal.high==65.3)
    check(personal.relation(56.0)=="Typical" && personal.relation(30.0)=="Below usual")
    check(typicalRange(List(13){50.0})==null && typicalRange(List(14){50.0})?.relation(50.0)=="Typical")
    check(summary.values.single{it.metric==Metric.HRV}.typical==null)
    check(validWristTemperature(0.0)==null && validWristTemperature(32.4)==32.4 && validSleepScore(0)==null)
    check(validPai(0.0)==0.0 && validPai(Double.NaN)==null && intensityMinutes(20,5)==25.0 && intensityMinutes(-1,5)==null)
    check(!WorkoutExtra.VO2.valid(0.0) && WorkoutExtra.VO2.valid(45.0) && !WorkoutExtra.AEROBIC.valid(6.0) && !WorkoutExtra.AEROBIC.valid(0.0))
    check(WorkoutExtra.PACE.display(300.0)=="5:00 /km")
    println("PASS: main-sleep reference, asleep-only samples, minimum nights, percentiles, exclusions, sparse sensor samples, efficiency, interruptions and workout field validation")
    println("PASS: strict device selection, dashboard migration, visibility, reorder, reset, range bounds, schema invariants, safe CSV/JSON escaping, status/zero and export scope")
    println("PASS: DST, missing/zero readings, invalid BPM, duplicate/conflicting timestamps, chart gaps/decimation, daily activity history and capability/stale-request checks")
}
