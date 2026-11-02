package com.example.smaclo.weather

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * RED tests for OpenWeatherMap coordinate obfuscation (003 FR-014).
 */
class LocationObfuscatorTest {
    @Test
    fun `rounds to two decimals half-up`() {
        assertEquals(35.68, LocationObfuscator.round2(35.681234), 0.0)
        assertEquals(139.77, LocationObfuscator.round2(139.767125), 0.0)
        assertEquals(12.35, LocationObfuscator.round2(12.346), 0.0)
    }

    @Test
    fun `rounds negative values`() {
        assertEquals(-35.68, LocationObfuscator.round2(-35.681234), 0.0)
        assertEquals(-0.01, LocationObfuscator.round2(-0.015), 0.0)
    }

    @Test
    fun `keeps already-rounded and integral values`() {
        assertEquals(35.68, LocationObfuscator.round2(35.68), 0.0)
        assertEquals(120.0, LocationObfuscator.round2(120.0), 0.0)
    }

    @Test
    fun `rounds a whole fix`() {
        val rounded = LocationObfuscator.round(LocationFix(35.681234, 139.767125))
        assertEquals(35.68, rounded.latitude, 0.0)
        assertEquals(139.77, rounded.longitude, 0.0)
    }
}
