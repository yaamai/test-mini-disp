package com.example.smaclo.notification

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.time.Instant
import java.util.UUID

/**
 * Unit tests for the session notification history store (T005, contracts C2).
 *
 * Asserts: append surfaces a new StateFlow list, capacity exactly 100 dropping the
 * oldest, newest-first order, and copy-on-write (previously emitted lists are never
 * mutated).
 */
class NotificationHistoryStoreTest {
    @Before
    fun setUp() {
        NotificationHistoryStore.clear()
    }

    private fun entry(
        title: String = "Title",
        body: String = "Body",
        sourcePackage: String = "com.example.app",
    ): NotificationHistoryEntry =
        NotificationHistoryEntry.create(
            title = title,
            body = body,
            sourcePackage = sourcePackage,
            capturedAt = Instant.now(),
        )

    @Test
    fun appendSurfacesNewStateFlowList() {
        NotificationHistoryStore.capture(entry(title = "First"))

        val snapshot = NotificationHistoryStore.entries.value
        assertEquals("One entry must be exposed", 1, snapshot.size)
        assertEquals("First", snapshot[0].title)
    }

    @Test
    fun captureEmitsAFreshListInstance() {
        NotificationHistoryStore.capture(entry(title = "First"))
        val before = NotificationHistoryStore.entries.value

        NotificationHistoryStore.capture(entry(title = "Second"))
        val after = NotificationHistoryStore.entries.value

        assertNotSame("Capture must copy, not mutate, the emitted list", before, after)
        assertEquals("Previous list must keep its size", 1, before.size)
    }

    @Test
    fun entriesAreExposedNewestFirst() {
        NotificationHistoryStore.capture(entry(title = "Oldest"))
        NotificationHistoryStore.capture(entry(title = "Middle"))
        NotificationHistoryStore.capture(entry(title = "Newest"))

        val snapshot = NotificationHistoryStore.entries.value
        assertEquals(3, snapshot.size)
        assertEquals("Newest", snapshot[0].title)
        assertEquals("Middle", snapshot[1].title)
        assertEquals("Oldest", snapshot[2].title)
    }

    @Test
    fun capacityIsExactly100AndDropsOldest() {
        repeat(101) { index ->
            NotificationHistoryStore.capture(entry(title = "Entry $index"))
        }

        val snapshot = NotificationHistoryStore.entries.value
        assertEquals("Capacity must be exactly 100", 100, snapshot.size)
        assertEquals("Newest entry stays", "Entry 100", snapshot[0].title)
        assertTrue(
            "The oldest entry (101 captures ago) must be dropped",
            snapshot.none { it.title == "Entry 0" },
        )
        assertEquals("Entry 1 must survive", "Entry 1", snapshot[99].title)
    }

    @Test
    fun previouslyEmittedListsAreNeverMutated() {
        NotificationHistoryStore.capture(entry(title = "Survivor"))
        val oldList = NotificationHistoryStore.entries.value

        repeat(150) { NotificationHistoryStore.capture(entry(title = "Burst $it")) }

        assertEquals("Old list must be untouched by later captures", 1, oldList.size)
        assertEquals("Survivor", oldList[0].title)
        assertEquals(
            "Store list stays capped",
            NotificationHistoryStore.CAPACITY,
            NotificationHistoryStore.entries.value.size,
        )
    }

    @Test
    fun entryInitRejectsOverlongTitle() {
        try {
            NotificationHistoryEntry(
                id = UUID.randomUUID(),
                title = "T".repeat(51),
                body = "Body",
                sourcePackage = "com.example.app",
                capturedAt = Instant.now(),
            )
            fail("Title longer than 50 chars must be rejected by init validation")
        } catch (expected: IllegalArgumentException) {
            // expected: validation via NotificationHistoryEntry init rules
        }
    }

    @Test
    fun entryInitRejectsOverlongBody() {
        try {
            NotificationHistoryEntry(
                id = UUID.randomUUID(),
                title = "Title",
                body = "B".repeat(201),
                sourcePackage = "com.example.app",
                capturedAt = Instant.now(),
            )
            fail("Body longer than 200 chars must be rejected by init validation")
        } catch (expected: IllegalArgumentException) {
            // expected
        }
    }

    @Test
    fun entryInitRejectsBlankSourcePackage() {
        try {
            NotificationHistoryEntry(
                id = UUID.randomUUID(),
                title = "Title",
                body = "Body",
                sourcePackage = "   ",
                capturedAt = Instant.now(),
            )
            fail("Blank source package must be rejected by init validation")
        } catch (expected: IllegalArgumentException) {
            // expected
        }
    }

    @Test
    fun entryCreateTruncatesToDisplayTransferLimits() {
        val created =
            NotificationHistoryEntry.create(
                title = "T".repeat(80),
                body = "B".repeat(300),
                sourcePackage = "com.example.app",
                capturedAt = Instant.now(),
            )

        assertEquals(NotificationHistoryEntry.MAX_TITLE_LENGTH, created.title.length)
        assertEquals(NotificationHistoryEntry.MAX_BODY_LENGTH, created.body.length)
    }

    @Test
    fun contentDerivesTitleSpaceBody() {
        val created = entry(title = "Hello", body = "World")
        assertEquals("Hello World", created.content)

        runTest {
            // flow shape sanity: capture is observable on the StateFlow
            NotificationHistoryStore.capture(entry(title = "Flow"))
            assertTrue(NotificationHistoryStore.entries.value.isNotEmpty())
        }
    }
}
