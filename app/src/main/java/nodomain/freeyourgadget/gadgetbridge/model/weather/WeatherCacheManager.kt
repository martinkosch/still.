package nodomain.freeyourgadget.gadgetbridge.model.weather

import android.util.AtomicFile
import com.google.gson.GsonBuilder
import com.google.gson.JsonDeserializer
import com.google.gson.JsonPrimitive
import com.google.gson.JsonSerializer
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import nodomain.freeyourgadget.gadgetbridge.model.WeatherSpec
import nodomain.freeyourgadget.gadgetbridge.util.gson.GsonSerialized
import org.slf4j.LoggerFactory
import org.still.companion.DashboardWeatherInput
import java.io.File
import java.io.FileNotFoundException
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicLong

class WeatherCacheManager(cacheDir: File, private val useCache: Boolean) {
    private val log = LoggerFactory.getLogger(WeatherCacheManager::class.java)
    private val cacheFile = AtomicFile(File(cacheDir, "weatherCache.bin"))
    private val listType = object : TypeToken<List<WeatherSpec>>() {}.type
    private val gson = GsonBuilder()
        .registerTypeAdapter(LocalDate::class.java, JsonSerializer<LocalDate> { date, _, _ -> JsonPrimitive(date.toString()) })
        .registerTypeAdapter(LocalDate::class.java, JsonDeserializer<LocalDate> { json, _, _ -> LocalDate.parse(json.asString) })
        .create()
    private val io = CoroutineScope(Dispatchers.IO)
    private val fileLock = Any()
    private val requestedWrite = AtomicLong()

    @GsonSerialized
    private data class Snapshot(val specs: List<WeatherSpec>?, val dashboard: DashboardWeatherInput?)

    fun load(onLoaded: (List<WeatherSpec>, DashboardWeatherInput?) -> Unit): Job? {
        if (!useCache) return null
        return io.launch {
            val cached = try {
                val json = synchronized(fileLock) { cacheFile.openRead().bufferedReader().use { it.readText() } }
                if (json.trimStart().startsWith("[")) Snapshot(gson.fromJson(json, listType), null)
                else gson.fromJson(json, Snapshot::class.java)
            } catch (_: FileNotFoundException) {
                return@launch
            } catch (e: Exception) {
                log.warn("Failed to read weather cache", e)
                return@launch
            }
            cached?.specs?.let { onLoaded(it, cached.dashboard) }
        }
    }

    internal fun save(specs: List<WeatherSpec>, dashboard: DashboardWeatherInput?): Job? {
        if (!useCache) return null
        val request = requestedWrite.incrementAndGet()
        return io.launch {
            synchronized(fileLock) {
                if (request != requestedWrite.get()) return@synchronized
                try {
                    val bytes = gson.toJson(Snapshot(specs, dashboard)).toByteArray(Charsets.UTF_8)
                    val output = cacheFile.startWrite()
                    try {
                        output.write(bytes)
                        cacheFile.finishWrite(output)
                    } catch (e: Exception) {
                        cacheFile.failWrite(output)
                        throw e
                    }
                } catch (e: Exception) {
                    log.warn("Failed to write weather cache", e)
                }
            }
        }
    }
}
