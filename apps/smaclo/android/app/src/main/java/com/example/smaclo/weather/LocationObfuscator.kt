package com.example.smaclo.weather

/**
 * Coordinate obfuscation before querying OpenWeatherMap (003 FR-014).
 *
 * The current-weather API only needs street-level precision, so fixes are
 * rounded half-up to two decimal places (~0.5-1.1 km) before the request.
 * The rounded values are also what the weather card displays as the sent
 * coordinates, so what is shown is exactly what was transmitted.
 */
object LocationObfuscator {
    /** Round a coordinate to two decimal places (half-up). */
    fun round2(value: Double): Double = Math.round(value * 100.0) / 100.0

    /** Round both components of a fix. */
    fun round(fix: LocationFix): LocationFix =
        LocationFix(
            latitude = round2(fix.latitude),
            longitude = round2(fix.longitude),
        )
}
