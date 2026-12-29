package com.stillpoint.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SteadyClockTest {
    private val hour = 60 * 60 * 1_000L
    private val start = 1_800_000_000_000L
    private val known = ClockState(start, elapsed = 10 * hour, boot = 5, hasNetworkTime = true)

    private fun next(
        last: ClockState?,
        phone: Long,
        elapsed: Long,
        boot: Int = 5,
        network: Long? = null,
        automatic: Boolean = false,
    ) = SteadyClock.next(last, phone, elapsed, boot, network, automatic)

    @Test
    fun `setting the clock forward doesn't end the 48 hour wait`() {
        val config = Config(blockAdultSites = true).withAdultOffRequested(start)
        val phone = start + 72 * hour
        val online = next(known, phone, 11 * hour, network = start + hour)
        val offline = next(known, phone, 11 * hour)
        for (clock in listOf(online, offline)) {
            assertEquals(start + hour, clock.time)
            assertTrue(config.withAdultOffDue(clock.time).blockAdultSites)
        }
    }

    @Test
    fun `restarting offline with the clock set forward doesn't either`() {
        for (automatic in listOf(true, false)) {
            val restarted = next(known, start + 72 * hour, elapsed = 60_000L, boot = 6, automatic = automatic)
            assertEquals(start + 60_000L, restarted.time)
            // Once online, the time the phone was off counts as well.
            val online = next(restarted, start + 8 * hour, elapsed = 120_000L, boot = 6, network = start + 8 * hour)
            assertEquals(start + 8 * hour, online.time)
        }
    }

    @Test
    fun `time goes on while offline`() {
        assertEquals(start + 5 * hour, next(known, start, 15 * hour).time)
    }

    @Test
    fun `the first time ever has to come from the phone if there is no other`() {
        assertEquals(start, next(null, start, hour).time)
        assertEquals(start + 5, next(null, start, hour, network = start + 5).time)
    }

    @Test
    fun `a phone that never gives network time is believed while it sets its own clock`() {
        val old = known.copy(hasNetworkTime = false)
        assertEquals(start + 9 * hour, next(old, start + 9 * hour, 11 * hour, automatic = true).time)
        assertEquals("set by hand", start + hour, next(old, start + 9 * hour, 11 * hour).time)
        assertEquals("off overnight", start + 9 * hour, next(old, start + 9 * hour, 1L, boot = 6).time)
        assertEquals("never back", start, next(old, start - 9 * hour, 1L, boot = 6).time)
    }

    @Test
    fun `it survives a round trip`() {
        assertEquals(known, Codec.decodeClock(Codec.encodeClock(known)))
    }

    @Test
    fun `going to another time zone and back keeps the time used`() {
        assertEquals("2026-12-30", ResetClock.notBefore("2026-12-29", counted = "2026-12-30"))
        assertEquals("2026-12-31", ResetClock.notBefore("2026-12-31", counted = "2026-12-30"))
        assertEquals("a wrong day far ahead isn't kept", "2026-12-29", ResetClock.notBefore("2026-12-29", counted = "2030-01-01"))
    }
}
