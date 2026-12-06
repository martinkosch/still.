// SPDX-License-Identifier: AGPL-3.0-or-later
package org.still.companion

import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice
import nodomain.freeyourgadget.gadgetbridge.model.DeviceType
import nodomain.freeyourgadget.gadgetbridge.test.TestBase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DeviceShortcutRoutesTest : TestBase() {
    @Test
    fun active2ExposesItsCalendarAndNotificationScreens() {
        val device = GBDevice("02:00:00:00:00:01", "Active 2", "Active 2", "", DeviceType.AMAZFITACTIVE2)
        val screens = deviceShortcutScreens(device)
        assertEquals("pref_screen_calendar", screens[DeviceShortcut.CALENDAR])
        assertEquals("pref_screen_calls_and_notifications", screens[DeviceShortcut.CALLS])
    }

    @Test
    fun huaweiGt2ExposesItsSeparateNotificationScreen() {
        val device = GBDevice("02:00:00:00:00:02", "Watch GT2", "Watch GT2", "", DeviceType.HUAWEIWATCHGT2)
        val screens = deviceShortcutScreens(device)
        assertEquals("pref_screen_notifications", screens[DeviceShortcut.CALLS])
        assertNull(screens[DeviceShortcut.CALENDAR])
    }
}
