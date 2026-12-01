// SPDX-License-Identifier: AGPL-3.0-or-later
package org.still.companion

val dashboardMetrics = listOf(Metric.HRV, Metric.STEPS, Metric.SLEEP, Metric.OXYGEN, Metric.RESPIRATION, Metric.TEMPERATURE)

/** Only optional Today cards are configurable. Heart rate/resting HR and History stay available. */
data class DashboardLayout private constructor(val order: List<Metric>, val hidden: Set<Metric>, val showNight: Boolean) {
    val visible: List<Metric> get() = order.filterNot { it in hidden }
    fun toggle(metric: Metric): DashboardLayout {
        if (metric !in dashboardMetrics) return this
        return copy(hidden = if (metric in hidden) hidden - metric else hidden + metric)
    }
    fun move(metric: Metric, delta: Int): DashboardLayout {
        val index = order.indexOf(metric)
        if (index < 0 || delta !in listOf(-1, 1) || index + delta !in order.indices) return this
        val result = order.toMutableList().apply { removeAt(index); add(index + delta, metric) }
        return copy(order = result.toList())
    }
    fun night(show: Boolean) = copy(showNight = show)
    companion object {
        fun decode(order: String? = null, hidden: String? = null, showNight: Boolean = true): DashboardLayout {
            fun parse(value: String?) = value.orEmpty().split(',').mapNotNull { name -> dashboardMetrics.firstOrNull { it.name == name } }.distinct()
            val known = parse(order)
            return DashboardLayout(known + dashboardMetrics.filterNot { it in known }, parse(hidden).toSet(), showNight)
        }
    }
}
