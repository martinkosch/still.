// SPDX-License-Identifier: AGPL-3.0-or-later
package org.still.companion

import android.content.Context

/** Private presentation-only preferences. No watch identity, credentials or health data. */
class StillUiPreferences(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("still_ui", Context.MODE_PRIVATE)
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
    fun protectScreens() = prefs.getBoolean("protect_still_screens", false)
    fun saveScreenProtection(enabled: Boolean) { prefs.edit().putBoolean("protect_still_screens", enabled).apply() }
}
