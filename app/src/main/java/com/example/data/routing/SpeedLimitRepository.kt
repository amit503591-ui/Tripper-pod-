package com.example.data.routing

import com.example.domain.model.GeoPoint
import com.example.domain.model.SpeedLimitInfo
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.GET
import retrofit2.http.Query
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

@JsonClass(generateAdapter = true)
data class OverpassResponseDto(
    @Json(name = "elements") val elements: List<OverpassElementDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class OverpassElementDto(
    @Json(name = "tags") val tags: Map<String, String>? = null
)

interface OverpassSpeedApi {
    @GET("interpreter")
    suspend fun querySpeedLimit(@Query("data") query: String): OverpassResponseDto
}

/**
 * Fetches real posted road speed limits (OpenStreetMap `maxspeed` tags) around the rider's
 * live GPS position via the public Overpass API, with smart spatial caching & rate-limiting.
 */
class SpeedLimitRepository {

    private val moshi: Moshi = Moshi.Builder().build()

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            val req = chain.request().newBuilder()
                .header("User-Agent", "TripperSyncAndroid/1.0 (Royal Enfield BLE Companion)")
                .build()
            chain.proceed(req)
        }
        .build()

    private val overpassApi: OverpassSpeedApi = Retrofit.Builder()
        .baseUrl("https://overpass-api.de/api/")
        .client(client)
        .addConverterFactory(MoshiConverterFactory.create(moshi))
        .build()
        .create(OverpassSpeedApi::class.java)

    private var lastQueriedPoint: GeoPoint? = null
    private var lastQueryMs: Long = 0L
    private var cachedInfo: SpeedLimitInfo = SpeedLimitInfo()

    companion object {
        private const val MIN_QUERY_INTERVAL_MS = 14_000L
        private const val MIN_MOVED_METERS = 180.0
    }

    suspend fun fetchSpeedLimitIfNeeded(point: GeoPoint): SpeedLimitInfo {
        val now = System.currentTimeMillis()
        val prev = lastQueriedPoint
        if (prev != null &&
            (now - lastQueryMs) < MIN_QUERY_INTERVAL_MS &&
            NavigationRepository.haversineMeters(prev, point) < MIN_MOVED_METERS
        ) {
            return cachedInfo
        }

        lastQueriedPoint = point
        lastQueryMs = now

        return withContext(Dispatchers.IO) {
            runCatching {
                val query = String.format(
                    Locale.US,
                    "[out:json][timeout:6];way(around:35,%.6f,%.6f)[\"highway\"][\"maxspeed\"];out tags 3;",
                    point.latitude,
                    point.longitude
                )
                val resp = overpassApi.querySpeedLimit(query)
                val bestTags = resp.elements.firstOrNull { !it.tags?.get("maxspeed").isNullOrBlank() }?.tags
                val rawSpeed = bestTags?.get("maxspeed")
                val parsedKph = parseMaxSpeedToKph(rawSpeed)
                val roadName = bestTags?.get("name") ?: bestTags?.get("ref").orEmpty()
                if (parsedKph != null) {
                    cachedInfo = SpeedLimitInfo(
                        limitKph = parsedKph,
                        roadName = roadName,
                        sourceLabel = "OSM",
                        lastUpdatedMs = now
                    )
                }
                cachedInfo
            }.getOrDefault(cachedInfo)
        }
    }

    private fun parseMaxSpeedToKph(raw: String?): Int? {
        if (raw.isNullOrBlank()) return null
        val lower = raw.trim().lowercase(Locale.US)
        val digits = Regex("""(\d+)""").find(lower)?.groupValues?.get(1)?.toIntOrNull() ?: return null
        return if (lower.contains("mph")) {
            (digits * 1.60934).roundToInt()
        } else {
            digits.coerceIn(10, 200)
        }
    }
}
