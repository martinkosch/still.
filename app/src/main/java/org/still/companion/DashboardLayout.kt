// SPDX-License-Identifier: AGPL-3.0-or-later
package org.still.companion

val dashboardMetrics = listOf(Metric.HEART, Metric.RESTING, Metric.STEPS, Metric.PHONE_STEPS, Metric.STRESS, Metric.HRV,
    Metric.OXYGEN, Metric.RESPIRATION,
    Metric.PAI, Metric.INTENSITY, Metric.VO2, Metric.SLEEP, Metric.SLEEP_SCORE, Metric.WRIST_TEMPERATURE)

internal enum class CardCategory(val heading: String) {
    HEART("Heart"), ACTIVITY("Activity"), RECOVERY("Recovery"), FITNESS("Fitness"), SLEEP("Sleep")
}

internal fun cardCategory(metric: Metric) = when (metric) {
    Metric.HEART, Metric.RESTING -> CardCategory.HEART
    Metric.STEPS, Metric.PHONE_STEPS -> CardCategory.ACTIVITY
    Metric.PAI, Metric.INTENSITY, Metric.VO2 -> CardCategory.FITNESS
    Metric.SLEEP, Metric.SLEEP_SCORE, Metric.WRIST_TEMPERATURE, Metric.TEMPERATURE -> CardCategory.SLEEP
    else -> CardCategory.RECOVERY
}

/** Keep adjacent sections together without overriding a customized card order. */
internal fun cardSections(metrics: List<Metric>): List<List<Metric>> {
    val sections = mutableListOf<MutableList<Metric>>()
    for (metric in metrics) {
        val last = sections.lastOrNull()
        if (last == null || cardCategory(last.first()) != cardCategory(metric)) sections.add(mutableListOf(metric))
        else last.add(metric)
    }
    return sections
}

private val previousTodayOrder = listOf(Metric.HRV, Metric.STEPS, Metric.SLEEP, Metric.OXYGEN, Metric.RESPIRATION, Metric.STRESS)
private val previousHistoryOrder = listOf(Metric.RESTING, Metric.HRV, Metric.SLEEP, Metric.HEART, Metric.STEPS,
    Metric.OXYGEN, Metric.RESPIRATION, Metric.STRESS)

data class DashboardLayout private constructor(
    val order: List<Metric>,
    val hidden: Set<Metric>,
    val showNight: Boolean,
) {
    val visible: List<Metric> get() = order.filterNot { it in hidden }
    fun toggle(metric: Metric): DashboardLayout {
        if (metric !in order) return this
        return copy(hidden = if (metric in hidden) hidden - metric else hidden + metric)
    }
    fun move(metric: Metric, delta: Int): DashboardLayout {
        val index = order.indexOf(metric)
        if (delta !in listOf(-1, 1) || index < 0) return this
        return moveTo(metric, index + delta)
    }
    fun moveTo(metric: Metric, destination: Int): DashboardLayout {
        val index = order.indexOf(metric)
        if (index < 0 || destination !in order.indices || destination == index) return this
        val result = order.toMutableList().apply { removeAt(index); add(destination, metric) }
        return copy(order = result.toList())
    }
    fun night(show: Boolean) = copy(showNight = show)
    companion object {
        fun decode(order: String? = null, hidden: String? = null, showNight: Boolean = true): DashboardLayout {
            fun parse(value: String?) = value.orEmpty().split(',').mapNotNull { name -> dashboardMetrics.firstOrNull { it.name == name } }.distinct()
            val known = parse(order).toMutableList()
            if (known == previousTodayOrder || known == previousHistoryOrder) known.clear()
            if (Metric.HEART !in known) known.add(0, Metric.HEART)
            if (Metric.RESTING !in known) known.add(known.indexOf(Metric.HEART) + 1, Metric.RESTING)
            val watchSteps = known.indexOf(Metric.STEPS)
            if (watchSteps >= 0 && Metric.PHONE_STEPS !in known) known.add(watchSteps + 1, Metric.PHONE_STEPS)
            return DashboardLayout(known + dashboardMetrics.filterNot { it in known }, parse(hidden).toSet(), showNight)
        }

        internal fun migrate(day: DashboardLayout, trends: DashboardLayout): DashboardLayout {
            if (day.order == dashboardMetrics && day.hidden.isEmpty()) return trends.night(day.showNight)
            return day.copy(hidden = (day.hidden - Metric.RESTING) + trends.hidden.filter { it == Metric.RESTING })
        }
    }
}
