// SPDX-License-Identifier: AGPL-3.0-or-later
package org.still.companion

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.slf4j.LoggerFactory
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.coroutines.coroutineContext

internal data class PhoneStepObservation(val day: LocalDate, val counter: Long, val elapsedNanos: Long, val at: Long = 0)

internal const val PHONE_STEP_SOURCE = "Phone step counter"

internal fun phoneStepDelta(previous: PhoneStepObservation?, current: PhoneStepObservation): Long? {
    if (previous == null || current.day != previous.day || current.elapsedNanos <= previous.elapsedNanos) return null
    return (current.counter - previous.counter).takeIf { it > 0 }
}

internal fun phoneStepWindow(previous: PhoneStepObservation, current: PhoneStepObservation, delta: Long): Range? {
    val elapsedMs = (current.elapsedNanos - previous.elapsedNanos) / 1_000_000L
    val wallMs = current.at - previous.at
    if (wallMs < 0 || kotlin.math.abs(wallMs - elapsedMs) > 2_000L) return null
    // The sensor timestamps its most recent step. Earlier steps in a batched delta
    // could have happened anywhere since the previous counter reading.
    val first = if (delta == 1L) current.at else previous.at
    val start = Math.floorDiv(first, STEP_MINUTE_MS) * STEP_MINUTE_MS
    val end = Math.floorDiv(current.at, STEP_MINUTE_MS) * STEP_MINUTE_MS + STEP_MINUTE_MS
    return Range(start, end)
}

/** Observed deltas from the phone's hardware counter, scoped to this source. Main thread only. */
object PhoneSteps {
    private const val PREFS = "still_phone_steps"
    private const val ENABLED = "record_phone_steps"
    private const val RETENTION_DAYS = 400L
    private val handler = Handler(Looper.getMainLooper())
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    private val log = LoggerFactory.getLogger(PhoneSteps::class.java)
    private val revision = MutableStateFlow(0)
    val changes = revision.asStateFlow()
    private val liveRevision = MutableStateFlow(0)
    val liveChanges = liveRevision.asStateFlow()

    private var context: Context? = null
    private var manager: SensorManager? = null
    private var previous: PhoneStepObservation? = null
    private val pending = mutableMapOf<LocalDate, Long>()
    private val pendingWindows = mutableMapOf<Range, Long>()
    private var flushScheduled = false
    private var liveUpdateScheduled = false
    private var lastPruned: LocalDate? = null
    private val flushTask = Runnable { flush() }
    private val liveUpdateTask = Runnable {
        liveUpdateScheduled = false
        liveRevision.value++
    }

    val running: Boolean get() = manager != null

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun sensorManager(context: Context) = context.getSystemService(SensorManager::class.java)
    fun available(context: Context): Boolean = sensorManager(context)?.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) != null
    fun permitted(context: Context): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACTIVITY_RECOGNITION) == PackageManager.PERMISSION_GRANTED
    fun enabled(context: Context) = prefs(context).getBoolean(ENABLED, false)

    fun setEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(ENABLED, enabled).apply()
        if (!enabled) stop()
        revision.value++
    }

    @JvmStatic fun shouldRecord(context: Context) = enabled(context) && permitted(context) && available(context)

    @JvmStatic fun start(context: Context) {
        if (running || !shouldRecord(context)) return
        val sensors = sensorManager(context) ?: return
        val sensor = sensors.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) ?: return
        if (sensors.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_NORMAL, 5_000_000, handler)) {
            this.context = context.applicationContext
            manager = sensors
            previous = null
            revision.value++
        }
    }

    @JvmStatic fun stop() {
        val sensors = manager ?: return
        sensors.unregisterListener(listener)
        handler.removeCallbacks(liveUpdateTask)
        liveUpdateScheduled = false
        flush()
        previous = null
        context = null
        manager = null
        revision.value++
    }

    internal fun total(context: Context, day: LocalDate): Long? = pending[day]
        ?: prefs(context).getLong(day.toString(), -1L).takeIf { it >= 0 }
    fun hasData(context: Context) = pending.isNotEmpty() || prefs(context).all.any { (key, value) ->
        value is Long && value >= 0 && runCatching { LocalDate.parse(key) }.isSuccess
    }

    internal suspend fun chart(context: Context, range: Range, zone: ZoneId, today: LocalDate, period: Period?): Trend = withContext(Dispatchers.IO) {
        // Some daily totals predate the timestamped step journal.
        val points = prefs(context).all.mapNotNull { (key, value) ->
            if (value !is Long || value < 0) return@mapNotNull null
            val date = runCatching { LocalDate.parse(key) }.getOrNull() ?: return@mapNotNull null
            val at = dayRange(date, zone).from
            if (date <= today && at in range) Point(at, value.toDouble()) else null
        }.sortedBy { it.at }
        val days = plotBuckets(points, zone, PLOT_DAY_MS)
        val plot = try {
            recordedPlot(context, days, zone, stepStorageInterval(period))
        } catch (_: RuntimeException) {
            coroutineContext.ensureActive()
            log.warn("Could not read the phone step journal")
            days
        }
        val availability = if (points.isEmpty()) Availability.MISSING else Availability.AVAILABLE
        Trend(Metric.PHONE_STEPS, range, points, availability, PHONE_STEP_SOURCE, plot)
    }

    internal suspend fun fallback(
        context: Context, periods: List<Range>, zone: ZoneId, period: Period? = null,
    ): List<PlotBucket> = withContext(Dispatchers.IO) {
        if (periods.isEmpty() || !context.getDatabasePath(PhoneStepJournal.NAME).exists()) return@withContext emptyList()
        val settings = prefs(context)
        val plot = mutableListOf<PlotBucket>()
        val dayWindows = mutableListOf<PlotBucket>()
        var date: LocalDate? = null
        val storage = stepStorageInterval(period)
        try {
            PhoneStepJournal(context.applicationContext).use { journal ->
                journal.readableDatabase.rawQuery(
                    "SELECT start_ms, end_ms, SUM(steps) FROM step_windows WHERE end_ms > ? AND end_ms <= ? " +
                        "AND start_ms < end_ms AND steps > 0 GROUP BY end_ms, start_ms ORDER BY end_ms, start_ms",
                    arrayOf(periods.first().from.toString(), periods.last().until.toString()),
                ).use { cursor ->
                    while (cursor.moveToNext()) {
                        coroutineContext.ensureActive()
                        val window = Range(cursor.getLong(0), cursor.getLong(1))
                        if (!phoneStepsFitOffWrist(window, periods)) continue
                        val firstDate = Instant.ofEpochMilli(window.from).atZone(zone).toLocalDate()
                        val lastDate = Instant.ofEpochMilli(window.until - 1).atZone(zone).toLocalDate()
                        // Keep batches whole at a time-zone boundary and respect cleared step history.
                        if (firstDate != lastDate || !settings.contains(firstDate.toString())) continue
                        if (date != firstDate) {
                            appendPhoneFallbackDay(plot, dayWindows, zone, storage)
                            date = firstDate
                        }
                        val steps = cursor.getLong(2).toDouble()
                        dayWindows.add(PlotBucket(window, window.from, window.until - 1, 1, steps, fallbackSteps = steps))
                    }
                }
            }
            appendPhoneFallbackDay(plot, dayWindows, zone, storage)
            plot
        } catch (_: RuntimeException) {
            coroutineContext.ensureActive()
            log.warn("Could not read the phone step fallback")
            emptyList()
        }
    }

    private fun appendPhoneFallbackDay(
        plot: MutableList<PlotBucket>, windows: MutableList<PlotBucket>, zone: ZoneId, interval: Long,
    ) {
        plot.addAll(stepPlotBuckets(windows.sortedBy { it.range.from }, zone, interval))
        windows.clear()
    }

    private suspend fun recordedPlot(context: Context, days: List<PlotBucket>, zone: ZoneId, interval: Long): List<PlotBucket> {
        if (days.isEmpty() || !context.getDatabasePath(PhoneStepJournal.NAME).exists()) return days
        val from = days.first().range.from
        val nextMinute = (Math.floorDiv(System.currentTimeMillis(), STEP_MINUTE_MS) + 1) * STEP_MINUTE_MS
        val until = minOf(days.last().range.until, nextMinute)
        val plot = mutableListOf<PlotBucket>()
        PhoneStepJournal(context.applicationContext).use { journal ->
            journal.readableDatabase.rawQuery(
                "SELECT end_ms, SUM(steps) FROM step_windows WHERE end_ms > ? AND end_ms <= ? " +
                    "AND start_ms < end_ms AND steps > 0 GROUP BY end_ms ORDER BY end_ms",
                arrayOf(from.toString(), until.toString()),
            ).use { cursor ->
                var hasRow = cursor.moveToNext()
                for (day in days) {
                    coroutineContext.ensureActive()
                    val batches = mutableListOf<Point>()
                    while (hasRow && cursor.getLong(0) <= day.range.until) {
                        coroutineContext.ensureActive()
                        // The journal's exclusive end identifies the minute of the last recorded step.
                        val at = cursor.getLong(0) - 1
                        if (at in day.range) {
                            batches.add(Point(at, cursor.getLong(1).toDouble()))
                        }
                        hasRow = cursor.moveToNext()
                    }
                    plot.addAll(phoneStepDay(day, batches, zone, interval))
                }
            }
        }
        return plot
    }

    fun clear(context: Context) {
        pending.clear()
        pendingWindows.clear()
        previous = null
        handler.removeCallbacks(flushTask)
        flushScheduled = false
        val settings = prefs(context)
        val editor = settings.edit()
        settings.all.keys.filter { it != ENABLED }.forEach { editor.remove(it) }
        editor.apply()
        revision.value++
        val owner = context.applicationContext
        io.launch {
            try {
                if (owner.getDatabasePath(PhoneStepJournal.NAME).exists()) {
                    PhoneStepJournal(owner).use { it.writableDatabase.delete("step_windows", null, null) }
                }
            } catch (_: RuntimeException) {
                log.warn("Could not clear the phone step journal")
            } finally {
                withContext(Dispatchers.Main.immediate) { revision.value++ }
            }
        }
    }

    private val listener = object : SensorEventListener {
        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

        override fun onSensorChanged(event: SensorEvent) {
            val owner = context ?: return
            val raw = event.values.firstOrNull()?.takeIf { it.isFinite() && it >= 0f } ?: return
            val earlier = previous
            if (earlier != null && event.timestamp <= earlier.elapsedNanos) return
            val delayMs = (SystemClock.elapsedRealtimeNanos() - event.timestamp).coerceAtLeast(0L) / 1_000_000L
            val at = Instant.ofEpochMilli(System.currentTimeMillis() - delayMs)
            val observation = PhoneStepObservation(at.atZone(ZoneId.systemDefault()).toLocalDate(), raw.toLong(), event.timestamp, at.toEpochMilli())
            previous = observation
            val delta = phoneStepDelta(earlier, observation) ?: return
            val prior = requireNotNull(earlier)
            pending[observation.day] = (total(owner, observation.day) ?: 0L) + delta
            if (!liveUpdateScheduled) {
                liveUpdateScheduled = true
                handler.postDelayed(liveUpdateTask, 750L)
            }
            phoneStepWindow(prior, observation, delta)?.let { window ->
                pendingWindows[window] = (pendingWindows[window] ?: 0L) + delta
            }
            if (!flushScheduled) {
                flushScheduled = true
                handler.postDelayed(flushTask, 30_000L)
            }
        }
    }

    private fun flush() {
        handler.removeCallbacks(flushTask)
        flushScheduled = false
        val owner = context ?: return
        if (pending.isEmpty()) return
        val settings = prefs(owner)
        val editor = settings.edit()
        val today = LocalDate.now()
        if (lastPruned != today) {
            val oldest = today.minusDays(RETENTION_DAYS - 1)
            settings.all.keys.filter { key -> runCatching { LocalDate.parse(key) < oldest }.getOrDefault(false) }
                .forEach { editor.remove(it) }
            lastPruned = today
        }
        pending.forEach { (day, steps) -> editor.putLong(day.toString(), steps) }
        editor.apply()
        pending.clear()
        val windows = pendingWindows.toMap()
        pendingWindows.clear()
        io.launch {
            try {
                if (windows.isNotEmpty()) {
                    val cutoff = dayRange(today.minusDays(RETENTION_DAYS - 1), ZoneId.systemDefault()).from
                    PhoneStepJournal(owner).use { journal -> journal.append(windows, cutoff) }
                }
            } catch (_: RuntimeException) {
                log.warn("Could not save phone step intervals")
            } finally {
                withContext(Dispatchers.Main.immediate) { revision.value++ }
            }
        }
    }
}

private class PhoneStepJournal(context: Context) : SQLiteOpenHelper(context, NAME, null, 1) {
    companion object { const val NAME = "still_phone_step_windows.db" }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE step_windows (end_ms INTEGER, start_ms INTEGER, manual_watch TEXT NOT NULL, steps INTEGER NOT NULL, PRIMARY KEY (end_ms, start_ms, manual_watch))")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = error("Unsupported phone step schema")

    fun append(windows: Map<Range, Long>, cutoff: Long) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            // Existing rows may carry an old fallback tag. Keep their counts and use a blank tag for new rows.
            db.compileStatement("INSERT OR IGNORE INTO step_windows (end_ms, start_ms, manual_watch, steps) VALUES (?, ?, '', 0)").use { insert ->
                db.compileStatement("UPDATE step_windows SET steps = steps + ? WHERE end_ms = ? AND start_ms = ? AND manual_watch = ''").use { update ->
                    for ((window, steps) in windows) {
                        insert.bindLong(1, window.until)
                        insert.bindLong(2, window.from)
                        insert.executeInsert()
                        update.bindLong(1, steps)
                        update.bindLong(2, window.until)
                        update.bindLong(3, window.from)
                        update.executeUpdateDelete()
                    }
                }
            }
            db.delete("step_windows", "end_ms <= ?", arrayOf(cutoff.toString()))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }
}
