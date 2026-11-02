package com.example.smaclo.weather

import com.example.smaclo.data.WeatherData
import com.example.smaclo.log.AppLogger
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.time.Instant
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/**
 * Data source abstraction for fetching current weather.
 *
 * Implemented by [WeatherRepository]; faked in unit tests.
 */
interface WeatherDataSource {
    /**
     * Fetch current weather conditions.
     *
     * @param latitude Device latitude, or null to use [city]
     * @param longitude Device longitude, or null to use [city]
     * @param city Optional city-name fallback query
     * @return [Result.success] with validated [WeatherData], or [Result.failure] on any error
     */
    suspend fun fetchWeather(
        latitude: Double? = null,
        longitude: Double? = null,
        city: String? = null,
    ): Result<WeatherData>

    /**
     * Last successfully fetched weather (null before the first success).
     */
    fun lastSuccessfulWeather(): WeatherData?
}

/**
 * OpenWeatherMap-backed repository.
 *
 * Maps the API response into a validated [WeatherData] instance
 * (T049) and caches the last successful result for stale fallback.
 */
class WeatherRepository(
    private val api: WeatherApi,
    private val apiKeyProvider: () -> String?,
) : WeatherDataSource {
    private var lastSuccessful: WeatherData? = null

    override suspend fun fetchWeather(
        latitude: Double?,
        longitude: Double?,
        city: String?,
    ): Result<WeatherData> {
        return try {
            val apiKey = apiKeyProvider()
            if (apiKey.isNullOrBlank()) {
                AppLogger.e(TAG, "Weather fetch skipped: OpenWeatherMap API key not configured")
                return Result.failure(WeatherApiException("OpenWeatherMap API key not configured"))
            }

            val response =
                api.getCurrentWeather(
                    latitude = latitude,
                    longitude = longitude,
                    city = city,
                    apiKey = apiKey,
                )

            if (!response.isSuccessful) {
                AppLogger.e(TAG, "Weather API error: HTTP ${response.code()}")
                return Result.failure(WeatherApiException("Weather API returned HTTP ${response.code()}"))
            }

            val body = response.body()
            if (body == null) {
                AppLogger.e(TAG, "Weather API error: empty response body")
                return Result.failure(WeatherApiException("Weather API returned an empty body"))
            }

            val weatherData = mapToWeatherData(body)
            lastSuccessful = weatherData
            AppLogger.d(TAG, "Weather fetched: ${weatherData.temperature}°C ${weatherData.conditions}")

            Result.success(weatherData)
        } catch (e: Exception) {
            AppLogger.e(TAG, "Weather fetch failed", e)
            Result.failure(e)
        }
    }

    override fun lastSuccessfulWeather(): WeatherData? = lastSuccessful

    /**
     * Map an OpenWeatherMap response to a validated [WeatherData].
     *
     * @throws WeatherApiException when required fields are missing or invalid
     */
    private fun mapToWeatherData(body: OpenWeatherResponse): WeatherData {
        val main = body.main ?: throw WeatherApiException("Weather response missing 'main' section")
        val rawTemp = main.temp ?: throw WeatherApiException("Weather response missing 'temp'")
        val temperature = rawTemp.roundToInt()

        if (temperature !in WeatherData.MIN_TEMPERATURE..WeatherData.MAX_TEMPERATURE) {
            throw WeatherApiException(
                "Temperature $temperature°C outside valid range " +
                    "${WeatherData.MIN_TEMPERATURE}..${WeatherData.MAX_TEMPERATURE}",
            )
        }

        val owmId =
            body.weather?.firstOrNull()?.id
                ?: throw WeatherApiException("Weather response missing condition 'id'")
        val condition = OwmWeatherCodeMapper.toCondition(owmId)

        return WeatherData(
            temperature = temperature,
            conditions = condition,
            timestamp = Instant.ofEpochSecond(body.dt ?: 0L),
            location = (body.name ?: "").take(WeatherData.MAX_LOCATION_LENGTH),
            weatherCode = condition.toHexCode(),
        )
    }

    companion object {
        private const val TAG = "WeatherRepository"
    }
}

/** Error raised when the weather API returns an error or invalid data. */
class WeatherApiException(message: String) : Exception(message)

/** Default Retrofit base URL for OpenWeatherMap. */
private const val OPENWEATHERMAP_BASE_URL = "https://api.openweathermap.org/"

/**
 * Create a [WeatherApi] client with sensible timeouts.
 *
 * The API key is passed per-request (from AppSettings), not baked into the client.
 */
fun createWeatherApi(okHttpClient: OkHttpClient? = null): WeatherApi {
    val client =
        okHttpClient ?: OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build()

    return Retrofit.Builder()
        .baseUrl(OPENWEATHERMAP_BASE_URL)
        .addConverterFactory(GsonConverterFactory.create())
        .client(client)
        .build()
        .create(WeatherApi::class.java)
}
