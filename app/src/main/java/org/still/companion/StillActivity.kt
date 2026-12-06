// SPDX-License-Identifier: AGPL-3.0-or-later
package org.still.companion

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.os.Build
import android.provider.Settings
import android.net.Uri
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.localbroadcastmanager.content.LocalBroadcastManager
import androidx.core.content.IntentCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import nodomain.freeyourgadget.gadgetbridge.activities.workouts.WorkoutDetailsActivity
import nodomain.freeyourgadget.gadgetbridge.database.DBHelper
import nodomain.freeyourgadget.gadgetbridge.entities.BaseActivitySummaryDao
import kotlinx.coroutines.flow.MutableStateFlow
import nodomain.freeyourgadget.gadgetbridge.GBApplication
import nodomain.freeyourgadget.gadgetbridge.R
import nodomain.freeyourgadget.gadgetbridge.activities.AbstractSettingsActivityV2
import nodomain.freeyourgadget.gadgetbridge.activities.NotificationManagementActivity
import nodomain.freeyourgadget.gadgetbridge.activities.SleepAsAndroidPreferencesActivity
import nodomain.freeyourgadget.gadgetbridge.activities.automations.AutomationsSettingsActivity
import nodomain.freeyourgadget.gadgetbridge.activities.preferences.HealthConnectPreferencesActivity
import nodomain.freeyourgadget.gadgetbridge.activities.ControlCenterv2
import nodomain.freeyourgadget.gadgetbridge.activities.ConfigureAlarms
import nodomain.freeyourgadget.gadgetbridge.activities.ConfigureReminders
import nodomain.freeyourgadget.gadgetbridge.activities.OpenFwAppInstallerActivity
import nodomain.freeyourgadget.gadgetbridge.activities.DataManagementActivity
import nodomain.freeyourgadget.gadgetbridge.activities.DeviceDeleteActivity
import nodomain.freeyourgadget.gadgetbridge.activities.SettingsActivity
import nodomain.freeyourgadget.gadgetbridge.activities.AboutUserPreferencesActivity
import nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.DeviceSettingsActivity
import nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.DeviceSpecificSettingsScreen
import nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.dsl.XmlScreenSetting
import nodomain.freeyourgadget.gadgetbridge.activities.discovery.DiscoveryActivityV2
import nodomain.freeyourgadget.gadgetbridge.devices.DeviceManager
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice
import nodomain.freeyourgadget.gadgetbridge.service.receivers.GBAutoFetchReceiver
import nodomain.freeyourgadget.gadgetbridge.util.GB

/** Mainline launcher. Legacy activities remain registered for full feature access. */
class StillActivity : ComponentActivity() {
    private val changes = MutableStateFlow(0)
    private val dataChanges = MutableStateFlow(0)
    private val todayOpenRequests = MutableStateFlow(0)
    private fun handleNotificationIntent(intent: Intent?) {
        if (intent?.action == StillActivityNotification.OPEN_TODAY) {
            todayOpenRequests.value++
            intent.action = null
        }
    }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleNotificationIntent(intent)
    }
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            changes.value++
            if (intent?.action == GBApplication.ACTION_NEW_DATA) {
                val source = IntentCompat.getParcelableExtra(intent, GBDevice.EXTRA_DEVICE, GBDevice::class.java)
                val selected = StillUiPreferences(this@StillActivity).selection().id
                // Unknown-source broadcasts still invalidate conservatively.
                if (source == null || selected == null || source.address == selected) dataChanges.value++
            }
        }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleNotificationIntent(intent)
        enableEdgeToEdge(SystemBarStyle.dark(0xFF151F19.toInt()), SystemBarStyle.dark(0xFF151F19.toInt()))
        val preferences = StillUiPreferences(this)
        val repository = GadgetbridgeRepository()
        setContent {
            StillApp(repository, openLegacy = { startActivity(Intent(this, ControlCenterv2::class.java)) },
                changes = changes, dataChanges = dataChanges, todayOpenRequests = todayOpenRequests, weatherUpdates = GBApplication.app().weatherRepository.updates,
                weatherStatus = GBApplication.app().weatherRepository.genericStatus,
                openPair = { startActivity(Intent(this, DiscoveryActivityV2::class.java)) },
                refreshDeviceList = {
                    LocalBroadcastManager.getInstance(this).sendBroadcast(Intent(DeviceManager.ACTION_REFRESH_DEVICELIST))
                    GBApplication.deviceService().requestDeviceInfo()
                },
                openSettings = ::openWatchSettings, openPhoneSettings = ::openPhoneSettings,
                openData = { startActivity(Intent(this, DataManagementActivity::class.java)) },
                openAppSettings = { startActivity(Intent(this, SettingsActivity::class.java)) },
                editWatchProfile = { startActivity(Intent(this, AboutUserPreferencesActivity::class.java)) },
                openChannel = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        startActivity(Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                            .putExtra(Settings.EXTRA_CHANNEL_ID, GB.NOTIFICATION_CHANNEL_ID_CONNECTION_STATUS))
                    } else startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
                }, openWatchAction = ::openWatchAction, openFullWorkout = ::openFullWorkout,
                preferences = preferences,
                openPermissions = { openSystemSettings(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))) },
                openNotificationAccess = { openSystemSettings(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) },
                openBreezy = {
                    val launch = packageManager.getLaunchIntentForPackage("org.breezyweather")
                    if (launch != null) openSystemSettings(launch)
                    else Toast.makeText(this, "Open your weather provider and refresh its forecast.", Toast.LENGTH_SHORT).show()
                },
                forgetWatch = ::forgetWatch)
        }
    }
    private fun openFullWorkout(deviceId: String, workoutId: Long) {
        val device = GBApplication.app().deviceManager.getDeviceByAddress(deviceId) ?: return
        lifecycleScope.launch {
            val exists = try {
                withContext(Dispatchers.IO) {
                    GBApplication.acquireDbReadOnly().use { db ->
                        val dao = db.daoSession
                        val dbId = DBHelper.findDevice(device, dao)?.id ?: return@use false
                        dao.baseActivitySummaryDao.queryBuilder().where(BaseActivitySummaryDao.Properties.Id.eq(workoutId),
                            BaseActivitySummaryDao.Properties.DeviceId.eq(dbId)).count() == 1L
                    }
                }
            } catch (e: CancellationException) { throw e }
              catch (_: Exception) { false }
            val current = GBApplication.app().deviceManager.getDeviceByAddress(deviceId)
            if (exists && current != null) startActivity(WorkoutDetailsActivity.createSingleWorkoutIntent(this@StillActivity, workoutId, current))
            else Toast.makeText(this@StillActivity, "This workout is unavailable.", Toast.LENGTH_SHORT).show()
        }
    }
    private fun openWatchSettings(id: String, shortcut: DeviceShortcut?) {
        val device = GBApplication.app().deviceManager.getDeviceByAddress(id)
        if (device == null) {
            Toast.makeText(this, "The selected watch is no longer available.", Toast.LENGTH_SHORT).show()
            changes.value++
            return
        }
        if (shortcut == null) {
            DeviceSettingsActivity.start(this, device)
            return
        }
        val screen = deviceShortcutScreens(device)[shortcut]
        if (screen != null) {
            startActivity(Intent(this, DeviceSettingsActivity::class.java)
                .putExtra(GBDevice.EXTRA_DEVICE, device)
                .putExtra(DeviceSettingsActivity.MENU_ENTRY_POINT, DeviceSettingsActivity.MENU_ENTRY_POINTS.DEVICE_SETTINGS)
                .putExtra(AbstractSettingsActivityV2.EXTRA_PREF_SCREEN, screen))
        } else {
            Toast.makeText(this, "This section is no longer available. Opening all watch settings.", Toast.LENGTH_SHORT).show()
            DeviceSettingsActivity.start(this, device)
            changes.value++
        }
    }
    private fun openPhoneSettings(action: PhoneSettingsAction) {
        val target = when (action) {
            PhoneSettingsAction.NOTIFICATIONS -> NotificationManagementActivity::class.java
            PhoneSettingsAction.HEALTH_CONNECT -> HealthConnectPreferencesActivity::class.java
            PhoneSettingsAction.SLEEP_AS_ANDROID -> SleepAsAndroidPreferencesActivity::class.java
            PhoneSettingsAction.AUTOMATION -> AutomationsSettingsActivity::class.java
        }
        openSystemSettings(Intent(this, target))
    }
    private fun openSystemSettings(intent: Intent) {
        try { startActivity(intent) }
        catch (_: android.content.ActivityNotFoundException) {
            Toast.makeText(this, "Open the corresponding settings in Android manually.", Toast.LENGTH_SHORT).show()
        }
    }
    /** DeviceDeleteActivity starts deleting immediately; only call it after the explicit Compose confirmation. */
    private fun forgetWatch(watch: Watch, deleteFiles: Boolean) {
        val device = GBApplication.app().deviceManager.getDeviceByAddress(watch.id)
        if (device == null || device.type.name != watch.modelCode || device.isBusy) {
            Toast.makeText(this, "The selected watch is no longer available or is busy. Nothing was requested.", Toast.LENGTH_LONG).show()
            changes.value++
            return
        }
        startActivity(Intent(this, DeviceDeleteActivity::class.java)
            .putExtra(DeviceDeleteActivity.EXTRA_DEVICE, device)
            .putExtra(DeviceDeleteActivity.EXTRA_DELETE_FILES, deleteFiles))
    }
    private fun openWatchAction(id: String, action: WatchAction) {
        val device = GBApplication.app().deviceManager.getDeviceByAddress(id)
        val target = device?.let { d ->
            val c = d.deviceCoordinator
            when(action) {
                WatchAction.APPS -> if(d.isInitialized && c.supportsAppsManagement(d)) c.getAppsManagementActivity(d) else null
                WatchAction.INSTALL -> if(d.isInitialized && (c.supportsAppsManagement(d)||c.supportsFlashing(d))) OpenFwAppInstallerActivity::class.java else null
                WatchAction.ALARMS -> if(c.getAlarmSlotCount(d)>0) ConfigureAlarms::class.java else null
                WatchAction.REMINDERS -> if(c.getReminderSlotCount(d)>0) ConfigureReminders::class.java else null
            }
        }
        if(target==null || device==null) {
            Toast.makeText(this,"This action is not currently available.",Toast.LENGTH_SHORT).show()
            changes.value++
            return
        }
        startActivity(Intent(this,target).putExtra(GBDevice.EXTRA_DEVICE,device))
    }
    override fun onStart() {
        super.onStart()
        LocalBroadcastManager.getInstance(this).registerReceiver(receiver, IntentFilter().apply {
            addAction(GBDevice.ACTION_DEVICE_CHANGED)
            addAction(DeviceManager.ACTION_DEVICES_CHANGED)
            addAction(GBApplication.ACTION_NEW_DATA)
            addAction(StillConfigRequests.ACTION_CHANGED)
        })
        changes.value++
        dataChanges.value++
    }
    override fun onResume() {
        super.onResume()
        // Returning from system permissions can leave the activity started but paused.
        GBApplication.deviceService().requestDeviceInfo()
        notificationDevice(StillUiPreferences(this).selection())?.let(GBAutoFetchReceiver::fetchIfDue)
        StillActivityNotification.refreshAppearance()
    }
    override fun onStop() {
        LocalBroadcastManager.getInstance(this).unregisterReceiver(receiver)
        super.onStop()
    }
}

/** Resolve the screen keys used by the coordinator, including XML screens in a settings model.
 * Call on the main thread.
 */
internal fun deviceShortcutScreens(device: GBDevice): Map<DeviceShortcut, String> = try {
    val coordinator = device.deviceCoordinator
    val spec = coordinator.getDeviceSettings(device)
    val prefs = GBApplication.getDevicePrefs(device)
    val roots = spec?.items?.filterIsInstance<XmlScreenSetting>()
        ?.filter { it.visibleWhen?.invoke(prefs) != false }
        ?.map { it.screen.xml }
        ?: coordinator.getDeviceSpecificSettings(device)?.rootScreens.orEmpty()
    DeviceShortcut.entries.mapNotNull { shortcut ->
        val key = shortcut.availableScreen { candidate ->
            val screen = spec?.findScreen(candidate)
            if (screen != null) screen.visibleWhen?.invoke(prefs) != false
            else {
                val root = DeviceSpecificSettingsScreen.fromKey(candidate)?.xml
                    ?: R.xml.devicesettings_heartrate_sleep_alert_activity_stress_spo2
                        .takeIf { candidate == DeviceShortcut.HEALTH.screenKey }
                root != null && root in roots
            }
        }
        key?.let { shortcut to it }
    }.toMap()
} catch (_: RuntimeException) { emptyMap() }
