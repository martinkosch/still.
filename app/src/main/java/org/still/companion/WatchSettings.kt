// SPDX-License-Identifier: AGPL-3.0-or-later
package org.still.companion

/** An allowlist, not a second store of device preferences. */
enum class WatchSetting(val title: String, val group: String, val boolean: Boolean = false) {
    HEART_INTERVAL("Heart rate interval", "Health monitoring"),
    ADVANCED_SLEEP("Advanced sleep monitoring", "Health monitoring", true),
    STRESS("Stress monitoring", "Health monitoring", true),
    OXYGEN("Automatic SpO\u2082", "Health monitoring", true),
    AOD("Always-on display", "Watch");
}
data class SettingOption(val value: String, val label: String)
data class WatchPreference(val setting: WatchSetting, val cached: String?, val options: List<SettingOption>, val editable: Boolean,
    val reported: Boolean = false, val requestState: String? = null, val waiting: Boolean = false) {
    val displayValue: String get() = options.firstOrNull { it.value == cached }?.label
        ?: if (setting == WatchSetting.AOD && cached == "scheduled") "Scheduled" else "Unknown"
    fun permits(value: String) = editable && options.any { it.value == value }
}
enum class SettingDecision { UNAVAILABLE, STALE, NO_CHANGE, SEND }
fun settingDecision(item: WatchPreference?, expected: String?, value: String): SettingDecision = when {
    item == null || !item.permits(value) -> SettingDecision.UNAVAILABLE
    item.cached != expected -> SettingDecision.STALE
    item.cached == value -> SettingDecision.NO_CHANGE
    else -> SettingDecision.SEND
}
enum class WatchAction(val title: String, val group: String) {
    APPS("Watchfaces and apps", "Watch"), INSTALL("Install local file", "Advanced"),
    ALARMS("Alarms", "Everyday features"), REMINDERS("Reminders", "Everyday features")
}

/** Intersect known upstream values with the device's reported constraints. No guessed defaults. */
fun settingOptions(setting: WatchSetting, reported: Collection<String> = emptyList()): List<SettingOption> {
    val known = when (setting) {
        WatchSetting.HEART_INTERVAL -> listOf(
            "0" to "Off", "-1" to "Smart", "60" to "1 minute", "300" to "5 minutes", "600" to "10 minutes",
            "900" to "15 minutes", "1200" to "20 minutes", "1800" to "30 minutes", "2700" to "45 minutes", "3600" to "1 hour"
        )
        // Schedules and their start/end values stay in the original full settings screen.
        WatchSetting.AOD -> listOf("off" to "Off", "automatic" to "Automatic", "always" to "Always")
        else -> listOf("false" to "Off", "true" to "On")
    }
    return known.filter { setting.boolean || it.first in reported }.map { SettingOption(it.first, it.second) }
}

/** Device navigation is separate from the watch's cached configuration. */
enum class DeviceSection(val title: String) {
    WATCH("Watch"), HEALTH("Health monitoring"), EVERYDAY("Everyday features"),
    NOTIFICATIONS("Notifications"), INTEGRATIONS("Integrations"), DATA("Data management"),
    APP("App settings"), ADVANCED("Advanced")
}

enum class DeviceShortcut(
    val title: String, val section: DeviceSection, val screenKey: String, val alternateScreenKey: String? = null,
) {
    DISPLAY("Display and watchface settings", DeviceSection.WATCH, "pref_screen_display"),
    HEALTH("More health settings", DeviceSection.HEALTH, "pref_screen_heartrate_monitoring", "pref_screen_health"),
    WORKOUT("Workout settings", DeviceSection.HEALTH, "pref_screen_workout"),
    CALENDAR("Calendar settings", DeviceSection.EVERYDAY, "pref_screen_calendar"),
    CALLS("Watch notification settings", DeviceSection.NOTIFICATIONS, "pref_screen_calls_and_notifications", "pref_screen_notifications");

    internal fun availableScreen(hasScreen: (String) -> Boolean): String? =
        screenKey.takeIf(hasScreen) ?: alternateScreenKey?.takeIf(hasScreen)
}

enum class PhoneSettingsAction(val title: String, val section: DeviceSection) {
    NOTIFICATIONS("Notification forwarding", DeviceSection.NOTIFICATIONS),
    HEALTH_CONNECT("Health Connect", DeviceSection.INTEGRATIONS),
    SLEEP_AS_ANDROID("Sleep as Android", DeviceSection.INTEGRATIONS),
    AUTOMATION("Automation", DeviceSection.INTEGRATIONS)
}

enum class DevicePrimary { PAIR, SYNC, RECONNECT, NONE }
fun devicePrimary(watch: Watch?, loaded: Boolean): DevicePrimary = when {
    !loaded -> DevicePrimary.NONE
    watch == null -> DevicePrimary.PAIR
    watch.canSync -> DevicePrimary.SYNC
    watch.canReconnect -> DevicePrimary.RECONNECT
    else -> DevicePrimary.NONE
}
