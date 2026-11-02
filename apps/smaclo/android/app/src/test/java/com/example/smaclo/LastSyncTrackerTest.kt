package com.example.smaclo

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/**
 * LastSyncTracker contract (004 FR-025, amended 005 FR-029): time sync and
 * weather update keep separate slots, so one kind never overwrites the other.
 */
class LastSyncTrackerTest {
    @After
    fun tearDown() {
        LastSyncTracker.clear()
    }

    @Test
    fun `both slots are null before any record`() {
        assertNull(LastSyncTracker.time.value)
        assertNull(LastSyncTracker.weather.value)
    }

    @Test
    fun `recorded time sync is visible on the time slot only`() {
        val at = Instant.parse("2026-10-18T05:32:00Z")
        LastSyncTracker.record(
            LastSyncRecord(
                kind = LastSyncRecord.Kind.TIME,
                success = true,
                detail = at.toString(),
                at = at,
            ),
        )

        val record = LastSyncTracker.time.value
        assertEquals(LastSyncRecord.Kind.TIME, record?.kind)
        assertEquals(at, record?.at)
        assertTrue(record!!.success)
        assertNull(LastSyncTracker.weather.value)
    }

    @Test
    fun `time sync and weather coexist`() {
        val timeAt = Instant.parse("2026-10-18T05:32:00Z")
        val weatherAt = Instant.parse("2026-10-18T05:33:00Z")
        LastSyncTracker.record(
            LastSyncRecord(LastSyncRecord.Kind.TIME, true, timeAt.toString(), timeAt),
        )
        LastSyncTracker.record(
            LastSyncRecord(LastSyncRecord.Kind.WEATHER, true, "21°C Clear", weatherAt),
        )

        assertEquals(timeAt, LastSyncTracker.time.value?.at)
        assertEquals("21°C Clear", LastSyncTracker.weather.value?.detail)
        assertEquals(weatherAt, LastSyncTracker.weather.value?.at)
    }

    @Test
    fun `same kind replaces only its own slot`() {
        LastSyncTracker.record(
            LastSyncRecord(LastSyncRecord.Kind.TIME, true, "ok", Instant.now()),
        )
        val weatherAt = Instant.parse("2026-10-18T11:11:00Z")
        LastSyncTracker.record(
            LastSyncRecord(LastSyncRecord.Kind.WEATHER, true, "21°C Clear", weatherAt),
        )
        LastSyncTracker.record(
            LastSyncRecord(LastSyncRecord.Kind.WEATHER, true, "18°C Foggy", weatherAt),
        )

        assertEquals("18°C Foggy", LastSyncTracker.weather.value?.detail)
        assertEquals("ok", LastSyncTracker.time.value?.detail)
    }

    @Test
    fun `failure records keep success false`() {
        LastSyncTracker.record(
            LastSyncRecord(LastSyncRecord.Kind.TIME, false, "timeout", Instant.now()),
        )

        assertFalse(LastSyncTracker.time.value!!.success)
        assertEquals("timeout", LastSyncTracker.time.value!!.detail)
        assertNull(LastSyncTracker.weather.value)
    }

    @Test
    fun `clear resets both slots`() {
        LastSyncTracker.record(
            LastSyncRecord(LastSyncRecord.Kind.TIME, true, "ok", Instant.now()),
        )
        LastSyncTracker.record(
            LastSyncRecord(LastSyncRecord.Kind.WEATHER, true, "21°C Clear", Instant.now()),
        )

        LastSyncTracker.clear()

        assertNull(LastSyncTracker.time.value)
        assertNull(LastSyncTracker.weather.value)
    }
}
