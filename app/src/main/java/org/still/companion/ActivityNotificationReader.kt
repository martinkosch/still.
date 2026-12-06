// SPDX-License-Identifier: AGPL-3.0-or-later
package org.still.companion

import kotlinx.coroutines.CancellationException
import nodomain.freeyourgadget.gadgetbridge.GBApplication
import nodomain.freeyourgadget.gadgetbridge.database.DBHelper
import nodomain.freeyourgadget.gadgetbridge.devices.TimeSampleProvider
import nodomain.freeyourgadget.gadgetbridge.entities.BaseActivitySummaryDao
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice
import nodomain.freeyourgadget.gadgetbridge.model.TemperatureSample
import nodomain.freeyourgadget.gadgetbridge.model.TimeSample
import java.util.Date

internal fun notificationMetrics(device: GBDevice?, phone: Boolean): Set<NotificationMetric> = buildSet {
    if (phone) add(NotificationMetric.PHONE_STEPS)
    if (device == null) return@buildSet
    val coordinator = device.deviceCoordinator
    val activity = coordinator.supportsActivityTracking(device)
    if (activity && coordinator.supportsStepCounter(device)) add(NotificationMetric.STEPS)
    if (activity && coordinator.supportsHeartRateMeasurement(device)) {
        add(NotificationMetric.PULSE)
        add(NotificationMetric.AVERAGE_PULSE)
    }
    if (coordinator.supportsSleepMeasurement(device)) add(NotificationMetric.SLEEP)
    if (coordinator.supportsSleepScore(device)) add(NotificationMetric.SLEEP_SCORE)
    if (coordinator.supportsStressMeasurement(device)) add(NotificationMetric.STRESS)
    if (coordinator.supportsHeartRateRestingMeasurement(device)) add(NotificationMetric.RESTING)
    if (coordinator.supportsHrvMeasurement(device)) add(NotificationMetric.HRV)
    if (coordinator.supportsSpo2(device)) add(NotificationMetric.OXYGEN)
    if (coordinator.supportsRespiratoryRate(device) || coordinator.supportsSleepRespiratoryRate(device)) add(NotificationMetric.RESPIRATION)
    if (coordinator.supportsTemperatureMeasurement(device)) add(NotificationMetric.WRIST_TEMPERATURE)
    if (coordinator.supportsPai(device)) {
        add(NotificationMetric.PAI)
        if (coordinator.supportsPaiTime(device)) add(NotificationMetric.INTENSITY)
    }
    if (coordinator.supportsRecordedActivities(device)) {
        add(NotificationMetric.WORKOUT)
        if (coordinator.supportsVO2Max(device)) add(NotificationMetric.VO2)
    }
    add(NotificationMetric.BATTERY)
}

/** Read the selected watch on today's calendar range without opening workout tracks. */
internal data class NotificationReadResult(val daily: NotificationDaily, val hadError: Boolean = false)

internal fun readNotificationDaily(device: GBDevice, key: NotificationDayKey, now: Long): NotificationReadResult {
    require(device.address == key.deviceId)
    val range = dayRange(key.date, key.zone)
    if (now < range.from) return NotificationReadResult(NotificationDaily())
    val observed = rangeThrough(range, now)
    return GBApplication.acquireDbReadOnly().use { db ->
        val dao = db.daoSession
        val coordinator = device.deviceCoordinator
        val supported = notificationMetrics(device, phone = false)
        val supportsSteps = NotificationMetric.STEPS in supported
        val supportsPulse = NotificationMetric.PULSE in supported
        var hadError = false
        fun <T> read(block: () -> List<T>): List<T> = try { block() }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { hadError = true; emptyList() }
        val intervals = read {
            if (supportsSteps || supportsPulse) {
                val provider = coordinator.getSampleProvider(device, dao) ?: error("Missing activity provider")
                provider.getAllActivitySamples((observed.from / 1000).toInt(), ((observed.until - 1) / 1000).toInt())
                    .map { sample ->
                        val record = watchActivityRecord(sample)
                        record.copy(steps = record.steps.takeIf { supportsSteps }, bpm = record.bpm.takeIf { supportsPulse })
                    }
            } else emptyList()
        }
        // Both metrics come from the same cumulative PAI sample stream. Never sum successive snapshots.
        val paiSamples = read {
            if (NotificationMetric.PAI in supported) {
                val provider = coordinator.getPaiSampleProvider(device, dao) ?: error("Missing PAI provider")
                provider.getAllSamples(observed.from, observed.until - 1)
            } else emptyList()
        }
        val intensity = if (NotificationMetric.INTENSITY in supported) paiSamples.mapNotNull { sample ->
            intensityMinutes(sample.timeModerate, sample.timeHigh)?.let { Point(sample.timestamp, it) }
        } else emptyList()
        val pai = paiSamples.mapNotNull { sample -> validPai(sample.paiToday.toDouble())?.let { Point(sample.timestamp, it) } }
        val resting = read {
            if (NotificationMetric.RESTING in supported) {
                val provider = coordinator.getHeartRateRestingSampleProvider(device, dao) ?: error("Missing resting heart rate provider")
                provider.getAllSamples(observed.from, observed.until - 1).map { Point(it.timestamp, it.heartRate.toDouble()) }
            } else emptyList()
        }
        val hrv = read {
            if (NotificationMetric.HRV in supported) coordinator.getHrvValueSampleProvider(device, dao)
                ?.getAllSamples(observed.from, observed.until - 1).orEmpty().map { Point(it.timestamp, it.value.toDouble()) }
            else emptyList()
        }
        val sleep = read {
            if (NotificationMetric.SLEEP in supported) {
                // Include nearby sessions so overlaps can be resolved the same way as Today.
                val from = (range.from / 1000 - 86_401).coerceAtLeast(Int.MIN_VALUE.toLong() + 86_401).toInt()
                val until = ((range.until - 1) / 1000 + 86_400).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                coordinator.getSleepSessionProvider(device, dao).getSleepSessionsEndingIn(from, until)
                    .map(::sleepSummary).filter { it.until <= now }
            } else emptyList()
        }
        val sleepMinutes = sleepDays(sleep, key.zone)[key.date]?.totalMinutes?.toLong()
        val sessions = read {
            if (NotificationMetric.WORKOUT in supported) {
                val dbId = DBHelper.findDevice(device, dao)?.id ?: error("Missing device")
                // Only completed session metadata, including a session that started yesterday.
                // No workout files, activity tracks or extra sensor requests.
                dao.baseActivitySummaryDao.queryBuilder().where(
                    BaseActivitySummaryDao.Properties.DeviceId.eq(dbId),
                    BaseActivitySummaryDao.Properties.StartTime.lt(Date(observed.until)),
                    BaseActivitySummaryDao.Properties.EndTime.ge(Date(observed.from)),
                    BaseActivitySummaryDao.Properties.EndTime.le(Date(now))
                ).list()
            } else emptyList()
        }
        val workouts = sessions.mapNotNull { summary ->
            val start = summary.startTime?.time ?: return@mapNotNull null
            val end = summary.endTime?.time ?: return@mapNotNull null
            NotificationWorkout(start, end)
        }
        fun <T : TimeSample> latest(metric: NotificationMetric, provider: () -> TimeSampleProvider<out T>?,
                                    value: (T) -> Double?): Pair<NotificationMetric, Double>? {
            if (metric !in supported) return null
            val points = read {
                provider()?.getAllSamples(observed.from, observed.until - 1).orEmpty().mapNotNull { sample ->
                    value(sample)?.let { Point(sample.timestamp, it) }
                }
            }
            return timelinePoints(points, observed).lastOrNull()?.let { metric to it.value }
        }
        val vo2 = if (NotificationMetric.VO2 in supported) timelinePoints(sessions.mapNotNull { row ->
            val at = row.endTime?.time ?: return@mapNotNull null
            workoutVo2(row)?.let { Point(at, it) }
        }, observed).lastOrNull()?.let { NotificationMetric.VO2 to it.value } else null
        val measurements = listOfNotNull(
            latest(NotificationMetric.STRESS, { coordinator.getStressSampleProvider(device, dao) }) { stressValue(it.stress) },
            latest(NotificationMetric.OXYGEN, { coordinator.getSpo2SampleProvider(device, dao) }) { it.spo2.toDouble().takeIf { v -> v in 1.0..100.0 } },
            latest(NotificationMetric.RESPIRATION, { coordinator.getRespiratoryRateSampleProvider(device, dao) }) {
                it.respiratoryRate.toDouble().takeIf { v -> v.isFinite() && v > 0 }
            },
            latest(NotificationMetric.SLEEP_SCORE, { coordinator.getSleepScoreProvider(device, dao) }) { validSleepScore(it.sleepScore) },
            latest(NotificationMetric.WRIST_TEMPERATURE, { coordinator.getTemperatureSampleProvider(device, dao) }) {
                if (it.temperatureType == TemperatureSample.TYPE_SKIN && it.temperatureLocation == TemperatureSample.LOCATION_WRIST)
                    validWristTemperature(it.temperature.toDouble()) else null
            },
            vo2,
        ).toMap()
        val daily = notificationDaily(intervals, intensity, pai, resting, workouts, range, now, sleepMinutes, hrv)
        NotificationReadResult(daily.copy(measurements = measurements), hadError)
    }
}
