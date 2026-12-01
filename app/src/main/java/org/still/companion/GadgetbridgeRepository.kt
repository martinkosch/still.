// SPDX-License-Identifier: AGPL-3.0-or-later
package org.still.companion

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import nodomain.freeyourgadget.gadgetbridge.GBApplication
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice
import nodomain.freeyourgadget.gadgetbridge.model.ActivityKind
import nodomain.freeyourgadget.gadgetbridge.model.RecordedDataTypes
import nodomain.freeyourgadget.gadgetbridge.model.SleepSession
import nodomain.freeyourgadget.gadgetbridge.model.TimeSample
import nodomain.freeyourgadget.gadgetbridge.devices.TimeSampleProvider
import nodomain.freeyourgadget.gadgetbridge.model.weather.Weather
import java.time.Instant

/** A thin read-only view over the existing Gadgetbridge database and device service. */
class GadgetbridgeRepository : StillRepository {
    private fun devices() = GBApplication.app().deviceManager.devices.toList()
    private fun watch(device: GBDevice): Watch {
        val state = when {
            device.isInitialized -> Connection.CONNECTED
            device.isConnecting -> Connection.CONNECTING
            device.isConnected -> Connection.INITIALIZING
            else -> Connection.DISCONNECTED
        }
        return Watch(device.address, device.aliasOrName, state,
            device.getBatteryLevel(0).takeIf { it in 0..100 },
            canSync = device.isInitialized && !device.isBusy && device.deviceCoordinator.supportsDataFetching(device),
            canReconnect = !device.isConnected && !device.isConnecting && !device.isBusy)
    }

    override suspend fun load(request: Request): Snapshot {
        // DeviceManager's list is maintained on the main thread. Copy it before DB work.
        val (device, watches) = withContext(Dispatchers.Main.immediate) {
            val all = devices()
            val selected = all.firstOrNull { it.address == request.deviceId }
                ?: all.firstOrNull { it.isInitialized } ?: all.firstOrNull()
            selected to all.map(::watch)
        }
        val range = dayRange(request.day, request.zone)
        val selected = watches.firstOrNull { it.id == device?.address }
        if (device == null) return Snapshot(watches, null, Daily(request.day, range),
            backendNote = "Pair your watch in Device. Existing Gadgetbridge setup and authentication are available there.")
        return withContext(Dispatchers.IO) {
            GBApplication.acquireDbReadOnly().use { db ->
                val dao = db.daoSession
                val c = device.deviceCoordinator
                val span = periodRange(request.day, request.period, request.zone)
                val readings = mutableMapOf<Metric, Reading>()
                var heart = emptyList<Point>()
                val activitySupported = c.supportsActivityTracking(device)
                try {
                    if (activitySupported) {
                        val provider = c.getSampleProvider(device, dao)
                        val records = provider?.getAllActivitySamples((range.from / 1000).toInt(), ((range.until - 1) / 1000).toInt()).orEmpty()
                            .map { sample -> ActivityRecord(sample.timestamp * 1000L,
                                sample.heartRate.takeIf { sample.kind != ActivityKind.NOT_WORN && it in 1..254 },
                                sample.steps.takeIf { sample.kind != ActivityKind.NOT_WORN && it >= 0 }) }
                        val (r, h) = readingsForActivity(records, range)
                        readings.putAll(r)
                        if (!c.supportsStepCounter(device)) readings[Metric.STEPS] = Reading(Availability.UNSUPPORTED)
                        if (!c.supportsHeartRateMeasurement(device)) readings[Metric.HEART] = Reading(Availability.UNSUPPORTED)
                        heart = if (c.supportsHeartRateMeasurement(device)) h else emptyList()
                    } else {
                        readings[Metric.HEART] = Reading(Availability.UNSUPPORTED)
                        readings[Metric.STEPS] = Reading(Availability.UNSUPPORTED)
                    }
                } catch (e: CancellationException) { throw e }
                  catch (_: Exception) {
                    readings[Metric.HEART] = Reading(Availability.ERROR)
                    readings[Metric.STEPS] = Reading(Availability.ERROR)
                }
                // Provider capabilities are upstream declarations, not hardware-test results.
                val sources = listOf(
                    metricSeries(Metric.RESTING, c.supportsHeartRateRestingMeasurement(device), span,
                        "Watch resting-heart-rate samples", { c.getHeartRateRestingSampleProvider(device, dao) }) { it.heartRate.toDouble().takeIf { v -> v in 1.0..254.0 } },
                    metricSeries(Metric.HRV, c.supportsHrvMeasurement(device), span,
                        "Watch HRV samples (latest per day)", { c.getHrvValueSampleProvider(device, dao) }) { it.value.toDouble().takeIf { v -> v > 0 } },
                    metricSeries(Metric.OXYGEN, c.supportsSpo2(device), span,
                        "Watch SpO₂ samples", { c.getSpo2SampleProvider(device, dao) }) { it.spo2.toDouble().takeIf { v -> v in 1.0..100.0 } },
                    metricSeries(Metric.RESPIRATION, c.supportsRespiratoryRate(device) || c.supportsSleepRespiratoryRate(device), span,
                        "Watch respiratory-rate samples (may be sleep only)", { c.getRespiratoryRateSampleProvider(device, dao) }) { it.respiratoryRate.toDouble().takeIf { v -> v.isFinite() && v > 0 } }
                )
                val trends = sources.map { s ->
                    readings[s.metric] = reading(s, range)
                    dailyTrend(s, span, request)
                }.toMutableList()
                // Temperature providers may expose absolute values; do not imply a deviation from a baseline.
                readings[Metric.TEMPERATURE] = Reading(if (c.supportsTemperatureMeasurement(device)) Availability.UNVERIFIED else Availability.UNSUPPORTED)
                var sleep: SleepSummary? = null
                try {
                    if (c.supportsSleepMeasurement(device)) {
                        val sessions = c.getSleepSessionProvider(device, dao)
                            .getSleepSessionsEndingIn((span.from / 1000 - 1).toInt(), ((span.until - 1) / 1000).toInt())
                            .filter { it.endTime in span && it.totalSleepDuration > 0 }
                        val byDay = sessions.groupBy { Instant.ofEpochMilli(it.endTime).atZone(request.zone).toLocalDate() }
                        // Prefer the longest session ending on that local date; exclude naps from this metric.
                        val main = byDay.mapValues { (_, entries) -> entries.maxBy { it.totalSleepDuration } }
                        val night = main[request.day]
                        readings[Metric.SLEEP] = night?.let { Reading(Availability.AVAILABLE, it.totalSleepDuration / 60.0, it.endTime, "Longest upstream sleep session ending on selected date; watch/provider estimate") } ?: Reading(Availability.MISSING)
                        sleep = night?.let(::sleepSummary)
                        val points = main.entries.sortedBy { it.key }.map { (date, session) -> Point(dayRange(date, request.zone).from, session.totalSleepDuration / 60.0) }
                        trends += Trend(Metric.SLEEP, span, points, if (points.isEmpty()) Availability.MISSING else Availability.AVAILABLE, "Longest sleep session per wake date; provider estimates")
                    } else {
                        readings[Metric.SLEEP] = Reading(Availability.UNSUPPORTED)
                        trends += Trend(Metric.SLEEP, span, availability = Availability.UNSUPPORTED)
                    }
                } catch (e: CancellationException) { throw e }
                  catch (_: Exception) {
                    readings[Metric.SLEEP] = Reading(Availability.ERROR)
                    trends += Trend(Metric.SLEEP, span, availability = Availability.ERROR)
                }
                val weather = Weather.getWeatherSpec()?.takeIf { it.timestamp > 0 }?.let {
                    LocalWeather(it.location, it.currentCondition,
                        it.currentTemp.takeIf { k -> k in 180..350 }?.let { k -> k - 273.15 }, it.timestamp * 1000L)
                }
                Snapshot(watches, selected, Daily(request.day, range, readings, heart, sleep), trends, weather = weather)
            }
        }
    }

    private data class Series(val metric: Metric, val values: List<Point>, val status: Availability, val source: String)

    private fun <T : TimeSample> metricSeries(metric: Metric, supported: Boolean, range: Range,
        source: String, provider: () -> TimeSampleProvider<out T>?, value: (T) -> Double?): Series {
        if (!supported) return Series(metric, emptyList(), Availability.UNSUPPORTED, source)
        return try {
            val p = provider() ?: return Series(metric, emptyList(), Availability.UNVERIFIED, source)
            val points = p.getAllSamples(range.from, range.until - 1).mapNotNull { sample ->
                value(sample)?.takeIf { it.isFinite() && sample.timestamp in range }?.let { Point(sample.timestamp, it) }
            }.sortedBy { it.at }
            Series(metric, points, if (points.isEmpty()) Availability.MISSING else Availability.AVAILABLE, source)
        } catch (e: CancellationException) { throw e }
          catch (_: Exception) { Series(metric, emptyList(), Availability.ERROR, source) }
    }

    private fun reading(series: Series, range: Range): Reading {
        val latest = series.values.lastOrNull { it.at in range }
        return latest?.let { Reading(Availability.AVAILABLE, it.value, it.at, series.source) }
            ?: Reading(if (series.status == Availability.AVAILABLE) Availability.MISSING else series.status)
    }

    private fun dailyTrend(series: Series, range: Range, request: Request): Trend {
        val points = series.values.groupBy { Instant.ofEpochMilli(it.at).atZone(request.zone).toLocalDate() }
            .entries.sortedBy { it.key }.map { (date, samples) -> Point(dayRange(date, request.zone).from, samples.last().value) }
        return Trend(series.metric, range, points, series.status, "Latest valid sample per local day · ${series.source}")
    }

    private fun sleepSummary(session: SleepSession): SleepSummary? {
        val segments = session.stages.mapNotNull { stage ->
            val kind = when(stage.kind) {
                ActivityKind.AWAKE_SLEEP -> SleepStage.AWAKE
                ActivityKind.REM_SLEEP -> SleepStage.REM
                ActivityKind.LIGHT_SLEEP -> SleepStage.LIGHT
                ActivityKind.DEEP_SLEEP -> SleepStage.DEEP
                else -> null // Do not assign an unknown stage to a known stage.
            }
            kind?.takeIf { stage.endTime > stage.startTime }?.let { SleepSegment(stage.startTime, stage.endTime, it) }
        }
        return if (segments.isEmpty()) null else SleepSummary(session.startTime, session.endTime, segments)
    }

    override suspend fun sync(deviceId: String): String = withContext(Dispatchers.Main.immediate) {
        val device = devices().firstOrNull { it.address == deviceId } ?: return@withContext "Watch no longer available."
        if (!watch(device).canSync) return@withContext "Watch is not ready to synchronize."
        GBApplication.deviceService(device).onFetchRecordedData(RecordedDataTypes.TYPE_SYNC)
        "Synchronization requested. Recorded measurements will update when the backend reports new data."
    }

    override suspend fun reconnect(deviceId: String): String = withContext(Dispatchers.Main.immediate) {
        val device = devices().firstOrNull { it.address == deviceId } ?: return@withContext "Watch no longer available."
        if (!watch(device).canReconnect) return@withContext "Watch is already connected, busy, or connecting."
        GBApplication.deviceService(device).connect()
        "Connection requested. Check the reported device status."
    }
}
