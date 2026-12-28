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

    @Test
    fun sessionDeltaWithoutLoopbackHop() {
        // Direct profile: no local hop, loopback delta is zero and
        // the UID delta is shown unchanged.
        assertEquals(189_000_000L, sessionDelta(1_189_000_000L, 1_000_000_000L, 5_000L, 5_000L))
        assertEquals(14_500_000L, sessionDelta(514_500_000L, 500_000_000L, 7_000L, 7_000L))
    }

    @Test
    fun sessionDeltaOnePsiphonHop() {
        // Screenshot scale: D=189 MB down, U=14.5 MB up through one
        // 127.0.0.1 hop makes the raw UID counters read
        // Rx=2D+U=392.5 MB and Tx=D+2U=218 MB. Subtracting the
        // loopback delta (D+U in each direction) recovers D and U.
        val loDelta = 203_500_000L
        assertEquals(
            189_000_000L,
            sessionDelta(1_392_500_000L, 1_000_000_000L, 10_000L + loDelta, 10_000L),
        )
        assertEquals(
            14_500_000L,
            sessionDelta(718_000_000L, 500_000_000L, 20_000L + loDelta, 20_000L),
        )
    }

    @Test
    fun sessionDeltaMultipleLoopbackHops() {
        // Two local hops: UID Rx=3D+2U, Tx=2D+3U and the loopback
        // delta is 2(D+U) per direction; correction still gives D/U.
        val d = 100_000_000L
        val u = 10_000_000L
        val loDelta = 2 * (d + u)
        assertEquals(d, sessionDelta(3 * d + 2 * u, 0L, loDelta, 0L))
        assertEquals(u, sessionDelta(2 * d + 3 * u, 0L, loDelta, 0L))
    }

    @Test
    fun sessionDeltaUnsupportedLoopbackFallsBack() {
        // Loopback counter unsupported at baseline or now: keep the
        // raw UID delta rather than hiding the totals.
        assertEquals(84L, sessionDelta(284L, 200L, 900L, -1L))
        assertEquals(84L, sessionDelta(284L, 200L, -1L, 900L))
        assertEquals(84L, sessionDelta(284L, 200L, -1L, -1L))
    }

    @Test
    fun sessionDeltaUnknownAndResetCounters() {
        // UID unknown or reset, and loopback reset, are unknown:
        // the caller keeps the last known total.
        assertEquals(-1L, sessionDelta(-1L, 200L, 300L, 100L))
        assertEquals(-1L, sessionDelta(284L, -1L, 300L, 100L))
        assertEquals(-1L, sessionDelta(120L, 200L, 300L, 100L))
        assertEquals(-1L, sessionDelta(284L, 200L, 50L, 100L))
    }

    @Test
    fun sessionDeltaClampsUnrelatedLoopback() {
        // The loopback counter is device-wide; other apps' local
        // traffic can exceed this session's UID delta. Clamp at
        // zero instead of showing a negative total.
        assertEquals(0L, sessionDelta(284L, 200L, 10_000L, 100L))
    }
}
