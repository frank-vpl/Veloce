/**
 * Unit tests for the once-per-connection exit-location lookup.
 */
package com.pira.veloce

import org.junit.Assert.*
import org.junit.Test

class ExitLocationTest {
    private val berlin =
        ExitLocation("192.0.2.1", "Germany", "DE", "Berlin", "Berlin")
    private val key = ExitConnectionKey("node-1", started = 1_000L)

    /**
     * The lookup is started once per connection by the service;
     * a UI remount (tab switch, server list, foreground) asking
     * again for the same connection must not refetch, while a
     * reconnect (new connect time) or another server must.
     */
    @Test
    fun lookupStartsOncePerConnection() {
        val tracker = ExitLookupTracker()
        assertTrue(tracker.begin(key))
        assertFalse(tracker.begin(key))
        assertFalse(tracker.begin(key.copy()))
        // Same server, reconnected: new identity, lookup runs again.
        assertTrue(tracker.begin(key.copy(started = 2_000L)))
        assertFalse(tracker.isCurrent(key))
        // Another server at the same moment is a new identity too.
        assertTrue(tracker.begin(key.copy(nodeId = "node-2", started = 2_000L)))
    }

    @Test
    fun disconnectClearsAndStaleResultsAreDropped() {
        val tracker = ExitLookupTracker()
        assertTrue(tracker.begin(key))
        tracker.clear()
        assertFalse(tracker.isCurrent(key))
        /**
         * A fetch that returns after disconnect publishes nothing
         * and does not keep retrying.
         */
        var fetches = 0
        var published: ExitLocation? = null
        val done =
            ExitLocations.runLookup(
                key = key,
                fetch = {
                    fetches++
                    berlin
                },
                sleep = {},
                publish = {
                    published = it
                    true
                },
                tracker = tracker,
            )
        assertFalse(done)
        assertEquals(0, fetches)
        assertNull(published)
        /**
         * Clearing a different (older) key must not cancel the
         * connection that replaced it.
         */
        val next = key.copy(started = 3_000L)
        assertTrue(tracker.begin(next))
        tracker.clear(key)
        assertTrue(tracker.isCurrent(next))
    }

    @Test
    fun resultArrivingAfterServerSwitchIsNotPublished() {
        val tracker = ExitLookupTracker()
        assertTrue(tracker.begin(key))
        var published: ExitLocation? = null
        val done =
            ExitLocations.runLookup(
                key = key,
                fetch = {
                    /*
                     * The user switches server while this fetch is
                     * in flight; its result belongs to the old exit.
                     */
                    tracker.begin(key.copy(nodeId = "node-2", started = 2_000L))
                    berlin
                },
                sleep = {},
                publish = {
                    published = it
                    true
                },
                tracker = tracker,
            )
        assertFalse(done)
        assertNull(published)
    }

    /**
     * New-connection behavior is unchanged: first try 2s after
     * connecting, then the spaced retries, stopping at the first
     * answer; five failures publish nothing (globe only).
     */
    @Test
    fun scheduleRetriesFiveTimesAndStopsAtFirstAnswer() {
        val tracker = ExitLookupTracker()
        assertTrue(tracker.begin(key))
        val sleeps = mutableListOf<Long>()
        var fetches = 0
        var published: ExitLocation? = null
        val done =
            ExitLocations.runLookup(
                key = key,
                fetch = {
                    fetches++
                    if (fetches < 3) null else berlin
                },
                sleep = { sleeps += it },
                publish = {
                    published = it
                    true
                },
                tracker = tracker,
            )
        assertTrue(done)
        assertEquals(3, fetches)
        assertEquals(berlin, published)
        assertEquals(listOf(2_000L, 5_000L, 10_000L), sleeps)

        val failing = ExitLookupTracker()
        assertTrue(failing.begin(key))
        val failSleeps = mutableListOf<Long>()
        var failFetches = 0
        val failDone =
            ExitLocations.runLookup(
                key = key,
                fetch = {
                    failFetches++
                    null
                },
                sleep = { failSleeps += it },
                publish = { true },
                tracker = failing,
            )
        assertFalse(failDone)
        assertEquals(5, failFetches)
        assertEquals(
            listOf(2_000L, 5_000L, 10_000L, 15_000L, 20_000L),
            failSleeps,
        )
    }

    /**
     * The flag lives in the session, not in a screen: a fresh
     * session (disconnect, starting, a new connection) has no
     * exit, and publishing only fills the connected session.
     */
    @Test
    fun exitLivesInSessionAndClearsWithIt() {
        assertNull(Session().exit)
        assertNull(Session(Phase.STARTING).exit)
        assertNull(Session(Phase.STOPPING).exit)
        val connected = Session(Phase.ON, started = 1_000L, id = "node-1")
        assertNull(connected.exit)
        val withExit = connected.copy(exit = berlin)
        assertEquals(berlin, withExit.exit)
        assertEquals(connected.started, withExit.started)
        assertEquals(connected.id, withExit.id)
    }
}
