// SPDX-License-Identifier: AGPL-3.0-or-later
package org.still.companion

import android.app.Application
import android.graphics.Color
import android.view.ContextThemeWrapper
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.RemoteViews
import nodomain.freeyourgadget.gadgetbridge.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [24, 27, 35], application = Application::class)
class StillResourceCompatibilityTest {
    @Test
    fun launcherThemeRetainsItsColorsAcrossResourceVersions() {
        val context = ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.Theme_Still)
        val attributes = context.obtainStyledAttributes(intArrayOf(
            android.R.attr.windowBackground,
            android.R.attr.statusBarColor,
            android.R.attr.navigationBarColor,
            android.R.attr.colorAccent,
        ))
        try {
            for (index in 0..2) {
                assertTrue(attributes.hasValue(index))
                assertEquals(Color.rgb(0x15, 0x1f, 0x19), attributes.getColor(index, Color.MAGENTA))
            }
            assertEquals(Color.rgb(0x91, 0xb6, 0x9a), attributes.getColor(3, Color.MAGENTA))
        } finally {
            attributes.recycle()
        }
    }

    @Test
    @Config(sdk = [27, 35])
    fun supportedPlatformsExplicitlyKeepLightNavigationIcons() {
        val context = ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.Theme_Still)
        val attributes = context.obtainStyledAttributes(intArrayOf(android.R.attr.windowLightNavigationBar))
        try {
            assertTrue(attributes.hasValue(0))
            assertFalse(attributes.getBoolean(0, true))
        } finally {
            attributes.recycle()
        }
    }

    @Test
    fun notificationMetricInflatesWithFrameworkTint() {
        for (theme in listOf(android.R.style.Theme_Material_NoActionBar, android.R.style.Theme_Material_Light_NoActionBar)) {
            val context = ContextThemeWrapper(RuntimeEnvironment.getApplication(), theme)
            val remoteViews = RemoteViews(context.packageName, R.layout.still_notification_metric)
            remoteViews.setImageViewResource(R.id.still_notif_icon, R.drawable.still_notification_steps)
            val inflated = remoteViews.apply(context, FrameLayout(context))
            val icon = inflated.findViewById<ImageView>(R.id.still_notif_icon)
            assertEquals(ImageView::class.java, icon.javaClass)
            assertNotNull(icon.drawable)
            assertNotNull(icon.imageTintList)
            val colors = icon.context.obtainStyledAttributes(intArrayOf(android.R.attr.textColorPrimary))
            try {
                assertEquals(colors.getColorStateList(0)?.defaultColor, icon.imageTintList?.defaultColor)
            } finally {
                colors.recycle()
            }
        }
    }
}
