package com.example.smaclo.ble

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for the display icon mapper (001 icon table + field feedback:
 * icon 1 "invalid" is rejected by the display, so it must never be produced).
 */
class NotificationIconMapperTest {
    @Test
    fun `unmapped package falls back to default icon 0`() {
        assertEquals(0, NotificationIconMapper.mapPackageToIcon("com.unknown.app"))
    }

    @Test
    fun `null package falls back to default icon 0`() {
        assertEquals(0, NotificationIconMapper.mapPackageToIcon(null))
    }

    @Test
    fun `known packages map to their table icons`() {
        assertEquals(8, NotificationIconMapper.mapPackageToIcon("jp.naver.line.android"))
        assertEquals(2, NotificationIconMapper.mapPackageToIcon("com.whatsapp"))
        assertEquals(0, NotificationIconMapper.mapPackageToIcon("com.instagram.android"))
    }

    @Test
    fun `icon 1 is not transmissible`() {
        assertFalse(NotificationIconMapper.isValidIcon(1))
    }

    @Test
    fun `all other table values are transmissible`() {
        for (icon in listOf(0, 2, 3, 4, 5, 6, 7, 8)) {
            assertTrue("Icon $icon must be transmissible", NotificationIconMapper.isValidIcon(icon))
        }
        assertFalse(NotificationIconMapper.isValidIcon(-1))
        assertFalse(NotificationIconMapper.isValidIcon(9))
    }

    @Test
    fun `sendable icons exclude invalid 1`() {
        assertEquals(listOf(0, 2, 3, 4, 5, 6, 7, 8), NotificationIconMapper.SENDABLE_ICONS)
    }

    @Test
    fun `position mapping round-trips for the editor spinner`() {
        assertEquals(0, NotificationIconMapper.positionForIcon(null))
        assertEquals(1, NotificationIconMapper.positionForIcon(0)) // Instagram
        assertEquals(2, NotificationIconMapper.positionForIcon(2)) // Whatsapp
        assertEquals(8, NotificationIconMapper.positionForIcon(8)) // LINE

        assertNull(NotificationIconMapper.iconAtPosition(0))
        assertEquals(0, NotificationIconMapper.iconAtPosition(1))
        assertEquals(8, NotificationIconMapper.iconAtPosition(8))
        assertNull(NotificationIconMapper.iconAtPosition(9)) // out of range -> auto
    }

    @Test
    fun `invalid icon maps to auto position`() {
        // icon 1 (or anything unknown) falls back to Auto instead of a dead value
        assertEquals(0, NotificationIconMapper.positionForIcon(1))
        assertEquals(0, NotificationIconMapper.positionForIcon(99))
    }
}
