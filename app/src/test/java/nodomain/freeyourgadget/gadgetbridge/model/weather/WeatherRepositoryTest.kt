package nodomain.freeyourgadget.gadgetbridge.model.weather

import com.google.gson.Gson
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import nodomain.freeyourgadget.gadgetbridge.model.WeatherSpec
import nodomain.freeyourgadget.gadgetbridge.test.TestBase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Test
import org.still.companion.DashboardWeatherInput
import java.io.File
import java.nio.file.Files
import java.time.LocalDate

class WeatherRepositoryTest : TestBase() {
    private val repository: WeatherRepository
        get() = app.weatherRepository

    @Test
    fun startsEmpty() {
        assertNull(repository.getWeatherSpec())
        assertEquals(emptyList<WeatherSpec>(), repository.getWeatherSpecs())
    }

    @Test
    fun updatesReplaceTheWholeSnapshot() {
        val first = WeatherSpec.createTestWeather()
        repository.setWeatherSpec(listOf(first))
        val before = repository.getWeatherSpecs()

        val second = WeatherSpec.createTestWeather()
        repository.setWeatherSpec(listOf(second))

        // A reader holding the old snapshot keeps seeing it whole, it is never cleared in place
        assertEquals(listOf(first), before)
        assertSame(second, repository.getWeatherSpec())
    }

    @Test
    fun aCacheLoadThatFinishesAfterAnUpdateIsDiscarded() {
        val loadStartedAt = repository.currentVersion()
        val fresh = WeatherSpec.createTestWeather()
        repository.setWeatherSpec(listOf(fresh))

        repository.onCacheLoaded(loadStartedAt, listOf(WeatherSpec.createTestWeather()))

        assertEquals(listOf(fresh), repository.getWeatherSpecs())
    }

    @Test
    fun aCacheLoadWithNoUpdateInBetweenIsApplied() {
        val loadStartedAt = repository.currentVersion()
        val cached = WeatherSpec.createTestWeather()

        repository.onCacheLoaded(loadStartedAt, listOf(cached))

        assertEquals(listOf(cached), repository.getWeatherSpecs())
    }

    @Test
    fun cachedDashboardWeatherBelongsToTheCachedPrimaryObservation() {
        val cached = WeatherSpec.createTestWeather()
        val companion = DashboardWeatherInput(cached.timestamp.toLong(), 281, null, null, null,
            null, null, null, null, null, emptyList(), LocalDate.of(2026, 12, 8), "UTC", 34, 0.0)
        repository.onCacheLoaded(repository.currentVersion(), listOf(cached), companion)
        assertSame(companion, repository.getDashboardWeather())
        repository.onCacheLoaded(repository.currentVersion(), listOf(cached), companion.copy(observedAt = 1))
        assertNull(repository.getDashboardWeather())
    }

    @Test
    fun persistedCompanionWeatherRoundTripsAndTheLegacyCacheStillLoads() = runBlocking {
        val directory = Files.createTempDirectory("still-weather-cache").toFile()
        try {
            val weather = WeatherSpec.createTestWeather()
            val companion = DashboardWeatherInput(weather.timestamp.toLong(), 281, null, null, null,
                0, null, 800, null, null, emptyList(), LocalDate.of(2026, 12, 8), "UTC", 34, 0.0)
            suspend fun load(): Pair<Int, DashboardWeatherInput?> {
                val loaded = CompletableDeferred<Pair<Int, DashboardWeatherInput?>>()
                WeatherCacheManager(directory, true).load { specs, dashboard ->
                    loaded.complete(specs.single().timestamp to dashboard)
                }
                return withTimeout(5_000) { loaded.await() }
            }
            checkNotNull(WeatherCacheManager(directory, true).save(listOf(weather), companion)).join()
            assertEquals(weather.timestamp to companion, load())
            File(directory, "weatherCache.bin").writeText(Gson().toJson(listOf(weather)))
            assertEquals(weather.timestamp to null, load())
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun revisionFlowReportsAcceptedUpdatesButNotDiscardedCacheLoads() {
        val firstRevision = repository.updates.value
        val loadStartedAt = repository.currentVersion()
        repository.setWeatherSpec(listOf(WeatherSpec.createTestWeather()))
        assertEquals(firstRevision + 1L, repository.updates.value)
        repository.onCacheLoaded(loadStartedAt, listOf(WeatherSpec.createTestWeather()))
        assertEquals(firstRevision + 1L, repository.updates.value)
        repository.onCacheLoaded(repository.currentVersion(), listOf(WeatherSpec.createTestWeather()))
        assertEquals(firstRevision + 2L, repository.updates.value)
    }

    @Test
    fun snapshotsAreNotAffectedByTheSourceCollectionOrCallers() {
        val source = mutableListOf(WeatherSpec.createTestWeather())
        repository.setWeatherSpec(source)
        source.clear()

        assertEquals(1, repository.getWeatherSpecs().size)
        assertThrows(UnsupportedOperationException::class.java) {
            (repository.getWeatherSpecs() as MutableList<WeatherSpec>).clear()
        }
    }
}
