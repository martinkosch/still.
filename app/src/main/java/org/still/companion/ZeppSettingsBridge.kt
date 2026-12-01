// SPDX-License-Identifier: AGPL-3.0-or-later
package org.still.companion

import nodomain.freeyourgadget.gadgetbridge.GBApplication
import nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.DeviceSettingsUtils
import nodomain.freeyourgadget.gadgetbridge.devices.huami.zeppos.watches.AmazfitActive2RoundCoordinator
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice
import nodomain.freeyourgadget.gadgetbridge.service.devices.huami.zeppos.services.ZeppOsConfigService.ConfigArg

/** Uses only configuration keys from the existing Zepp OS service and its reported constraints. */
internal object ZeppSettingsBridge {
    private fun config(setting: WatchSetting) = when (setting) {
        WatchSetting.HEART_INTERVAL -> ConfigArg.HEART_RATE_ALL_DAY_MONITORING
        WatchSetting.ADVANCED_SLEEP -> ConfigArg.SLEEP_HIGH_ACCURACY_MONITORING
        WatchSetting.STRESS -> ConfigArg.STRESS_MONITORING
        WatchSetting.OXYGEN -> ConfigArg.SPO2_ALL_DAY_MONITORING
        WatchSetting.AOD -> ConfigArg.ALWAYS_ON_DISPLAY_MODE
    }
    fun read(device: GBDevice): List<WatchPreference> {
        val coordinator = device.deviceCoordinator as? AmazfitActive2RoundCoordinator ?: return emptyList()
        val prefs = GBApplication.getDeviceSpecificSharedPrefs(device.address)
        // Read a snapshot of existing prefs; never expose or copy arbitrary keys to the UI.
        val values = prefs.all
        return WatchSetting.entries.mapNotNull { setting ->
            if ((setting == WatchSetting.HEART_INTERVAL || setting == WatchSetting.AOD) && !coordinator.hasDisplay()) return@mapNotNull null
            val config = config(setting)
            val key = config.prefKey ?: return@mapNotNull null
            if (values[DeviceSettingsUtils.getPrefKnownConfig(config.name)] != true) return@mapNotNull null
            val reported = (values[DeviceSettingsUtils.getPrefPossibleValuesKey(key)] as? String)?.split(',').orEmpty()
            val options = settingOptions(setting, reported)
            val cached = if (setting.boolean) (values[key] as? Boolean)?.toString() else values[key] as? String
            if (options.isEmpty() || cached == null) return@mapNotNull null
            val state = StillConfigRequests.INSTANCE.view(device.address, config.name)
            val observed = state.reported() ?: cached
            val recognized = observed in options.map { it.value } || (setting == WatchSetting.AOD && observed == "scheduled")
            val label = options.firstOrNull { it.value == state.requested() }?.label ?: state.requested().orEmpty()
            val note = when (state.status()) {
                StillConfigRequests.Status.WAITING -> "Requested $label · awaiting report"
                StillConfigRequests.Status.MATCH -> "Watch reported $label"
                StillConfigRequests.Status.DIFFERENT -> "Watch reported a different value"
                StillConfigRequests.Status.TIMEOUT -> "No report received"
                StillConfigRequests.Status.NOT_SENT -> "Request not sent"
                else -> when {
                    state.reported() == null -> "Saved on phone"
                    state.reported() != cached -> "Local value differs · reconnect to refresh"
                    else -> null
                }
            }
            WatchPreference(setting, observed, options,
                recognized && (state.reported() == null || state.reported() == cached) && device.isInitialized && !device.isBusy && !StillConfigRequests.INSTANCE.pending(device.address),
                reported = state.reported() != null, requestState = note,
                waiting = state.status() == StillConfigRequests.Status.WAITING)
        }
    }
    /** Must be called on the main thread. Recheck support, state, and the proposed value. */
    fun request(device: GBDevice, setting: WatchSetting, expected: String?, value: String): RequestResult {
        val item = read(device).firstOrNull { it.setting == setting }
        when (settingDecision(item, expected, value)) {
            SettingDecision.UNAVAILABLE -> return RequestResult(false, "This value is not available, or the watch is not ready. Use the full settings if available.")
            SettingDecision.STALE -> return RequestResult(false, "The displayed value changed. Refresh and review it before trying again.")
            SettingDecision.NO_CHANGE -> return RequestResult(true, "No change requested.")
            SettingDecision.SEND -> Unit
        }
        val token = StillConfigRequests.INSTANCE.begin(device.address, config(setting).name, expected, value)
            ?: return RequestResult(false, "Another configuration request is pending, or the reported value changed.")
        try {
            GBApplication.deviceService(device).onSendConfiguration(token)
        } catch (e: Exception) {
            StillConfigRequests.INSTANCE.notSent(device.address, token)
            return RequestResult(false, "Configuration request could not be submitted.")
        }
        return RequestResult(true, "Configuration requested.")
    }
}
