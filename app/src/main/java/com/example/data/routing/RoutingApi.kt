package com.example.data.routing

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

@JsonClass(generateAdapter = true)
data class NominatimPlaceDto(
    @Json(name = "display_name") val displayName: String,
    @Json(name = "name") val name: String? = null,
    @Json(name = "type") val type: String? = null,
    @Json(name = "lat") val lat: String,
    @Json(name = "lon") val lon: String
)

interface NominatimApi {
    @GET("search")
    suspend fun searchPlaces(
        @Query("q") query: String,
        @Query("format") format: String = "jsonv2",
        @Query("limit") limit: Int = 8,
        @Query("addressdetails") addressDetails: Int = 1
    ): List<NominatimPlaceDto>
}

@JsonClass(generateAdapter = true)
data class OsrmRouteResponseDto(
    @Json(name = "code") val code: String,
    @Json(name = "routes") val routes: List<OsrmRouteDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class OsrmRouteDto(
    @Json(name = "distance") val distance: Double,
    @Json(name = "duration") val duration: Double,
    @Json(name = "geometry") val geometry: OsrmGeometryDto? = null,
    @Json(name = "legs") val legs: List<OsrmLegDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class OsrmGeometryDto(
    @Json(name = "coordinates") val coordinates: List<List<Double>> = emptyList()
)

@JsonClass(generateAdapter = true)
data class OsrmLegDto(
    @Json(name = "distance") val distance: Double,
    @Json(name = "duration") val duration: Double,
    @Json(name = "steps") val steps: List<OsrmStepDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class OsrmStepDto(
    @Json(name = "distance") val distance: Double,
    @Json(name = "duration") val duration: Double,
    @Json(name = "name") val name: String? = null,
    @Json(name = "ref") val ref: String? = null,
    @Json(name = "maneuver") val maneuver: OsrmManeuverDto
)

@JsonClass(generateAdapter = true)
data class OsrmManeuverDto(
    @Json(name = "type") val type: String,
    @Json(name = "modifier") val modifier: String? = null,
    @Json(name = "exit") val exit: Int? = null,
    @Json(name = "location") val location: List<Double> = emptyList()
)

interface OsrmRoutingApi {
    @GET("route/v1/driving/{coordinates}")
    suspend fun fetchRoute(
        @Path("coordinates", encoded = true) coordinates: String,
        @Query("steps") steps: Boolean = true,
        @Query("overview") overview: String = "full",
        @Query("geometries") geometries: String = "geojson"
    ): OsrmRouteResponseDto
}
