// SPDX-License-Identifier: AGPL-3.0-or-later
package org.still.companion

import android.content.Context
import nodomain.freeyourgadget.gadgetbridge.GBApplication
import nodomain.freeyourgadget.gadgetbridge.model.ActivityUser
import java.time.LocalDate

/** App-private presentation preferences, including the selected device identifier. No credentials or health records. */
class StillUiPreferences(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("still_ui", Context.MODE_PRIVATE)
    // Upstream remains the single profile source. Only confirmation metadata is stored here.
    private fun upstreamValue(key: String): String? = GBApplication.getPrefs().preferences.all[key]?.let {
        when(it) { is String -> it; is Int -> it.toString(); else -> null }
    }
    fun rawProfileBirth() = upstreamValue(ActivityUser.PREF_USER_DATE_OF_BIRTH)
    fun rawProfileSex() = upstreamValue(ActivityUser.PREF_USER_GENDER)
    fun profileHeight() = upstreamValue(ActivityUser.PREF_USER_HEIGHT_CM)?.toIntOrNull()?.takeIf { it > 0 }
    fun profileWeight() = upstreamValue(ActivityUser.PREF_USER_WEIGHT_KG)?.toIntOrNull()?.takeIf { it > 0 }
    fun profileStepLength() = upstreamValue(ActivityUser.PREF_USER_STEP_LENGTH_CM)?.toIntOrNull()?.takeIf { it > 0 }
    fun stepGoal(): Int = ActivityUser().stepsGoal
    fun saveStepGoal(goal: Int) {
        require(goal > 0)
        if (goal == stepGoal()) return
        val key = ActivityUser.PREF_USER_STEPS_GOAL
        GBApplication.getPrefs().preferences.edit().putString(key, goal.toString()).apply()
        GBApplication.deviceService().onSendConfiguration(key)
    }
    fun referenceProfile(today: LocalDate) = confirmedProfile(rawProfileBirth(),rawProfileSex(),
        prefs.getString("reference_birth_reviewed",null),prefs.getString("reference_sex_reviewed",null),today)
    fun reviewProfile(birth: String?, sex: String?, today: LocalDate): Boolean {
        // Re-check the displayed inputs at confirmation, rather than accepting a changed/default value.
        if (birth != rawProfileBirth() || sex != rawProfileSex() || parseProfileBirth(birth,today)==null) return false
        prefs.edit().putString("reference_birth_reviewed",birth)
            .putString("reference_sex_reviewed",sex?.takeIf { parseReferenceSex(it)!=null }).apply()
        return true
    }
    fun clearReferenceProfile() { prefs.edit().remove("reference_birth_reviewed").remove("reference_sex_reviewed").apply() }
    fun selection() = WatchSelection(prefs.getString("selected_watch_id", null), prefs.getBoolean("watch_choice_required", false))
    fun saveSelection(selection: WatchSelection) {
        prefs.edit().putString("selected_watch_id", selection.id).putBoolean("watch_choice_required", selection.needsChoice).apply()
    }
    fun firstRun() = GBApplication.getPrefs().getBoolean("first_run", true)
    fun finishFirstRun() { GBApplication.getPrefs().preferences.edit().putBoolean("first_run", false).apply() }
    fun dashboard(): DashboardLayout {
        val showNight = prefs.getBoolean("dashboard_night", true)
        fun load(key: String) = DashboardLayout.decode(prefs.getString("${key}_order", null),
            prefs.getString("${key}_hidden", null), showNight)
        return if (prefs.contains("activity_order")) load("activity")
            else DashboardLayout.migrate(load("dashboard"), load("history"))
    }
    fun saveDashboard(layout: DashboardLayout) {
        prefs.edit().putString("activity_order", layout.order.joinToString(",") { it.name })
            .putString("activity_hidden", layout.hidden.joinToString(",") { it.name })
            .putBoolean("dashboard_night", layout.showNight).apply()
    }
    fun showPlotGuides() = prefs.getBoolean("show_plot_guides", false)
    fun saveShowPlotGuides(enabled: Boolean) { prefs.edit().putBoolean("show_plot_guides", enabled).apply() }

    internal fun notificationLayout(deviceId: String?): NotificationLayout {
        val key = notificationLayoutKey(deviceId)
        return NotificationLayout.decode(prefs.getString("${key}_order", null), prefs.getString("${key}_hidden", null))
    }

    internal fun saveNotificationLayout(deviceId: String?, layout: NotificationLayout) {
        val key = notificationLayoutKey(deviceId)
        prefs.edit().putString("${key}_order", layout.order.joinToString(",") { it.name })
            .putString("${key}_hidden", layout.hidden.joinToString(",") { it.name }).apply()
    }

    internal companion object {
        const val NOTIFICATION_LAYOUT_PREFIX = "daily_notification_"
        private fun notificationLayoutKey(deviceId: String?) = NOTIFICATION_LAYOUT_PREFIX + (deviceId ?: "phone")
    }
    fun fahrenheit() = prefs.getBoolean("weather_fahrenheit", false)
    fun saveFahrenheit(enabled: Boolean) { prefs.edit().putBoolean("weather_fahrenheit", enabled).apply() }
    fun acceptsWeather() = prefs.getBoolean("accept_generic_weather", false)
    fun saveAcceptsWeather(enabled: Boolean) { prefs.edit().putBoolean("accept_generic_weather", enabled).apply() }
}
