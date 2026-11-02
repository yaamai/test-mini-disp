package com.example.smaclo.weather

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for the OpenWeatherMap API key helper (FR-009, T068).
 *
 * Covers normalization of raw user input, placeholder/blank rejection, and
 * the runtime-stored → build-time-default resolution order shared by the
 * foreground weather job (MainActivity) and the background alarm job
 * (SyncAlarmReceiver).
 */
class WeatherApiKeyTest {
    // ==================== normalize ====================

    @Test
    fun `normalize trims surrounding whitespace`() {
        assertEquals("abc123def456abc123def456abc123de", WeatherApiKey.normalize("  abc123def456abc123def456abc123de  "))
    }

    @Test
    fun `normalize rejects blank input`() {
        assertNull(WeatherApiKey.normalize(null))
        assertNull(WeatherApiKey.normalize(""))
        assertNull(WeatherApiKey.normalize("   "))
        assertNull(WeatherApiKey.normalize("\t\n"))
    }

    @Test
    fun `normalize rejects build-time placeholder`() {
        assertNull(WeatherApiKey.normalize("YOUR_API_KEY_HERE"))
        assertNull(WeatherApiKey.normalize("  YOUR_API_KEY_HERE  "))
    }

    @Test
    fun `normalize accepts a plain key`() {
        val key = "a1b2c3d4e5f6a7b8c9d0e1f2a3b4c5d6"
        assertEquals(key, WeatherApiKey.normalize(key))
    }

    // ==================== resolve ====================

    @Test
    fun `resolve prefers stored key over build-time default`() {
        val stored = "stored_key_0123456789012345678901"
        val builtIn = "builtin_key_0123456789012345678901"
        assertEquals(stored, WeatherApiKey.resolve(stored, builtIn))
    }

    @Test
    fun `resolve trims the stored key`() {
        val stored = "  stored_key_0123456789012345678901  "
        assertEquals(
            "stored_key_0123456789012345678901",
            WeatherApiKey.resolve(stored, "builtin_key_0123456789012345678901"),
        )
    }

    @Test
    fun `resolve falls back to build-time default when stored is blank or placeholder`() {
        val builtIn = "builtin_key_0123456789012345678901"
        assertEquals(builtIn, WeatherApiKey.resolve(null, builtIn))
        assertEquals(builtIn, WeatherApiKey.resolve("", builtIn))
        assertEquals(builtIn, WeatherApiKey.resolve("   ", builtIn))
        assertEquals(builtIn, WeatherApiKey.resolve("YOUR_API_KEY_HERE", builtIn))
    }

    @Test
    fun `resolve returns null when both are unusable`() {
        assertNull(WeatherApiKey.resolve(null, null))
        assertNull(WeatherApiKey.resolve(null, ""))
        assertNull(WeatherApiKey.resolve(null, "YOUR_API_KEY_HERE"))
        assertNull(WeatherApiKey.resolve("YOUR_API_KEY_HERE", "YOUR_API_KEY_HERE"))
        assertNull(WeatherApiKey.resolve("  ", null))
    }

    @Test
    fun `isConfigured reflects resolve result`() {
        assertTrue(
            WeatherApiKey.isConfigured(
                stored = "stored_key_0123456789012345678901",
                builtIn = null,
            ),
        )
        assertFalse(WeatherApiKey.isConfigured(stored = null, builtIn = null))
        assertFalse(WeatherApiKey.isConfigured(stored = null, builtIn = "YOUR_API_KEY_HERE"))
    }
}
