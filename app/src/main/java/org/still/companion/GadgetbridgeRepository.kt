// SPDX-License-Identifier: AGPL-3.0-or-later
package org.still.companion

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext
import nodomain.freeyourgadget.gadgetbridge.GBApplication
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice
import nodomain.freeyourgadget.gadgetbridge.database.DBHelper
import nodomain.freeyourgadget.gadgetbridge.model.DeviceType
import nodomain.freeyourgadget.gadgetbridge.model.ActivityKind
import nodomain.freeyourgadget.gadgetbridge.model.RecordedDataTypes
import nodomain.freeyourgadget.gadgetbridge.model.SleepSession
import nodomain.freeyourgadget.gadgetbridge.model.TimeSample
import nodomain.freeyourgadget.gadgetbridge.devices.TimeSampleProvider
import nodomain.freeyourgadget.gadgetbridge.model.weather.Weather
import nodomain.freeyourgadget.gadgetbridge.util.GBPrefs
import nodomain.freeyourgadget.gadgetbridge.util.GB
import java.time.Instant
import java.util.Date
import nodomain.freeyourgadget.gadgetbridge.entities.BaseActivitySummary
import nodomain.freeyourgadget.gadgetbridge.entities.BaseActivitySummaryDao
import nodomain.freeyourgadget.gadgetbridge.model.ActivitySummaryData
import nodomain.freeyourgadget.gadgetbridge.model.ActivitySummaryEntries
import nodomain.freeyourgadget.gadgetbridge.activities.workouts.entries.ActivitySummarySimpleEntry

/** A thin facade over the existing Gadgetbridge database and device service. */
class GadgetbridgeRepository : StillRepository {
    private fun devices() = GBApplication.app().deviceManager.devices.toList()
    override suspend fun loadWatches(selectedId: String?): List<Watch> {
        val current = withContext(Dispatchers.Main.immediate) { devices().map(::watch) }
        // Upstream DeviceHelper can return an empty list after a DB exception. Confirm an
        // empty inventory or disappearance of the selected watch before forgetting its ID.
        if (current.isEmpty() || (selectedId != null && current.none { it.id == selectedId })) {
            val known = withContext(Dispatchers.IO) {
                GBApplication.acquireDbReadOnly().use { db ->
                    DBHelper.getActiveDevices(db.daoSession).filter { DeviceType.fromName(it.typeName).isSupported }.map { it.identifier }.toSet()
                }
            }
            val latest = withContext(Dispatchers.Main.immediate) { devices().map(::watch) }
            check(known.all { id -> latest.any { it.id == id } }) { "Device inventory not ready" }
            return latest
        }
        return current
    }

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
            canReconnect = !device.isConnected && !device.isConnecting && !device.isBusy,
            actions = watchActions(device), modelCode = device.type.name,
            canDisconnect = (device.isConnected || device.isConnecting) && !device.isBusy,
            canForget = !device.isBusy,
            canSendWeather = device.isInitialized && !device.isBusy && device.deviceCoordinator.supportsWeather(device),
            busy = device.isBusy, busyTask = device.busyTask,
            lastFetchEnd = reportedFetchEnd(GBApplication.getDevicePrefs(device).getLong(GB.PREF_LAST_REPORTED_FETCH_END, 0L), System.currentTimeMillis()))
    }

    private fun watchActions(device: GBDevice): Set<WatchAction> = buildSet {
        val c = device.deviceCoordinator
        if (device.isInitialized && c.supportsAppsManagement(device) && c.getAppsManagementActivity(device) != null) add(WatchAction.APPS)
        if (device.isInitialized && (c.supportsAppsManagement(device) || c.supportsFlashing(device))) add(WatchAction.INSTALL)
        if (c.getAlarmSlotCount(device) > 0) add(WatchAction.ALARMS)
        if (c.getReminderSlotCount(device) > 0) add(WatchAction.REMINDERS)
    }

    private fun localWeather(): LocalWeather? {
        val all = Weather.getWeatherSpecs()
        return all.firstOrNull()?.let {
            LocalWeather(it.location, it.currentCondition, weatherCelsius(it.currentTemp), it.timestamp * 1000L,
                weatherCelsius(it.todayMinTemp), weatherCelsius(it.todayMaxTemp), all.size)
        }
    }

    override suspend fun sendCachedWeather(deviceId: String): String = withContext(Dispatchers.Main.immediate) {
        val device = devices().firstOrNull { it.address == deviceId } ?: return@withContext "Watch no longer available."
        if (!watch(device).canSendWeather) return@withContext "Watch not ready for weather updates."
        val weather = localWeather() ?: return@withContext "No cached weather. Refresh your provider first."
        if (weatherFreshness(weather.at, System.currentTimeMillis()) != WeatherFreshness.CURRENT || weather.celsius == null)
            return@withContext "Cached weather is stale, incomplete or has an invalid timestamp. Refresh the provider first."
        GBApplication.deviceService(device).onSendWeather()
        "Cached weather update requested. Check the watch; delivery is not confirmed."
    }

    override suspend fun changeSetting(deviceId: String, setting: WatchSetting, expected: String?, value: String): RequestResult = withContext(Dispatchers.Main.immediate) {
        val device = devices().firstOrNull { it.address == deviceId } ?: return@withContext RequestResult(false, "Watch no longer available.")
        ZeppSettingsBridge.request(device, setting, expected, value)
    }

    override suspend fun prepareExport(deviceId: String, selection: ExportSelection): HealthExport {
        val model = withContext(Dispatchers.Main.immediate) {
            devices().firstOrNull { it.address == deviceId }?.type?.name ?: error("Selected watch unavailable")
        }
        val days = mutableListOf<Daily>()
        for (day in selection.dates()) {
            coroutineContext.ensureActive()
            val snapshot = loadLocal(Request(deviceId, day, Period.WEEK, selection.zone), includeDeviceExtras = false)
            // load() does not fall back when an ID is supplied. Abort if the selected watch disappears.
            check(snapshot.selected?.let { it.id == deviceId && it.modelCode == model } == true)
            // Export only summaries. Do not retain the chart samples or stage timeline.
            days += snapshot.daily.copy(heart = emptyList(), sleep = null, series = emptyMap(), additionalSleep = emptyList())
        }
        return HealthExport(model, selection, Instant.now(), days.toList())
    }

    private fun workoutRecord(summary: BaseActivitySummary): WorkoutRecord? {
        val id = summary.id ?: return null
        val start = summary.startTime?.time ?: return null
        val end = summary.endTime?.time ?: return null
        if (start < 0 || end <= start || end == Long.MAX_VALUE) return null
        return WorkoutRecord(id, ActivityKind.fromCode(summary.activityKind).getLabel(GBApplication.app()), start, end)
    }

    override suspend fun loadWorkoutPage(deviceId: String, range: Range, page: Int): WorkoutPage {
        require(page in 0..10_000)
        val device = withContext(Dispatchers.Main.immediate) { devices().firstOrNull { it.address == deviceId } }
            ?: return WorkoutPage(emptyList(), false, Availability.ERROR)
        return withContext(Dispatchers.IO) {
            try {
                GBApplication.acquireDbReadOnly().use { db ->
                    val dao = db.daoSession
                    val dbId = DBHelper.findDevice(device, dao)?.id ?: return@use WorkoutPage(emptyList(), false, Availability.ERROR)
                    val p = dao.baseActivitySummaryDao.queryBuilder()
                        .where(BaseActivitySummaryDao.Properties.DeviceId.eq(dbId),
                            BaseActivitySummaryDao.Properties.StartTime.ge(Date(range.from)),
                            BaseActivitySummaryDao.Properties.StartTime.lt(Date(minOf(range.until, System.currentTimeMillis()+1))))
                        .orderDesc(BaseActivitySummaryDao.Properties.StartTime, BaseActivitySummaryDao.Properties.Id)
                        .offset(page * WORKOUT_PAGE_SIZE).limit(WORKOUT_PAGE_SIZE + 1).list()
                    val records = p.take(WORKOUT_PAGE_SIZE).mapNotNull(::workoutRecord)
                    WorkoutPage(records, p.size > WORKOUT_PAGE_SIZE, when {
                        records.isNotEmpty() -> Availability.AVAILABLE
                        p.isNotEmpty() -> Availability.ERROR
                        !device.deviceCoordinator.supportsRecordedActivities(device) -> Availability.UNSUPPORTED
                        else -> Availability.MISSING
                    }, p.take(WORKOUT_PAGE_SIZE).size - records.size)
                }
            } catch (e: CancellationException) { throw e }
              catch (_: Exception) { WorkoutPage(emptyList(), false, Availability.ERROR) }
        }
    }

    override suspend fun loadWorkout(deviceId: String, id: Long): WorkoutDetail? {
        val device = withContext(Dispatchers.Main.immediate) { devices().firstOrNull { it.address == deviceId } } ?: return null
        return withContext(Dispatchers.IO) {
            val summary = GBApplication.acquireDbReadOnly().use { db ->
                val dao = db.daoSession
                val dbId = DBHelper.findDevice(device, dao)?.id ?: return@use null
                // Require both IDs; never retrieve another watch's workout via an arbitrary row ID.
                dao.baseActivitySummaryDao.queryBuilder().where(BaseActivitySummaryDao.Properties.DeviceId.eq(dbId),
                    BaseActivitySummaryDao.Properties.Id.eq(id)).unique()?.also { row ->
                    // The Zepp parser uses these lazy relationships; resolve them while the DB is open.
                    row.user; row.device
                }
            } ?: return@withContext null
            val record = workoutRecord(summary) ?: return@withContext null
            // Use existing persisted summary metadata, no reparsing/mutation of the stored row.
            val data = runCatching { ActivitySummaryData.fromJson(summary.summaryData) }.getOrNull()
            fun number(key: String, unit: String): Double? {
                val stored = data ?: return null
                return runCatching {
                    val entry = stored.get(key) as? ActivitySummarySimpleEntry ?: return@runCatching null
                    stored.getNumber(key, Double.NaN).toDouble().takeIf { entry.unit == unit && it.isFinite() && it >= 0 }
                }.getOrNull()
            }
            val distance = number(ActivitySummaryEntries.DISTANCE_METERS, ActivitySummaryEntries.UNIT_METERS)
            val active = number(ActivitySummaryEntries.ACTIVE_SECONDS, ActivitySummaryEntries.UNIT_SECONDS)
                ?.takeIf { it <= record.elapsedMs / 1000.0 + 1.0 }
            val avg = number(ActivitySummaryEntries.HR_AVG, ActivitySummaryEntries.UNIT_BPM)?.takeIf(WorkoutField.HEART::valid)
            var status = Availability.MISSING
            val frames = try {
                val track = device.deviceCoordinator.getActivityTrackProvider(device, GBApplication.app())?.getActivityTrack(summary)
                if (track == null) emptyList() else if (track.segments.sumOf { it.size.toLong() } > MAX_WORKOUT_POINTS) {
                    status = Availability.UNVERIFIED; emptyList()
                } else {
                    val samples = mutableListOf<WorkoutSample>()
                    track.segments.forEachIndexed { index, segment ->
                        coroutineContext.ensureActive()
                        segment.forEach { point ->
                            val at = point.time?.time ?: return@forEach
                            samples += WorkoutSample(at, index, mapOf(WorkoutField.HEART to point.heartRate.toDouble(),
                                WorkoutField.SPEED to point.speed.toDouble(), WorkoutField.ELEVATION to point.altitude))
                        }
                    }
                    workoutFrames(samples, record.range).also { if (it.isNotEmpty()) status = Availability.AVAILABLE }
                }
            } catch (e: CancellationException) { throw e }
              catch (_: Exception) { status = Availability.ERROR; emptyList() }
            WorkoutDetail(record, frames, status, distance, active, avg)
        }
    }

    override suspend fun load(request: Request): Snapshot = loadLocal(request, includeDeviceExtras = true)

    private suspend fun loadLocal(request: Request, includeDeviceExtras: Boolean): Snapshot {
        // DeviceManager's list is maintained on the main thread. Copy it before DB work.
        val (device, watches, settings) = withContext(Dispatchers.Main.immediate) {
            val all = devices()
            // Never silently change to another watch when an explicit selection disappears.
            val selected = if (request.deviceId == null && !request.allowDefaultSelection) null else selectDevice(all, request.deviceId, { it.address }, { it.isInitialized })
            // Export never needs settings values or the weather cache. Leave those out of its query path.
            val settings = if (includeDeviceExtras && request.deviceOnly) selected?.let(ZeppSettingsBridge::read).orEmpty() else emptyList()
            Triple(selected, all.map(::watch), settings)
        }
        val range = dayRange(request.day, request.zone)
        val selected = watches.firstOrNull { it.id == device?.address }
        if (device == null) return Snapshot(watches, null, Daily(request.day, range),
            backendNote = if (request.deviceId != null && watches.isNotEmpty()) "The selected watch is unavailable. Select another in Device."
            else "Pair your watch in Device. Existing Gadgetbridge setup and authentication are available there.",
            weather = if (request.deviceOnly && includeDeviceExtras) localWeather() else null)
        if (request.deviceOnly) {
            val shortcuts = if (includeDeviceExtras) withContext(Dispatchers.Main.immediate) {
                // Recheck identity before consulting the coordinator's current settings structure.
                devices().firstOrNull { it.address == device.address }?.let(::supportedDeviceShortcuts).orEmpty()
            } else emptySet()
            return Snapshot(watches, selected, Daily(request.day, range, sleepOnlyRespiration = device.deviceCoordinator.supportsSleepRespiratoryRate(device) && !device.deviceCoordinator.supportsRespiratoryRate(device)), weather = if (includeDeviceExtras) localWeather() else null, settings = settings, shortcuts = shortcuts)
        }
        return withContext(Dispatchers.IO) {
            GBApplication.acquireDbReadOnly().use { db ->
                val dao = db.daoSession
                val c = device.deviceCoordinator
                val calendarSpan = if (request.activityHistory) periodRange(request.day, request.period, request.zone) else range
                val now = System.currentTimeMillis()
                val today = Instant.ofEpochMilli(now).atZone(request.zone).toLocalDate()
                // Keep complete calendar axes, but exclude future-dated samples caused by clock skew.
                val span = rangeThrough(calendarSpan, now)
                val observedDay = rangeThrough(range, now)
                val readings = mutableMapOf<Metric, Reading>()
                var heart = emptyList<Point>()
                val activityHistory = mutableListOf<Trend>()
                val activitySupported = c.supportsActivityTracking(device)
                try {
                    if (activitySupported) {
                        val provider = c.getSampleProvider(device, dao)
                        val records = provider?.getAllActivitySamples((observedDay.from / 1000).toInt(), ((observedDay.until - 1) / 1000).toInt()).orEmpty()
                            .map { sample -> ActivityRecord(sample.timestamp * 1000L,
                                sample.heartRate.takeIf { sample.kind != ActivityKind.NOT_WORN && it in 1..254 },
                                sample.steps.takeIf { sample.kind != ActivityKind.NOT_WORN && it >= 0 }) }
                        val (r, h) = readingsForActivity(records.filter { it.at <= now }, observedDay)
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
                if (request.activityHistory) {
                    // Read up to seven local days at a time; avoid materializing a year of activity samples.
                    val metrics = listOf(Metric.HEART, Metric.STEPS)
                    val supported = mapOf(Metric.HEART to (activitySupported && c.supportsHeartRateMeasurement(device)), Metric.STEPS to (activitySupported && c.supportsStepCounter(device)))
                    val histories = metrics.associateWith { mutableListOf<Point>() }
                    var historyError = false
                    try {
                        if (supported.values.any { it }) {
                            val provider = c.getSampleProvider(device, dao) ?: error("No activity provider")
                            var date = periodStart(request.day, request.period)
                            val until = minOf(shiftPeriod(request.day, request.period, 1), today.plusDays(1))
                            while (date < until) {
                                coroutineContext.ensureActive()
                                val end = minOf(date.plusDays(7), until)
                                val chunk = rangeThrough(Range(dayRange(date, request.zone).from, dayRange(end, request.zone).from), now)
                                val records = provider.getAllActivitySamples((chunk.from / 1000).toInt(), ((chunk.until - 1) / 1000).toInt()).map { sample ->
                                    ActivityRecord(sample.timestamp * 1000L,
                                        sample.heartRate.takeIf { sample.kind != ActivityKind.NOT_WORN && it in 1..254 },
                                        sample.steps.takeIf { sample.kind != ActivityKind.NOT_WORN && it >= 0 })
                                }
                                activityTrends(records.filter { it.at <= now }, chunk, request.zone).forEach { (metric, points) -> histories.getValue(metric).addAll(points) }
                                date = end
                            }
                        }
                    } catch (e: CancellationException) { throw e }
                      catch (_: Exception) { historyError = true }
                    metrics.forEach { metric ->
                        val points = if (historyError || supported[metric] != true) emptyList() else histories.getValue(metric).toList()
                        val status = when { supported[metric] != true -> Availability.UNSUPPORTED; historyError -> Availability.ERROR; points.isEmpty() -> Availability.MISSING; else -> Availability.AVAILABLE }
                        activityHistory += Trend(metric, calendarSpan, points, status,
                            if (metric == Metric.HEART) "Mean of valid recorded heart-rate samples per local day" else "Sum of recorded step intervals per local day")
                    }
                }
                // Provider capabilities are upstream declarations, not hardware-test results.
                val sleepOnlyRespiration = c.supportsSleepRespiratoryRate(device) && !c.supportsRespiratoryRate(device)
                val sources = listOf(
                    metricSeries(Metric.RESTING, c.supportsHeartRateRestingMeasurement(device), span,
                        "Watch resting-heart-rate samples", { c.getHeartRateRestingSampleProvider(device, dao) }) { it.heartRate.toDouble().takeIf { v -> v in 1.0..254.0 } },
                    metricSeries(Metric.HRV, c.supportsHrvMeasurement(device), span,
                        "Watch HRV samples (latest per day)", { c.getHrvValueSampleProvider(device, dao) }) { it.value.toDouble().takeIf { v -> v > 0 } },
                    metricSeries(Metric.OXYGEN, c.supportsSpo2(device), span,
                        "Watch SpO₂ samples", { c.getSpo2SampleProvider(device, dao) }) { it.spo2.toDouble().takeIf { v -> v in 1.0..100.0 } },
                    metricSeries(Metric.STRESS, c.supportsStressMeasurement(device), span,
                        "Watch stress samples (latest per day)", { c.getStressSampleProvider(device, dao) }) { stressValue(it.stress) },
                    metricSeries(Metric.RESPIRATION, c.supportsRespiratoryRate(device) || c.supportsSleepRespiratoryRate(device), span,
                        if (sleepOnlyRespiration) "Watch sleeping respiratory-rate samples" else "Watch respiratory-rate samples", { c.getRespiratoryRateSampleProvider(device, dao) }) { it.respiratoryRate.toDouble().takeIf { v -> v.isFinite() && v > 0 } }
                )
                val trends = sources.map { s ->
                    readings[s.metric] = reading(s, range)
                    dailyTrend(s, calendarSpan, request)
                }.toMutableList()
                trends.addAll(activityHistory)
                // Temperature providers may expose absolute values; do not imply a deviation from a baseline.
                readings[Metric.TEMPERATURE] = Reading(if (c.supportsTemperatureMeasurement(device)) Availability.UNVERIFIED else Availability.UNSUPPORTED)
                var sleep: SleepSummary? = null
                var additionalSleep = emptyList<SleepSummary>()
                try {
                    if (c.supportsSleepMeasurement(device)) {
                        // Look one day either side to detect overlapping revisions consistently in Today and History.
                        val lookFrom = (span.from / 1000 - 86_401).coerceAtLeast(Int.MIN_VALUE.toLong() + 86_401).toInt()
                        val lookTo = ((span.until - 1) / 1000 + 86_400).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                        val sessions = c.getSleepSessionProvider(device, dao).getSleepSessionsEndingIn(lookFrom, lookTo)
                        val byDay = sleepDays(sessions.map(::sleepSummary).filter { it.until <= now }, request.zone).filterKeys { dayRange(it, request.zone).from in span }
                        val night = byDay[request.day] ?: SleepDay(Availability.MISSING)
                        readings[Metric.SLEEP] = night.totalMinutes?.let { Reading(Availability.AVAILABLE, it, night.lastEnd, SLEEP_SOURCE) }
                            ?: Reading(night.status, source = SLEEP_SOURCE)
                        sleep = night.main
                        additionalSleep = night.additional
                        val points = byDay.entries.sortedBy { it.key }.mapNotNull { (date, session) ->
                            session.totalMinutes?.let { Point(dayRange(date, request.zone).from, it) }
                        }
                        val status = when { points.isNotEmpty() -> Availability.AVAILABLE; byDay.values.any { it.status == Availability.ERROR } -> Availability.ERROR; else -> Availability.MISSING }
                        trends += Trend(Metric.SLEEP, calendarSpan, points, status, SLEEP_SOURCE)
                    } else {
                        readings[Metric.SLEEP] = Reading(Availability.UNSUPPORTED)
                        trends += Trend(Metric.SLEEP, calendarSpan, availability = Availability.UNSUPPORTED)
                    }
                } catch (e: CancellationException) { throw e }
                  catch (_: Exception) {
                    readings[Metric.SLEEP] = Reading(Availability.ERROR)
                    trends += Trend(Metric.SLEEP, calendarSpan, availability = Availability.ERROR)
                }
                Snapshot(watches, selected, Daily(request.day, range, readings, heart, sleep, sources.associate { it.metric to it.values.filter { point -> point.at in range } }, additionalSleep, sleepOnlyRespiration), trends, weather = if (includeDeviceExtras) localWeather() else null, settings = settings)
            }
        }
    }

    private data class Series(val metric: Metric, val values: List<Point>, val status: Availability, val source: String)

    private fun <T : TimeSample> metricSeries(metric: Metric, supported: Boolean, range: Range,
        source: String, provider: () -> TimeSampleProvider<out T>?, value: (T) -> Double?): Series {
        if (!supported) return Series(metric, emptyList(), Availability.UNSUPPORTED, source)
        return try {
            val p = provider() ?: return Series(metric, emptyList(), Availability.UNVERIFIED, source)
            val points = timelinePoints(p.getAllSamples(range.from, range.until - 1).mapNotNull { sample ->
                value(sample)?.takeIf { it.isFinite() && sample.timestamp in range }?.let { Point(sample.timestamp, it) }
            }, range)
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

    private fun sleepSummary(session: SleepSession): SleepSummary {
        val segments = session.stages.mapNotNull { stage ->
            val kind = when(stage.kind) {
                ActivityKind.AWAKE_SLEEP -> SleepStage.AWAKE
                ActivityKind.REM_SLEEP -> SleepStage.REM
                ActivityKind.LIGHT_SLEEP -> SleepStage.LIGHT
                ActivityKind.DEEP_SLEEP -> SleepStage.DEEP
                ActivityKind.SLEEP_ANY -> SleepStage.UNCLASSIFIED
                else -> null // Do not assign an unknown stage to a known stage.
            }
            kind?.takeIf { stage.endTime > stage.startTime }?.let { SleepSegment(stage.startTime, stage.endTime, it) }
        }
        return SleepSummary(session.startTime, session.endTime, segments)
    }

    override suspend fun sync(deviceId: String): RequestResult = withContext(Dispatchers.Main.immediate) {
        val device = devices().firstOrNull { it.address == deviceId } ?: return@withContext RequestResult(false, "Watch no longer available.")
        if (!watch(device).canSync) return@withContext RequestResult(false, "Watch is not ready to synchronize.")
        GBApplication.deviceService(device).onFetchRecordedData(RecordedDataTypes.TYPE_SYNC)
        RequestResult(true, "Synchronization requested. Recorded measurements will update when the backend reports new data.")
    }

    override suspend fun reconnect(deviceId: String): RequestResult = withContext(Dispatchers.Main.immediate) {
        val device = devices().firstOrNull { it.address == deviceId } ?: return@withContext RequestResult(false, "Watch no longer available.")
        if (!watch(device).canReconnect) return@withContext RequestResult(false, "Watch is already connected, busy, or connecting.")
        GBApplication.deviceService(device).connect()
        RequestResult(true, "Connection requested. Check the reported device status.")
    }

    override suspend fun disconnect(deviceId: String): RequestResult = withContext(Dispatchers.Main.immediate) {
        val device = devices().firstOrNull { it.address == deviceId } ?: return@withContext RequestResult(false, "Watch no longer available.")
        if (!watch(device).canDisconnect) return@withContext RequestResult(false, "Watch is not connected, or is busy.")
        // Match upstream's explicit disconnect behavior (GBDeviceAdapterv2): remove the last-connected entry.
        GBApplication.deviceService(device).disconnect()
        val prefs = GBApplication.getPrefs()
        val last = prefs.getStringSet(GBPrefs.LAST_DEVICE_ADDRESSES, emptySet<String>())
        if (deviceId in last) prefs.preferences.edit().putStringSet(GBPrefs.LAST_DEVICE_ADDRESSES, last - deviceId).apply()
        RequestResult(true, "Disconnection requested. Check the reported connection status. Pairing and local records are retained.")
    }

}
