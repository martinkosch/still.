// SPDX-License-Identifier: AGPL-3.0-or-later
package org.still.companion

import android.app.Notification
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.SpannableString
import android.text.Spanned
import android.text.style.RelativeSizeSpan
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.localbroadcastmanager.content.LocalBroadcastManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import nodomain.freeyourgadget.gadgetbridge.BuildConfig
import nodomain.freeyourgadget.gadgetbridge.GBApplication
import nodomain.freeyourgadget.gadgetbridge.R
import nodomain.freeyourgadget.gadgetbridge.devices.DeviceManager
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice
import nodomain.freeyourgadget.gadgetbridge.util.GB
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import org.slf4j.LoggerFactory

internal fun notificationDevice(selection: WatchSelection): GBDevice? {
    val devices = GBApplication.app().deviceManager.devices.toList()
    val id = notificationDeviceId(selection, devices.map { it.address })
    return devices.firstOrNull { it.address == id }
}

/** Owns only the existing foreground-service notification, never the connection itself. */
object StillActivityNotification {
    const val OPEN_TODAY = "org.still.companion.OPEN_TODAY_FROM_NOTIFICATION"
    private val log = LoggerFactory.getLogger(StillActivityNotification::class.java)
    private val main = Handler(Looper.getMainLooper())
    private var active: Controller? = null

    @JvmStatic fun initial(context: Context): Notification = build(context, emptyList(), R.string.still_notification_starting)

    /** Called only after the existing service enters the foreground. */
    @JvmStatic fun start(context: Context) {
        if (!BuildConfig.PRIVATE_STILL) return
        check(Looper.myLooper() == Looper.getMainLooper())
        val existing = active
        if (existing != null) existing.refresh(force = true)
        else {
            val controller = Controller(context.applicationContext)
            active = controller
            try { controller.start() }
            catch (_: RuntimeException) {
                // A notification decoration failure must not stop the BLE connection service.
                controller.close()
                active = null
                log.warn("Activity notification unavailable; foreground service retains its initial notification")
            }
        }
    }

    @JvmStatic fun stop() {
        check(Looper.myLooper() == Looper.getMainLooper())
        active?.close()
        active = null
    }

    /** DeviceManager also calls this for battery/connection changes. Never query DB on this path. */
    @JvmStatic fun requestRefresh() {
        if (Looper.myLooper() == Looper.getMainLooper()) active?.refresh()
        else main.post { active?.refresh() }
    }

    @JvmStatic fun refreshAppearance() {
        if (Looper.myLooper() == Looper.getMainLooper()) active?.refresh(force = true)
        else main.post { active?.refresh(force = true) }
    }

    private class Controller(private val context: Context) {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        private val handler = Handler(Looper.getMainLooper())
        private val preferences = context.getSharedPreferences("still_ui", Context.MODE_PRIVATE)
        private val uiPreferences = StillUiPreferences(context)
        private var closed = false
        private var localRegistered = false
        private var clockRegistered = false
        private var prefsRegistered = false
        private var key: NotificationDayKey? = null
        private var daily: NotificationDaily? = null
        private var offWristPeriods: List<Range> = emptyList()
        private var phoneFallback: Long = 0
        private var phoneFallbackJob: Job? = null
        private var generation = 0L
        private var dirty = false
        private var queued = false
        private var running = false
        private var failed = false
        private var lastRead = Long.MIN_VALUE
        private var lastRender: RenderKey? = null
        private val readTask = Runnable { queued = false; load() }
        private val clockTask = Runnable { refresh() }
        private val uiPreferenceListener = SharedPreferences.OnSharedPreferenceChangeListener { _, changed ->
            if (changed == null || changed == "selected_watch_id" || changed == "watch_choice_required" ||
                changed.startsWith(StillUiPreferences.NOTIFICATION_LAYOUT_PREFIX)) refresh()
        }
        private val localReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                val newData = intent.action == GBApplication.ACTION_NEW_DATA
                val source = if (newData) IntentCompat.getParcelableExtra(intent, GBDevice.EXTRA_DEVICE, GBDevice::class.java)?.address else null
                refresh(newData = newData, sourceId = source)
            }
        }
        private val clockReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                // A manual clock change can make earlier accepted samples future-dated.
                refresh(resetClock = intent.action == Intent.ACTION_TIME_CHANGED, force = intent.action == Intent.ACTION_CONFIGURATION_CHANGED,
                    screenWoke = intent.action == Intent.ACTION_SCREEN_ON)
            }
        }
        fun start() {
            preferences.registerOnSharedPreferenceChangeListener(uiPreferenceListener)
            prefsRegistered = true
            LocalBroadcastManager.getInstance(context).registerReceiver(localReceiver, IntentFilter().apply {
                addAction(GBApplication.ACTION_NEW_DATA)
                addAction(DeviceManager.ACTION_DEVICES_CHANGED)
            })
            localRegistered = true
            ContextCompat.registerReceiver(context, clockReceiver, IntentFilter().apply {
                addAction(Intent.ACTION_DATE_CHANGED)
                addAction(Intent.ACTION_TIME_CHANGED)
                addAction(Intent.ACTION_TIMEZONE_CHANGED)
                addAction(Intent.ACTION_CONFIGURATION_CHANGED)
                addAction(Intent.ACTION_SCREEN_ON)
            }, ContextCompat.RECEIVER_NOT_EXPORTED)
            clockRegistered = true
            scope.launch { PhoneSteps.changes.collect { refresh(); loadPhoneFallback() } }
            scope.launch { PhoneSteps.liveChanges.collect { refresh() } }
            refresh(force = true)
        }
        fun close() {
            closed = true
            generation++
            handler.removeCallbacksAndMessages(null)
            scope.cancel()
            if (prefsRegistered) preferences.unregisterOnSharedPreferenceChangeListener(uiPreferenceListener)
            if (localRegistered) LocalBroadcastManager.getInstance(context).unregisterReceiver(localReceiver)
            if (clockRegistered) context.unregisterReceiver(clockReceiver)
            daily = null
        }
        private fun selected(): GBDevice? = notificationDevice(uiPreferences.selection())
        private fun currentKey(device: GBDevice?, now: Long = System.currentTimeMillis()): NotificationDayKey? =
            device?.let { notificationDayKey(it.address, now, ZoneId.systemDefault()) }

        fun refresh(
            newData: Boolean = false, sourceId: String? = null, resetClock: Boolean = false, force: Boolean = false,
            screenWoke: Boolean = false,
        ) {
            if (closed) return
            val device = selected()
            val now = System.currentTimeMillis()
            val next = currentKey(device, now)
            if (key != next || resetClock) {
                key = next
                generation++
                daily = null
                offWristPeriods = emptyList()
                phoneFallback = 0
                phoneFallbackJob?.cancel()
                failed = false
                dirty = next != null
            }
            if (next != null && (newData && (sourceId == null || sourceId == next.deviceId) ||
                    screenWoke && lastRead <= SystemClock.elapsedRealtime() - 15_000L)) dirty = true
            // Old watch/day readings are cleared synchronously, before any database read.
            render(device, force, now)
            schedule()
            handler.removeCallbacks(clockTask)
            val zone = ZoneId.systemDefault()
            val end = dayRange(java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate(), zone).until
            val expiry = daily?.pulseExpiresAt?.takeIf { it > now } ?: end
            handler.postDelayed(clockTask, (minOf(end, expiry) - now + 100).coerceAtLeast(100))
        }
        private fun schedule() {
            if (!closed && dirty && !queued && !running && key != null) {
                queued = true
                handler.postDelayed(readTask, 250)
            }
        }
        private fun load() {
            if (closed || running || !dirty) return
            val device = selected()
            val now = System.currentTimeMillis()
            val target = currentKey(device, now)
            if (target == null || target != key || device == null) { refresh(); return }
            val token = generation
            dirty = false
            running = true
            lastRead = SystemClock.elapsedRealtime()
            scope.launch {
                try {
                    val data = withContext(Dispatchers.IO) { readNotificationDaily(device, target, now) }
                    if (!closed && generation == token && currentKey(selected()) == target) {
                        daily = data.daily
                        failed = data.hadError
                        if (offWristPeriods != data.offWristPeriods) {
                            offWristPeriods = data.offWristPeriods
                            phoneFallback = 0
                            loadPhoneFallback()
                        }
                    }
                } catch (e: CancellationException) { throw e }
                  catch (_: Exception) {
                    if (!closed && generation == token && currentKey(selected()) == target) {
                        daily = null
                        failed = true
                        offWristPeriods = emptyList()
                        phoneFallback = 0
                        phoneFallbackJob?.cancel()
                    }
                } finally {
                    running = false
                    if (!closed) refresh()
                }
            }
        }
        private fun loadPhoneFallback() {
            phoneFallbackJob?.cancel()
            val target = key ?: return
            val periods = offWristPeriods
            if (periods.isEmpty() || !PhoneSteps.hasData(context)) {
                if (phoneFallback != 0L) {
                    phoneFallback = 0
                    refresh()
                }
                return
            }
            phoneFallbackJob = scope.launch {
                val count = PhoneSteps.fallback(context, periods, target.zone).sumOf { it.fallbackSteps.toLong() }
                if (!closed && key == target && offWristPeriods == periods) {
                    phoneFallback = count
                    refresh()
                }
            }
        }
        private fun render(device: GBDevice?, force: Boolean, now: Long) {
            val battery = device?.takeIf { it.isInitialized }?.getBatteryLevel(0)?.takeIf { it in 0..100 }
            val locale = context.resources.configuration.locales[0] ?: Locale.getDefault()
            val combineSteps = device?.let(::supportsStepWearHistory) == true
            val phoneSteps = if (combineSteps) null else PhoneSteps.total(context, LocalDate.now())
            val readings = if (combineSteps && phoneFallback > 0) daily?.let {
                it.copy(steps = (it.steps ?: 0L) + phoneFallback)
            } else daily
            val available = notificationValues(readings, battery, locale, phoneSteps, now)
            val values = uiPreferences.notificationLayout(device?.address).values(available)
            val hasActivity = available.any { it.metric != NotificationMetric.BATTERY }
            val message = when {
                failed && hasActivity -> R.string.still_notification_partial_error
                hasActivity -> R.string.still_notification_daily
                device == null -> R.string.still_notification_no_watch
                failed -> R.string.still_notification_read_error
                daily == null -> R.string.still_notification_loading
                else -> R.string.still_notification_no_data
            }
            val config = context.resources.configuration
            val signature = RenderKey(values, message, config.fontScale, config.screenWidthDp, config.uiMode, locale, GBApplication.minimizeNotification())
            if (!force && signature == lastRender) return
            val manager = NotificationManagerCompat.from(context)
            if (!manager.areNotificationsEnabled()) { lastRender = null; return }
            try {
                manager.notify(GB.NOTIFICATION_ID, build(context, values, message))
                lastRender = signature
            } catch (_: SecurityException) { lastRender = null }
              catch (_: RuntimeException) {
                // The system can reject a vendor-specific custom view. Use a sanitized standard
                // notification, not another foreground service or a crash in the BLE service.
                log.warn("Could not render custom activity notification")
                try {
                    manager.notify(GB.NOTIFICATION_ID, build(context, values, message, allowCustom = false))
                    lastRender = signature
                } catch (_: RuntimeException) { lastRender = null }
            }
        }
    }

    private data class RenderKey(val values: List<NotificationMetricValue>, val message: Int, val font: Float, val width: Int, val mode: Int, val locale: Locale, val minimize: Boolean)

    private fun title(metric: NotificationMetric): Int = when (metric) {
        NotificationMetric.STEPS -> R.string.still_notification_steps
        NotificationMetric.PHONE_STEPS -> R.string.still_notification_phone_steps
        NotificationMetric.PAI -> R.string.still_notification_pai
        NotificationMetric.BATTERY -> R.string.still_notification_battery
        NotificationMetric.WORKOUT -> R.string.still_notification_workout
        NotificationMetric.INTENSITY -> R.string.still_notification_intensity
        NotificationMetric.RESTING -> R.string.still_notification_resting
        NotificationMetric.SLEEP -> R.string.still_notification_sleep
        NotificationMetric.PULSE -> R.string.still_notification_pulse
        NotificationMetric.AVERAGE_PULSE -> R.string.still_notification_average_pulse
        NotificationMetric.HRV -> R.string.still_notification_hrv
        NotificationMetric.STRESS -> R.string.still_notification_stress
        NotificationMetric.OXYGEN -> R.string.still_notification_oxygen
        NotificationMetric.RESPIRATION -> R.string.still_notification_respiration
        NotificationMetric.SLEEP_SCORE -> R.string.still_notification_sleep_score
        NotificationMetric.WRIST_TEMPERATURE -> R.string.still_notification_wrist_temperature
        NotificationMetric.VO2 -> R.string.still_notification_vo2
    }
    private fun icon(metric: NotificationMetric): Int = when (metric) {
        NotificationMetric.STEPS -> R.drawable.still_notification_steps
        NotificationMetric.PHONE_STEPS -> R.drawable.ic_smartphone
        NotificationMetric.PAI -> R.drawable.still_notification_pai
        NotificationMetric.BATTERY -> R.drawable.still_notification_battery
        NotificationMetric.WORKOUT -> R.drawable.still_notification_workout
        NotificationMetric.INTENSITY -> R.drawable.still_notification_intensity
        NotificationMetric.RESTING -> R.drawable.still_notification_resting
        NotificationMetric.SLEEP -> R.drawable.still_notification_sleep
        NotificationMetric.PULSE -> R.drawable.still_notification_pulse
        NotificationMetric.AVERAGE_PULSE -> R.drawable.still_notification_resting
        NotificationMetric.HRV -> R.drawable.still_notification_hrv
        NotificationMetric.STRESS -> R.drawable.ic_stress
        NotificationMetric.OXYGEN -> R.drawable.ic_spo2
        NotificationMetric.RESPIRATION -> R.drawable.ic_air
        NotificationMetric.SLEEP_SCORE -> R.drawable.ic_widget_sleep_score
        NotificationMetric.WRIST_TEMPERATURE -> R.drawable.ic_temperature
        NotificationMetric.VO2 -> R.drawable.ic_speed
    }
    private fun styledValue(metric: NotificationMetricValue): CharSequence {
        if (metric.metric != NotificationMetric.BATTERY) return metric.value
        return SpannableString(metric.value + BATTERY_UNIT).apply {
            setSpan(RelativeSizeSpan(11f / 18f), metric.value.length, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }
    private fun description(context: Context, metric: NotificationMetricValue): String =
        (if (metric.metric == NotificationMetric.BATTERY) metric.value + BATTERY_UNIT else metric.value) + " " + context.getString(title(metric.metric))

    private fun views(context: Context, values: List<NotificationMetricValue>): RemoteViews {
        val root = RemoteViews(context.packageName, R.layout.still_notification_content)
        for ((index, chunk) in values.chunked(3).withIndex()) {
            val row = RemoteViews(context.packageName, R.layout.still_notification_row)
            if (index > 0) row.setViewPadding(R.id.still_notif_row, 0, (4 * context.resources.displayMetrics.density + 0.5f).toInt(), 0, 0)
            for (metric in chunk) {
                val cell = RemoteViews(context.packageName, R.layout.still_notification_metric)
                cell.setImageViewResource(R.id.still_notif_icon, icon(metric.metric))
                cell.setTextViewText(R.id.still_notif_value, styledValue(metric))
                cell.setTextViewText(R.id.still_notif_unit, context.getString(title(metric.metric)))
                cell.setContentDescription(R.id.still_notif_metric, description(context, metric))
                row.addView(R.id.still_notif_row, cell)
            }
            root.addView(R.id.still_notif_content, row)
        }
        return root
    }
    private fun base(context: Context): NotificationCompat.Builder {
        val target = Intent(context, StillActivity::class.java).setAction(OPEN_TODAY)
            .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val tap = PendingIntent.getActivity(context, 610, target, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(context, GB.NOTIFICATION_CHANNEL_ID_CONNECTION_STATUS)
            .setSmallIcon(R.drawable.still_notification)
            .setContentIntent(tap)
            .setShowWhen(false)
            .setOngoing(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPriority(if (GBApplication.minimizeNotification()) NotificationCompat.PRIORITY_MIN else NotificationCompat.PRIORITY_LOW)
    }
    private fun build(context: Context, values: List<NotificationMetricValue>, message: Int, allowCustom: Boolean = true): Notification {
        val public = base(context).setContentTitle(context.getString(R.string.still_name))
            .setContentText(context.getString(R.string.still_notification_public))
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC).build()
        val builder = base(context).setPublicVersion(public)
            .setContentTitle(context.getString(message))
        val collapsed = collapsedNotificationValues(values)
        val quickSummary = collapsed.joinToString(" · ") { description(context, it) }
        val fullSummary = values.chunked(2).joinToString("\n") { row -> row.joinToString(" · ") { description(context, it) } }
        if (quickSummary.isNotEmpty()) builder.setContentText(quickSummary)
        val config = context.resources.configuration
        // The system can allow just 48 dp for custom collapsed content. At large font sizes or
        // narrow widths use its standard template instead of clipping the approved typography.
        val custom = allowCustom && collapsed.isNotEmpty() && config.fontScale <= 1.10f && config.screenWidthDp >= 360
        if (custom) {
            builder.setStyle(NotificationCompat.DecoratedCustomViewStyle())
                .setCustomContentView(views(context, collapsed))
            if (values != collapsed) builder.setCustomBigContentView(views(context, values))
        } else if (fullSummary.isNotEmpty()) {
            builder.setStyle(NotificationCompat.BigTextStyle().bigText(fullSummary))
        }
        return builder.build()
    }
}
