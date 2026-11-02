package com.example.smaclo.log

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class DiagnosticsLogTest {
    @Before
    fun setup() {
        DiagnosticsLog.clear()
    }

    @Test
    fun `appends entries in order`() {
        DiagnosticsLog.append("first")
        DiagnosticsLog.append("second")
        DiagnosticsLog.append("third")

        val snapshot = DiagnosticsLog.snapshot()
        assertEquals(listOf("first", "second", "third"), snapshot)
    }

    @Test
    fun `snapshot returns a copy not the live buffer`() {
        DiagnosticsLog.append("entry")
        val snapshot = DiagnosticsLog.snapshot()

        DiagnosticsLog.append("later")

        assertEquals(1, snapshot.size)
        assertEquals("entry", snapshot[0])
        assertEquals(2, DiagnosticsLog.snapshot().size)
    }

    @Test
    fun `caps capacity and drops oldest entries`() {
        repeat(DiagnosticsLog.MAX_ENTRIES + 10) { index ->
            DiagnosticsLog.append("entry-$index")
        }

        val snapshot = DiagnosticsLog.snapshot()
        assertEquals(DiagnosticsLog.MAX_ENTRIES, snapshot.size)
        assertEquals("entry-10", snapshot.first())
        assertEquals("entry-${DiagnosticsLog.MAX_ENTRIES + 9}", snapshot.last())
    }

    @Test
    fun `clear empties the buffer`() {
        DiagnosticsLog.append("a")
        DiagnosticsLog.append("b")

        DiagnosticsLog.clear()

        assertTrue(DiagnosticsLog.snapshot().isEmpty())
    }

    @Test
    fun `append bumps revision`() {
        val initial = DiagnosticsLog.revision.value

        DiagnosticsLog.append("one")
        val after1 = DiagnosticsLog.revision.value
        DiagnosticsLog.append("two")
        val after2 = DiagnosticsLog.revision.value

        assertTrue(after1 > initial)
        assertTrue(after2 > after1)
    }

    @Test
    fun `clear bumps revision`() {
        DiagnosticsLog.append("entry")
        val before = DiagnosticsLog.revision.value

        DiagnosticsLog.clear()

        assertTrue(DiagnosticsLog.revision.value > before)
    }

    @Test
    fun `revision survives clear-then-append for UI refresh`() {
        DiagnosticsLog.append("a")
        DiagnosticsLog.clear()
        DiagnosticsLog.append("b")

        val snapshot = DiagnosticsLog.snapshot()
        assertEquals(listOf("b"), snapshot)
        assertTrue(DiagnosticsLog.revision.value >= 3)
    }
}
