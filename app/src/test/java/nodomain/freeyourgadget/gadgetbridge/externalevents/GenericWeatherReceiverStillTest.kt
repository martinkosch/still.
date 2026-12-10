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
        val now = System.currentTimeMillis() / 1000L
        val existing = WeatherSpec.createTestWeather()
        app.weatherRepository.setWeatherSpec(listOf(existing))
        consent(false)
        sendJson("""{"timestamp":$now,"location":"Synthetic","currentTemp":288}""")
        assertSame(existing, app.weatherRepository.getWeatherSpec())
        consent(true)
        sendGzip("""[{"timestamp":$now,"location":"Synthetic","currentTemp":288},{"timestamp":$now,"location":"Second","currentTemp":290}]""")
        val snapshot = app.weatherRepository.getWeatherSpecs()
        assertEquals(2, snapshot.size)
        assertEquals("Synthetic", snapshot.first().location)
        assertEquals(288, snapshot.first().currentTemp)
        val revision = app.weatherRepository.updates.value
        sendGzip("[]")
        sendJson("{\"location\":")
        sendJson("{}")
        sendJson("""{"currentTemp":0}""")
        sendJson("""{"currentTemp":"288"}""")
        sendJson("""{"timestamp":${now + 3600},"currentTemp":288}""")
        sendJson("""{"timestamp":"$now","currentTemp":288}""")
        sendJson("""{"timestamp":0,"currentTemp":288}""")
        sendJson("""{"currentTemp":288} {}""")
        sendJson("""{"timestamp":${now-1},"location":"Synthetic","currentTemp":289}""")
        sendJson("""{"timestamp":${now-21601},"location":"Another location","currentTemp":288}""")
        sendJson("""{"timestamp":$now,"location":"Synthetic","currentTemp":288,"forecasts":[{"minTemp":-50,"maxTemp":280}]}""")
        sendJson("""{"timestamp":$now,"location":"Synthetic","currentTemp":288,"hourly":[{"timestamp":0,"temp":288}]}""")
        sendJson("""{"timestamp":$now,"location":"Synthetic","currentTemp":288,"hourly":[{"timestamp":${now+3600},"temp":288,"humidity":101}]}""")
        sendGzip("""[{"timestamp":$now,"location":"New valid location","currentTemp":288},{"timestamp":${now-1},"location":"Second","currentTemp":291}]""")
        sendGzip("""[{"timestamp":$now,"location":"Valid first location","currentTemp":289},{}]""")
        receiver.onReceive(app, Intent(GenericWeatherReceiver.ACTION_GENERIC_WEATHER)
            .putExtra(GenericWeatherReceiver.EXTRA_WEATHER_JSON, """{"timestamp":$now,"currentTemp":288}""")
            .putExtra(GenericWeatherReceiver.EXTRA_WEATHER_SECONDARY_JSON, "[{}]"))
        assertSame(snapshot, app.weatherRepository.getWeatherSpecs())
        assertEquals(revision, app.weatherRepository.updates.value)
        sendJson("""{"timestamp":$now,"location":"Legacy","currentTemp":291}""")
        assertEquals("Legacy", app.weatherRepository.getWeatherSpec()?.location)
        sendJson("""{"location":"Legacy receipt time","currentTemp":288}""")
        val timestamp = app.weatherRepository.getWeatherSpec()!!.timestamp.toLong()
        assertTrue(timestamp in now..(System.currentTimeMillis() / 1000L))
        consent(false)
    }

    @Test fun breezyDayNightExtremaAndIncompleteForecastRowsKeepCurrentWeather() {
        assumeTrue(app.packageName.startsWith("org.still.companion"))
        consent(true)
        val now = System.currentTimeMillis() / 1000L
        sendGzip("""[{"timestamp":$now,"location":"Breezy fixture","currentTemp":281,
            "todayMinTemp":284,"todayMaxTemp":282,"currentHumidity":null,
            "forecasts":[{"minTemp":284,"maxTemp":280},{"maxTemp":278},{"minTemp":271,"maxTemp":279}],
            "hourly":[{"timestamp":${now+3600},"temp":null},{"timestamp":${now+7200},"temp":282}]}]""")
        val spec = checkNotNull(app.weatherRepository.getWeatherSpec())
        assertEquals(281, spec.currentTemp)
        assertEquals(282, spec.todayMinTemp)
        assertEquals(284, spec.todayMaxTemp)
        assertEquals(280, spec.forecasts.single().minTemp)
        assertEquals(284, spec.forecasts.single().maxTemp)
        assertEquals((now + 7200).toInt(), spec.hourly.single().timestamp)
        consent(false)
    }
    @Test fun dashboardWeatherUsesOnlyAcceptedPrimaryFields() {
        assumeTrue(app.packageName.startsWith("org.still.companion"))
        consent(true)
        val now=System.currentTimeMillis()/1000L
        sendGzip("""[{"timestamp":$now,"location":"Primary","currentTemp":281,"precipProbability":0,"uvIndex":0,"airQuality":{"aqi":34},"hourly":[{"timestamp":${now+3600},"temp":282,"windSpeed":0,"feelsLikeTemp":279}]},{"timestamp":$now,"location":"Secondary","currentTemp":290,"windSpeed":50}]""")
        val input=checkNotNull(app.weatherRepository.getDashboardWeather())
        assertEquals(281,input.tempK);assertEquals(0,input.rain);assertNull(input.wind);assertNull(input.feelsK)
        assertEquals(34,input.aqi);assertEquals(0.0,input.uvIndex!!,0.0)
        assertEquals(0.0,input.hours.single().wind!!,0.0);assertEquals(279,input.hours.single().feelsK)
        sendJson("""{"timestamp":${now-1},"location":"Primary","currentTemp":288}""")
        assertSame(input,app.weatherRepository.getDashboardWeather())
        sendJson("""{"location":"Legacy","currentTemp":288}""")
        assertNull(app.weatherRepository.getDashboardWeather()) // receipt time is not issuance
        consent(false)
    }

}
