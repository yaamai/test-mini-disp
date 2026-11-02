package com.example.smaclo.weather

import com.google.gson.annotations.SerializedName
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Query

/**
 * Retrofit interface for the OpenWeatherMap current-conditions endpoint
 * (research.md decision 1).
 *
 * The API key is supplied per-request from AppSettings (T048).
 * Location is resolved from the device (lat/lon) when permission is granted,
 * otherwise the optional city query is used.
 */
interface WeatherApi {
    /**
     * Fetch current weather conditions.
     *
     * @param latitude Device latitude (preferred), or null to use [city]
     * @param longitude Device longitude (preferred), or null to use [city]
     * @param city City name query (fallback when no coordinates available)
     * @param units Temperature units ("metric" for Celsius)
     * @param apiKey OpenWeatherMap API key from AppSettings
     */
    @GET("data/2.5/weather")
    suspend fun getCurrentWeather(
        @Query("lat") latitude: Double? = null,
        @Query("lon") longitude: Double? = null,
        @Query("q") city: String? = null,
        @Query("units") units: String = "metric",
        @Query("appid") apiKey: String,
    ): Response<OpenWeatherResponse>
}

/**
 * OpenWeatherMap current-conditions response body.
 */
data class OpenWeatherResponse(
    @SerializedName("coord") val coord: CoordDto? = null,
    @SerializedName("weather") val weather: List<WeatherDto>? = null,
    @SerializedName("main") val main: MainDto? = null,
    @SerializedName("name") val name: String? = null,
    @SerializedName("dt") val dt: Long? = null,
    @SerializedName("cod") val cod: Any? = null,
)

/** Geographic coordinates. */
data class CoordDto(
    @SerializedName("lon") val lon: Double? = null,
    @SerializedName("lat") val lat: Double? = null,
)

/** Weather condition group (id is the OWM condition code). */
data class WeatherDto(
    @SerializedName("id") val id: Int? = null,
    @SerializedName("main") val main: String? = null,
    @SerializedName("description") val description: String? = null,
    @SerializedName("icon") val icon: String? = null,
)

/** Main weather measurements. */
data class MainDto(
    @SerializedName("temp") val temp: Double? = null,
    @SerializedName("feels_like") val feelsLike: Double? = null,
    @SerializedName("humidity") val humidity: Int? = null,
)
