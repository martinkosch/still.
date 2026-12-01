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
            val recognized = cached in options.map { it.value } || (setting == WatchSetting.AOD && cached == "scheduled")
            WatchPreference(setting, cached, options, recognized && device.isInitialized && !device.isBusy)
        }
    }
    /** Must be called on the main thread. Recheck support, state, and the proposed value. */
    fun request(device: GBDevice, setting: WatchSetting, expected: String?, value: String): String {
        val item = read(device).firstOrNull { it.setting == setting }
        when (settingDecision(item, expected, value)) {
            SettingDecision.UNAVAILABLE -> return "This value is not available, or the watch is not ready. Use the full settings if available."
            SettingDecision.STALE -> return "The cached value changed. Refresh and review it before trying again."
            SettingDecision.NO_CHANGE -> return "No change requested."
            SettingDecision.SEND -> Unit
        }
        val key = config(setting).prefKey ?: return "Configuration is unavailable."
        val prefs = GBApplication.getDeviceSpecificSharedPrefs(device.address)
        val editor = prefs.edit()
        if (setting.boolean) editor.putBoolean(key, value == "true") else editor.putString(key, value)
        // The upstream send-configuration handler reads this same preference. apply() updates memory immediately.
        editor.apply()
        // This is a queued request, not a watch acknowledgement. The upstream config-response path may update the cache later.
        GBApplication.deviceService(device).onSendConfiguration(key)
        return "Configuration requested. The saved value is local; watch acknowledgement has not been verified. Check it on the watch."
    }
}
