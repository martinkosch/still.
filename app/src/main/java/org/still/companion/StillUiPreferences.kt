// SPDX-License-Identifier: AGPL-3.0-or-later
package org.still.companion

import android.content.Context
import nodomain.freeyourgadget.gadgetbridge.GBApplication

/** App-private presentation preferences, including the selected device identifier. No credentials or health records. */
class StillUiPreferences(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("still_ui", Context.MODE_PRIVATE)
    fun selection() = WatchSelection(prefs.getString("selected_watch_id", null), prefs.getBoolean("watch_choice_required", false))
    fun saveSelection(selection: WatchSelection) {
        prefs.edit().putString("selected_watch_id", selection.id).putBoolean("watch_choice_required", selection.needsChoice).apply()
    }
    fun firstRun() = GBApplication.getPrefs().getBoolean("first_run", true)
    fun finishFirstRun() { GBApplication.getPrefs().preferences.edit().putBoolean("first_run", false).apply() }
    fun dashboard(): DashboardLayout = DashboardLayout.decode(
        prefs.getString("dashboard_order", null), prefs.getString("dashboard_hidden", null), prefs.getBoolean("dashboard_night", true))
    fun saveDashboard(layout: DashboardLayout) {
        prefs.edit().putString("dashboard_order", layout.order.joinToString(",") { it.name })
            .putString("dashboard_hidden", layout.hidden.joinToString(",") { it.name })
            .putBoolean("dashboard_night", layout.showNight).apply()
    }
    fun fahrenheit() = prefs.getBoolean("weather_fahrenheit", false)
    fun saveFahrenheit(enabled: Boolean) { prefs.edit().putBoolean("weather_fahrenheit", enabled).apply() }
    fun acceptsWeather() = prefs.getBoolean("accept_generic_weather", false)
    fun saveAcceptsWeather(enabled: Boolean) { prefs.edit().putBoolean("accept_generic_weather", enabled).apply() }
}
