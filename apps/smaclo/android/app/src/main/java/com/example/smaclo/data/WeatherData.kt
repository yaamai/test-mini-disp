package com.example.smaclo.data

import java.time.Instant
import java.util.Locale

/**
 * Represents current weather information transmitted to the display.
 *
 * @property temperature Current temperature in Celsius (-50 to +60)
 * @property conditions Weather condition
 * @property timestamp When weather data was fetched
 * @property location City/location name
 * @property weatherCode Protocol weather code (2-byte BE hex value string, 004 FR-021)
 */
data class WeatherData(
    val temperature: Int,
    val conditions: WeatherCondition,
    val timestamp: Instant,
    val location: String,
    val weatherCode: String,
) {
    init {
        require(temperature in MIN_TEMPERATURE..MAX_TEMPERATURE) {
            "Temperature must be between $MIN_TEMPERATURE and $MAX_TEMPERATURE, got $temperature"
        }
        require(location.length <= MAX_LOCATION_LENGTH) {
            "Location must be at most $MAX_LOCATION_LENGTH characters, got ${location.length}"
        }
    }

    companion object {
        const val MIN_TEMPERATURE = -50
        const val MAX_TEMPERATURE = 60
        const val MAX_LOCATION_LENGTH = 100
    }
}

/**
 * Weather conditions matching the Chinese weather code system.
 *
 * Each condition maps to a 2-byte big-endian protocol weather code
 * (004 FR-021). See contracts/ble-contracts.md Weather Code Mapping Table.
 */
enum class WeatherCondition(
    /** The single-byte Chinese weather code (placed in low byte of 2-byte BE). */
    val code: Int,
) {
    /** 晴 - Sunny / Clear */
    CLEAR(0x00),

    /** 多云 - Cloudy */
    CLOUDY(0x01),

    /** 阴 - Overcast */
    OVERCAST(0x02),

    /** 阵雨 - Shower */
    SHOWER(0x03),

    /** 雷阵雨 - Thundershower */
    THUNDERSHOWER(0x04),

    /** 雷阵雨伴有冰雹 - Thundershower with Hail */
    THUNDERSHOWER_WITH_HAIL(0x05),

    /** 雨夹雪 - Sleet */
    SLEET(0x06),

    /** 小雨 - Light Rain */
    LIGHT_RAIN(0x07),

    /** 中雨 - Moderate Rain */
    MODERATE_RAIN(0x08),

    /** 大雨 - Heavy Rain */
    HEAVY_RAIN(0x09),

    /** 暴雨 - Storm */
    STORM(0x0A),

    /** 大暴雨 - Heavy Storm */
    HEAVY_STORM(0x0B),

    /** 特大暴雨 - Severe Storm */
    SEVERE_STORM(0x0C),

    /** 阵雪 - Snow Flurry */
    SNOW_FLURRY(0x0D),

    /** 小雪 - Light Snow */
    LIGHT_SNOW(0x0E),

    /** 中雪 - Moderate Snow */
    MODERATE_SNOW(0x0F),

    /** 大雪 - Heavy Snow */
    HEAVY_SNOW(0x10),

    /** 暴雪 - Snowstorm */
    SNOWSTORM(0x11),

    /** 雾 - Foggy */
    FOGGY(0x12),

    /** 冻雨 - Ice Rain / Freezing Rain */
    ICE_RAIN(0x13),

    /** 沙尘暴 - Duststorm */
    DUSTSTORM(0x14),

    /** 小到中雨 - Light to Moderate Rain */
    LIGHT_TO_MODERATE_RAIN(0x15),

    /** 中到大雨 - Moderate to Heavy Rain */
    MODERATE_TO_HEAVY_RAIN(0x16),

    /** 大到暴雨 - Heavy Rain to Storm */
    HEAVY_RAIN_TO_STORM(0x17),

    /** 暴雨到大暴雨 - Storm to Heavy Storm */
    STORM_TO_HEAVY_STORM(0x18),

    /** 大暴雨到特大暴雨 - Heavy to Severe Storm */
    HEAVY_TO_SEVERE_STORM(0x19),

    /** 小到中雪 - Light to Moderate Snow */
    LIGHT_TO_MODERATE_SNOW(0x1A),

    /** 中到大雪 - Moderate to Heavy Snow */
    MODERATE_TO_HEAVY_SNOW(0x1B),

    /** 大到暴雪 - Heavy Snow to Snowstorm */
    HEAVY_SNOW_TO_SNOWSTORM(0x1C),

    /** 浮尘 - Dust */
    DUST(0x1D),

    /** 扬沙 - Sand */
    SAND(0x1E),

    /** 强沙尘暴 - Strong Duststorm */
    STRONG_DUSTSTORM(0x1F),

    /** 霾 - Haze */
    HAZE(0x35),

    /** 未知 - Unknown */
    UNKNOWN(0x63),
    ;

    /**
     * Get the 2-byte weather code as a hex string (code value; equals the
     * big-endian wire bytes, 004 FR-021).
     *
     * @return 4-character hex string (e.g., "0000" for CLEAR, "0035" for HAZE)
     */
    fun toHexCode(): String {
        val highByte = (code shr 8) and 0xFF
        val lowByte = code and 0xFF
        return String.format(Locale.ROOT, "%02X%02X", highByte, lowByte)
    }

    companion object {
        /**
         * Find a WeatherCondition from its integer code.
         *
         * @param code The Chinese weather code (0-255)
         * @return The matching WeatherCondition, or UNKNOWN if not found
         */
        fun fromCode(code: Int): WeatherCondition {
            return entries.find { it.code == code } ?: UNKNOWN
        }

        /**
         * Find a WeatherCondition from its hex code string.
         *
         * @param hexCode The 4-character hex string (e.g., "0000")
         * @return The matching WeatherCondition, or UNKNOWN if not found
         */
        fun fromHexCode(hexCode: String): WeatherCondition {
            return try {
                val code = hexCode.toInt(16)
                fromCode(code)
            } catch (e: NumberFormatException) {
                UNKNOWN
            }
        }
    }
}
