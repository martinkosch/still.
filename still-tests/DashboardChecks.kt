// SPDX-License-Identifier: AGPL-3.0-or-later
package org.still.companion

import java.io.File
import java.time.*

fun main(args: Array<String>) {
    val zone = ZoneId.of("Europe/Berlin")
    val today = LocalDate.of(2026,12,1)
    val now = today.atTime(12,0).atZone(zone).toEpochSecond()
    val weather = DashboardWeatherInput(now-60,281,278,277,283,0,12.4,801,
        today.atTime(8,0).atZone(zone).toEpochSecond(),today.atTime(16,30).atZone(zone).toEpochSecond(),
        listOf(DashboardHour(now+1800,282,null,0,0.0),DashboardHour(now+5400,283,280,null,null),
            DashboardHour(now+7200,280,null,null,null),DashboardHour(now+7200,281,null,null,null)),today,zone.id)
    val start=today.minusDays(1).atTime(23,0).atZone(zone).toInstant().toEpochMilli()
    val end=today.atTime(7,0).atZone(zone).toInstant().toEpochMilli()
    val s=SleepSummary(start,end,listOf(SleepSegment(start,start+3600000,SleepStage.LIGHT),SleepSegment(start+3600000,start+5400000,SleepStage.AWAKE),SleepSegment(start+5400000,end,SleepStage.DEEP)))
    val heart=listOf(Point(start,50.0),Point(start+1800000,60.0),Point(start+5400000,70.0),Point(start+3600000,200.0),Point(end,200.0))
    val night=checkNotNull(dashboardNight(s,heart,emptyList(),now*1000,zone))
    check(night.durationMin==450 && night.avgHrBpm==60 && night.hrvMs==null && night.respPerMin==null)
    check(dashboardNight(s.copy(until=now*1000+1),heart,emptyList(),now*1000,zone)==null)
    check(dashboardNight(s.copy(segments=s.segments.dropLast(1)),heart,emptyList(),now*1000,zone)==null)
    val m=dashboardSnapshot(weather,listOf(night),now,zone)
    check("hrv" !in m && "sleep" in m && "nightHistory" in m)
    check(dashboardSnapshot(weather,emptyList(),now,zone).keys==setOf("schema","weather","forecast"))
    check(dashboardSnapshot(weather.copy(observedAt=now-21601),emptyList(),now,zone)==mapOf("schema" to 1))
    check(dashboardSnapshot(weather.copy(observedAt=now+121),emptyList(),now,zone)==mapOf("schema" to 1))
    check(dashboardSnapshot(null,listOf(night,night),now,zone)==mapOf("schema" to 1))
    val out=File(args[0]);out.mkdirs()
    fun save(name:String,w:DashboardWeatherInput?,n:List<DashboardNight>,at:Long=now,z:ZoneId=zone) {
        File(out,"$name.json").writeBytes(encodeDashboardSnapshot(w,n,at,z))
    }
    File(out,"now.txt").writeText(now.toString())
    save("full",weather,listOf(night))
    save("empty",null,emptyList())
    save("partial",weather.copy(feelsK=null,rain=null,wind=null,lowK=null,highK=null,hours=emptyList()),emptyList())
    save("stale",weather.copy(observedAt=now-21601),emptyList())
    save("future",weather.copy(observedAt=now+121),emptyList())
    save("daychange",weather.copy(localDate=today.minusDays(1)),emptyList())
    save("zonechange",weather,emptyList(),z=ZoneId.of("UTC"))
    save("nightonly",null,listOf(night))
    val hrv=checkNotNull(dashboardNight(s,heart,emptyList(),now*1000,zone,listOf(Point(start,45.0),Point(start+1800000,60.0),Point(start+5400000,90.0),Point(start+3600000,999.0))))
    check(hrv.hrvMs==60)
    check(dashboardNight(s,heart,emptyList(),now*1000,zone,listOf(Point(start,45.0)))?.hrvMs==null)
    save("hrv",null,listOf(hrv))
    println("PASS: schema mapping, missing fields, no sleep, awake exclusion, duplicate forecast hours, timezone/day change, stale/future data, exact UTF-8 bytes")
}
