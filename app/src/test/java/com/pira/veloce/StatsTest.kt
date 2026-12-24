/**
 * Unit tests for traffic formatting and session accounting.
 */
package com.pira.veloce

import org.junit.Assert.assertEquals
import org.junit.Test

class StatsTest {
    @Test
    fun formatUnits() {
        assertEquals("0 B", bytes(0))
        assertEquals("1.0 KB", bytes(1024))
        assertEquals("1.5 MB", bytes(1572864))
        assertEquals("—", bytes(-1))
    }

    @Test
    fun sessionAccounting() {
        assertEquals("25:10:01", clock(90601))
        assertEquals(-1L, delta(-1, 200))
        assertEquals(0L, delta(120, 200))
        assertEquals(84L, delta(284, 200))
    }
}
