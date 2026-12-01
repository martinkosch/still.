// SPDX-License-Identifier: AGPL-3.0-or-later
package org.still.companion

import kotlinx.coroutines.CancellationException
import nodomain.freeyourgadget.gadgetbridge.GBApplication
import nodomain.freeyourgadget.gadgetbridge.database.DBHelper
import nodomain.freeyourgadget.gadgetbridge.entities.BaseActivitySummaryDao
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice
import nodomain.freeyourgadget.gadgetbridge.model.ActivityKind
import java.util.Date

/** Narrow, read-only path: no sleep, workout track parsing, Vitals, network or device-service queries. */
internal data class NotificationReadResult(val daily: NotificationDaily, val hadError: Boolean = false)

internal fun readNotificationDaily(device: GBDevice, key: NotificationDayKey, now: Long): NotificationReadResult {
    require(device.address == key.deviceId)
    val range = dayRange(key.date, key.zone)
    if (now < range.from) return NotificationReadResult(NotificationDaily())
    val observed = rangeThrough(range, now)
    return GBApplication.acquireDbReadOnly().use { db ->
        val dao = db.daoSession
        val coordinator = device.deviceCoordinator
        var hadError = false
        fun <T> read(block: () -> List<T>): List<T> = try { block() }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { hadError = true; emptyList() }
        val intervals = read {
            if (coordinator.supportsActivityTracking(device) && coordinator.supportsStepCounter(device)) {
                val provider = coordinator.getSampleProvider(device, dao) ?: error("Missing activity provider")
                provider.getAllActivitySamples((observed.from / 1000).toInt(), ((observed.until - 1) / 1000).toInt())
                    .filter { it.kind != ActivityKind.NOT_WORN }.map { sample ->
                        ActivityRecord(sample.timestamp * 1000L, sample.heartRate.takeIf { it in 1..254 }, sample.steps.takeIf { it >= 0 })
                    }
            } else emptyList()
        }
        // Both metrics come from the same cumulative PAI sample stream. Never sum successive snapshots.
        val paiSamples = read {
            if (coordinator.supportsPai(device)) {
                val provider = coordinator.getPaiSampleProvider(device, dao) ?: error("Missing PAI provider")
                provider.getAllSamples(observed.from, observed.until - 1)
            } else emptyList()
        }
        val intensity = if (coordinator.supportsPaiTime(device)) paiSamples.mapNotNull { sample ->
            intensityMinutes(sample.timeModerate, sample.timeHigh)?.let { Point(sample.timestamp, it) }
        } else emptyList()
        val pai = paiSamples.mapNotNull { sample -> validPai(sample.paiToday.toDouble())?.let { Point(sample.timestamp, it) } }
        val resting = read {
            if (coordinator.supportsHeartRateRestingMeasurement(device)) {
                val provider = coordinator.getHeartRateRestingSampleProvider(device, dao) ?: error("Missing resting heart rate provider")
                provider.getAllSamples(observed.from, observed.until - 1).map { Point(it.timestamp, it.heartRate.toDouble()) }
            } else emptyList()
        }
        val workouts = read {
            if (coordinator.supportsRecordedActivities(device)) {
                val dbId = DBHelper.findDevice(device, dao)?.id ?: error("Missing device")
                // Only completed session metadata, including a session that started yesterday.
                // No workout files, activity tracks or extra sensor requests.
                dao.baseActivitySummaryDao.queryBuilder().where(
                    BaseActivitySummaryDao.Properties.DeviceId.eq(dbId),
                    BaseActivitySummaryDao.Properties.StartTime.lt(Date(observed.until)),
                    BaseActivitySummaryDao.Properties.EndTime.gt(Date(observed.from)),
                    BaseActivitySummaryDao.Properties.EndTime.le(Date(now))
                ).list().mapNotNull { summary ->
                    val start = summary.startTime?.time ?: return@mapNotNull null
                    val end = summary.endTime?.time ?: return@mapNotNull null
                    NotificationWorkout(start, end)
                }
            } else emptyList()
        }
        NotificationReadResult(notificationDaily(intervals, intensity, pai, resting, workouts, range, now), hadError)
    }
}
