// SPDX-License-Identifier: AGPL-3.0-or-later
package nodomain.freeyourgadget.gadgetbridge.externalevents

import android.content.Context
import android.content.Intent
import nodomain.freeyourgadget.gadgetbridge.model.WeatherSpec
import nodomain.freeyourgadget.gadgetbridge.test.TestBase
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream

/** Run in mainlineDebug with the Android/Robolectric toolchain. Uses only synthetic weather. */
class GenericWeatherReceiverStillTest : TestBase() {
    private val receiver = GenericWeatherReceiver()
    private fun consent(enabled: Boolean) {
        app.getSharedPreferences("still_ui", Context.MODE_PRIVATE).edit()
            .putBoolean("accept_generic_weather", enabled).commit()
    }
    private fun sendJson(json: String) = receiver.onReceive(app, Intent(GenericWeatherReceiver.ACTION_GENERIC_WEATHER)
        .putExtra(GenericWeatherReceiver.EXTRA_WEATHER_JSON, json))
    private fun sendGzip(json: String) {
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { it.write(json.toByteArray(Charsets.UTF_8)) }
        receiver.onReceive(app, Intent(GenericWeatherReceiver.ACTION_GENERIC_WEATHER)
            .putExtra(GenericWeatherReceiver.EXTRA_WEATHER_GZ, out.toByteArray()))
    }
    @Test fun genericIntakeIsOptInAndPreservesCacheOnRejectedPayload() {
        assumeTrue(app.packageName.startsWith("org.still.companion"))
        val existing = WeatherSpec.createTestWeather()
        app.weatherRepository.setWeatherSpec(listOf(existing))
        consent(false)
        sendJson("""{"timestamp":1800000000,"location":"Synthetic","currentTemp":288}""")
        assertSame(existing, app.weatherRepository.getWeatherSpec())
        consent(true)
        sendGzip("""[{"timestamp":1800000000,"location":"Synthetic","currentTemp":288},{"timestamp":1800000000,"location":"Second","currentTemp":290}]""")
        val snapshot = app.weatherRepository.getWeatherSpecs()
        assertEquals(2, snapshot.size)
        assertEquals("Synthetic", snapshot.first().location)
        assertEquals(288, snapshot.first().currentTemp)
        sendGzip("[]")
        sendJson("{\"location\":")
        assertSame(snapshot, app.weatherRepository.getWeatherSpecs())
        sendJson("""{"timestamp":1800000000,"location":"Legacy","currentTemp":291}""")
        assertEquals("Legacy", app.weatherRepository.getWeatherSpec()?.location)
        consent(false)
    }
}
