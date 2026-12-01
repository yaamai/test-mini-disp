package com.example.smaclo.notification

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for FR-036 (package filter): pure capture decision over the
 * persisted blocklist and its temporary enable flag.
 */
class PackageFilterTest {
    @Test
    fun enabledFilterExcludesBlockedPackage() {
        val blocked = setOf("com.music.player")

        assertFalse(PackageFilter.shouldCapture("com.music.player", blocked, enabled = true))
    }

    @Test
    fun enabledFilterAllowsUnlistedPackage() {
        val blocked = setOf("com.music.player")

        assertTrue(PackageFilter.shouldCapture("com.messaging", blocked, enabled = true))
    }

    @Test
    fun disabledFilterAllowsBlockedPackage() {
        val blocked = setOf("com.music.player")

        assertTrue(PackageFilter.shouldCapture("com.music.player", blocked, enabled = false))
    }

    @Test
    fun emptyBlocklistAllowsEverything() {
        assertTrue(PackageFilter.shouldCapture("com.anything", emptySet(), enabled = true))
    }

    @Test
    fun matchIsExactNotSubstring() {
        val blocked = setOf("com.music")

        assertTrue(PackageFilter.shouldCapture("com.music.player", blocked, enabled = true))
    }
}
