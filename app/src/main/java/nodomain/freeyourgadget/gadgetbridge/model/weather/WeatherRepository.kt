package nodomain.freeyourgadget.gadgetbridge.model.weather

import android.content.Context
import nodomain.freeyourgadget.gadgetbridge.externalevents.WeatherPayloadValidation
import androidx.annotation.VisibleForTesting
import dagger.hilt.android.qualifiers.ApplicationContext
import nodomain.freeyourgadget.gadgetbridge.model.WeatherSpec
import nodomain.freeyourgadget.gadgetbridge.util.GBPrefs
import org.slf4j.LoggerFactory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.Job
import java.util.Collections
import javax.inject.Inject
import javax.inject.Singleton
import org.still.companion.DashboardWeatherInput

enum class GenericWeatherStatus { WAITING, ACCEPTED, STALE, REJECTED }

/**
 * Holds the latest weather received from the weather provider app, and persists it to the cache
 * when the "cache_weather" preference is enabled.
 */
@Singleton
class WeatherRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val prefs: GBPrefs,
) {
    /**
     * An unmodifiable snapshot, replaced as a whole on every update, so that readers on other
     * threads never see a partially updated list.
     */
    @Volatile
    private var weatherSpecs: List<WeatherSpec> = emptyList()

    @Volatile
    private var cacheManager: WeatherCacheManager? = null

    @Volatile
    var cacheLoad: Job? = null
        private set

    /** Guards [version] and every write to [weatherSpecs]. */
    private val lock = Any()
    // The presence-aware companion fields belong to the same accepted primary observation.
    private var dashboardWeather: DashboardWeatherInput? = null

    fun getDashboardWeather(): DashboardWeatherInput? = synchronized(lock) { dashboardWeather }

    private val _updates = MutableStateFlow(0L)
    val updates: StateFlow<Long> = _updates.asStateFlow()
    private val _genericStatus = MutableStateFlow(GenericWeatherStatus.WAITING)
    val genericStatus = _genericStatus.asStateFlow()

    fun reportGenericWeather(status: GenericWeatherStatus) {
        _genericStatus.value = status
    }

    /** Incremented on every [setWeatherSpec], so a cache load can tell if newer weather arrived. */
    private var version = 0

    /**
     * Sets up the cache according to the "cache_weather" preference, and loads the cached weather.
     */
    fun initialize() {
        initializeCache(WeatherCacheManager(context.cacheDir, prefs.getBoolean("cache_weather", true)))
    }

    /**
     * Uses [cacheManager] from now on, and loads the cached weather in the background. The cached
     * weather is discarded if newer weather was set while it was loading.
     */
    fun initializeCache(cacheManager: WeatherCacheManager) {
        synchronized(lock) {
            this.cacheManager = cacheManager
            val startVersion = version
            cacheLoad = cacheManager.load { loadedSpecs, companion ->
                onCacheLoaded(startVersion, loadedSpecs, companion)
            }
        }
    }

    fun setWeatherSpec(newSpecs: Collection<WeatherSpec>) {
        val specs = snapshot(newSpecs)
        synchronized(lock) {
            weatherSpecs = specs
            dashboardWeather = null
            version++
            _updates.value++
            cacheManager?.save(specs, null)
        }
    }

    /** Validate and replace the whole generic update atomically against the current cache. */
    @JvmOverloads
    fun setGenericWeatherSpecIfFresh(newSpecs: Collection<WeatherSpec>, nowSeconds: Long, companion: DashboardWeatherInput? = null): Boolean {
        val specs = snapshot(newSpecs)
        synchronized(lock) {
            if (specs.isEmpty() || specs.any { incoming ->
                    !WeatherPayloadValidation.fresh(incoming.timestamp.toLong(), nowSeconds) ||
                        weatherSpecs.any { old -> WeatherPayloadValidation.sameLocation(incoming.location, old.location) &&
                            !WeatherPayloadValidation.mayReplace(incoming.timestamp.toLong(), old.timestamp.toLong(), nowSeconds) }
                }) return false
            weatherSpecs = specs
            dashboardWeather = companion?.takeIf { it.observedAt == specs.first().timestamp.toLong() }
            version++
            _updates.value++
            cacheManager?.save(specs, dashboardWeather)
        }
        return true
    }

    @VisibleForTesting
    internal fun currentVersion(): Int = synchronized(lock) { version }

    /**
     * Applies weather loaded from the cache, unless [setWeatherSpec] was called since the load
     * started at [startVersion].
     */
    @VisibleForTesting
    internal fun onCacheLoaded(startVersion: Int, loadedSpecs: List<WeatherSpec>, companion: DashboardWeatherInput? = null) {
        synchronized(lock) {
            if (version != startVersion) {
                LOG.debug("Discarding {} cached weather specs, newer weather was set while loading", loadedSpecs.size)
                return
            }
            weatherSpecs = snapshot(loadedSpecs)
            dashboardWeather = companion?.takeIf { it.observedAt == loadedSpecs.firstOrNull()?.timestamp?.toLong() }
            _updates.value++
        }
    }

    fun getWeatherSpec(): WeatherSpec? = weatherSpecs.firstOrNull()

    fun getWeatherSpecs(): List<WeatherSpec> = weatherSpecs

    private fun snapshot(specs: Collection<WeatherSpec>): List<WeatherSpec> =
        Collections.unmodifiableList(ArrayList(specs))

    private companion object {
        private val LOG = LoggerFactory.getLogger(WeatherRepository::class.java)
    }
}
