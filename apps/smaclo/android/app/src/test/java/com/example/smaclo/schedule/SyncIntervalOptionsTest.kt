package com.example.smaclo.schedule

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SyncIntervalOptions contract (005 FR-030, amended 006 FR-032): expanded
 * preset lists, custom-range bounds, custom index −1 and clamping.
 */
class SyncIntervalOptionsTest {
    @Test
    fun `time presets cover short and long intervals`() {
        assertEquals(
            listOf(1, 2, 5, 10, 15, 30, 60, 120, 240, 480, 1440),
            SyncIntervalOptions.TIME_SYNC_PRESETS,
        )
    }

    @Test
    fun `weather presets cover short and long intervals`() {
        assertEquals(
            listOf(1, 2, 3, 4, 6, 8, 12, 24, 48, 72, 168),
            SyncIntervalOptions.WEATHER_UPDATE_PRESETS,
        )
    }

    @Test
    fun `bounds are one minute one hour and one week`() {
        assertEquals(1, SyncIntervalOptions.TIME_SYNC_MIN_MINUTES)
        assertEquals(1440, SyncIntervalOptions.TIME_SYNC_MAX_MINUTES)
        assertEquals(1, SyncIntervalOptions.WEATHER_UPDATE_MIN_HOURS)
        assertEquals(168, SyncIntervalOptions.WEATHER_UPDATE_MAX_HOURS)
    }

    @Test
    fun `known preset values resolve to their index`() {
        assertEquals(0, SyncIntervalOptions.timeSyncIndex(1))
        assertEquals(3, SyncIntervalOptions.timeSyncIndex(10))
        assertEquals(10, SyncIntervalOptions.timeSyncIndex(1440))
        assertEquals(0, SyncIntervalOptions.weatherUpdateIndex(1))
        assertEquals(4, SyncIntervalOptions.weatherUpdateIndex(6))
        assertEquals(10, SyncIntervalOptions.weatherUpdateIndex(168))
    }

    @Test
    fun `non-preset values are marked custom`() {
        assertEquals(-1, SyncIntervalOptions.timeSyncIndex(7))
        assertEquals(-1, SyncIntervalOptions.timeSyncIndex(999))
        assertEquals(-1, SyncIntervalOptions.weatherUpdateIndex(5))
        assertEquals(-1, SyncIntervalOptions.weatherUpdateIndex(40))
    }

    @Test
    fun `clamp keeps values inside the allowed range`() {
        assertEquals(1, SyncIntervalOptions.clampTimeSyncMinutes(0))
        assertEquals(1440, SyncIntervalOptions.clampTimeSyncMinutes(99999))
        assertEquals(37, SyncIntervalOptions.clampTimeSyncMinutes(37))
        assertEquals(1, SyncIntervalOptions.clampWeatherUpdateHours(-3))
        assertEquals(168, SyncIntervalOptions.clampWeatherUpdateHours(500))
        assertEquals(36, SyncIntervalOptions.clampWeatherUpdateHours(36))
    }

    @Test
    fun `app defaults remain presets`() {
        assertTrue(SyncIntervalOptions.TIME_SYNC_PRESETS.contains(10))
        assertTrue(SyncIntervalOptions.WEATHER_UPDATE_PRESETS.contains(6))
    }
}
