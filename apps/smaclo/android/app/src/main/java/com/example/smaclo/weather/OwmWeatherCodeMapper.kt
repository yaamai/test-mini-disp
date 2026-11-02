package com.example.smaclo.weather

import com.example.smaclo.data.WeatherCondition

/**
 * Maps OpenWeatherMap condition IDs to the display's Chinese weather codes
 * (WeatherCondition enum, see contracts/ble-contracts.md Weather Code Mapping Table).
 *
 * The API uses OWM codes; the display protocol uses the Chinese code system.
 * This mapper converts between the two (research.md decision 1 note).
 */
object OwmWeatherCodeMapper {
    /**
     * Map an OpenWeatherMap condition ID to a WeatherCondition.
     *
     * @param owmId OpenWeatherMap condition code (e.g. 800 = clear sky)
     * @return Matching WeatherCondition, or UNKNOWN when unmapped
     */
    fun toCondition(owmId: Int): WeatherCondition =
        when (owmId) {
            // 2xx: thunderstorm
            200, 201, 202, 210, 211, 212, 221, 230, 231, 232 -> WeatherCondition.THUNDERSHOWER

            // 3xx: drizzle
            300, 301, 302, 310, 313 -> WeatherCondition.LIGHT_RAIN
            303, 311, 312, 314, 321 -> WeatherCondition.MODERATE_RAIN

            // 5xx: rain
            500, 501 -> WeatherCondition.LIGHT_RAIN
            502, 503, 504 -> WeatherCondition.HEAVY_RAIN
            511 -> WeatherCondition.ICE_RAIN
            520, 521, 522, 531 -> WeatherCondition.SHOWER

            // 6xx: snow
            600, 620 -> WeatherCondition.LIGHT_SNOW
            601, 615, 621 -> WeatherCondition.MODERATE_SNOW
            602, 622 -> WeatherCondition.HEAVY_SNOW
            611, 612, 613, 616 -> WeatherCondition.SLEET

            // 7xx: atmosphere
            701, 741 -> WeatherCondition.FOGGY
            711, 721 -> WeatherCondition.HAZE
            731, 761 -> WeatherCondition.DUST
            751 -> WeatherCondition.SAND
            762 -> WeatherCondition.DUSTSTORM
            771 -> WeatherCondition.STORM

            // 8xx: clouds
            800 -> WeatherCondition.CLEAR
            801, 802, 803 -> WeatherCondition.CLOUDY
            804 -> WeatherCondition.OVERCAST

            else -> WeatherCondition.UNKNOWN
        }
}
