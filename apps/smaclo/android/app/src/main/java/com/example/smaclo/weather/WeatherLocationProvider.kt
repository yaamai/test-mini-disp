package com.example.smaclo.weather

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import androidx.core.content.ContextCompat
import com.example.smaclo.log.AppLogger

/**
 * A device location fix (latitude/longitude) used for weather queries.
 */
data class LocationFix(
    val latitude: Double,
    val longitude: Double,
)

/**
 * Helpers for resolving the device location for weather queries (T052).
 */
object WeatherLocationProvider {
    private const val TAG = "WeatherLocationProvider"

    /**
     * Verify that a location permission (fine or coarse) is granted.
     *
     * @param context Android context
     * @return true when either permission is granted
     */
    fun hasLocationPermission(context: Context): Boolean {
        val fine =
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_FINE_LOCATION,
            ) == PackageManager.PERMISSION_GRANTED
        val coarse =
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_COARSE_LOCATION,
            ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    /**
     * Get the best last-known location fix.
     *
     * @param context Android context
     * @return The most recent location fix, or null when none is available
     */
    fun getCurrentLocation(context: Context): LocationFix? {
        return try {
            val locationManager =
                context.getSystemService(Context.LOCATION_SERVICE) as LocationManager

            val providers =
                listOf(
                    LocationManager.GPS_PROVIDER,
                    LocationManager.NETWORK_PROVIDER,
                    LocationManager.PASSIVE_PROVIDER,
                )

            var best: Location? = null
            for (provider in providers) {
                @Suppress("MissingPermission") // caller must verify permission first
                val location = locationManager.getLastKnownLocation(provider) ?: continue
                if (best == null || location.time > best.time) {
                    best = location
                }
            }

            best?.let { LocationFix(it.latitude, it.longitude) }
        } catch (e: Exception) {
            AppLogger.w(TAG, "Failed to get current location", e)
            null
        }
    }
}
