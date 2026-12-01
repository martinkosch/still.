// SPDX-License-Identifier: AGPL-3.0-or-later
package org.still.companion

import kotlinx.coroutines.CancellationException
import nodomain.freeyourgadget.gadgetbridge.GBApplication
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice
import nodomain.freeyourgadget.gadgetbridge.model.ActivityKind

/** Narrow, read-only path: no sleep, workout, Vitals, network or device-service queries. */
internal data class NotificationReadResult(val daily: NotificationDaily, val hadError: Boolean = false)

internal fun readNotificationDaily(device: GBDevice, key: NotificationDayKey, now: Long): NotificationReadResult {
    require(device.address == key.deviceId)
    val range = dayRange(key.date, key.zone)
    val observed = rangeThrough(range, now)
    if (observed.from > now) return NotificationReadResult(NotificationDaily())
    return GBApplication.acquireDbReadOnly().use { db ->
        val dao = db.daoSession
        val coordinator = device.deviceCoordinator
        // The capability checks are important: the Huami/Zepp minute records do not currently
        // declare active calories or distance. Workout totals cannot substitute for all-day data.
        val steps = coordinator.supportsStepCounter(device)
        val calories = coordinator.supportsActiveCalories(device)
        val distance = coordinator.supportsActivityDistance(device)
        var hadError = false
        val intervals = try { if (coordinator.supportsActivityTracking(device) && (steps || calories || distance)) {
            coordinator.getSampleProvider(device, dao)
                ?.getAllActivitySamples((observed.from / 1000).toInt(), ((observed.until - 1) / 1000).toInt())
                .orEmpty().filter { it.kind != ActivityKind.NOT_WORN }.map { sample ->
                    NotificationInterval(sample.timestamp * 1000L,
                        sample.steps.takeIf { steps && it >= 0 },
                        sample.heartRate.takeIf { it in 1..254 },
                        sample.activeCalories.takeIf { calories && it >= 0 },
                        sample.distanceCm.takeIf { distance && it >= 0 })
                }
        } else emptyList() } catch (e: CancellationException) { throw e } catch (_: Exception) { hadError = true; emptyList() }
        val intensity = try { if (coordinator.supportsPai(device) && coordinator.supportsPaiTime(device)) {
            coordinator.getPaiSampleProvider(device, dao)?.getAllSamples(observed.from, observed.until - 1)
                .orEmpty().mapNotNull { sample -> intensityMinutes(sample.timeModerate, sample.timeHigh)?.let { Point(sample.timestamp, it) } }
        } else emptyList() } catch (e: CancellationException) { throw e } catch (_: Exception) { hadError = true; emptyList() }
        // No common all-day floors provider exists for the target watch. Do not infer floors from
        // GPS elevation, workouts, stairs detected by the phone, or absent DB fields.
        NotificationReadResult(notificationDaily(intervals, intensity, range, now), hadError)
    }
}
