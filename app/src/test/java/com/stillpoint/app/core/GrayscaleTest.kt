package com.stillpoint.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class GrayscaleTest {
    private val now = 1_800_000_000_000L
    private val minute = 60_000L
    private val config = Config(grayscaleApps = setOf("insta", "x"))

    private fun isGray(c: Config, pkg: String, at: Long) = LimitEngine.decide(pkg, c, emptyMap(), at).grayscale

    @Test
    fun `a pause ends by itself, exactly on time`() {
        val paused = config.withGrayscalePaused("insta", 5, now)
        assertFalse(isGray(paused, "insta", now))
        assertFalse(isGray(paused, "insta", now + 5 * minute - 1))
        assertTrue(isGray(paused, "insta", now + 5 * minute))
    }

    @Test
    fun `a pause covers only its own app`() {
        assertTrue(isGray(config.withGrayscalePaused("insta", 5, now), "x", now))
    }

    @Test
    fun `turning a paused app back on ends the pause`() {
        val on = config.withGrayscalePaused("insta", 5, now).withGrayscale("insta")
        assertTrue(isGray(on, "insta", now))
        assertEquals(config, on)
    }

    @Test
    fun `turning off permanently removes the app and any pause`() {
        val off = config.withGrayscalePaused("insta", 5, now).withoutGrayscale("insta")
        assertEquals(Config(grayscaleApps = setOf("x")), off)
        assertFalse(isGray(off, "insta", now + 999 * minute))
    }

    @Test
    fun `pausing again replaces the earlier pause`() {
        val paused = config.withGrayscalePaused("insta", 30, now).withGrayscalePaused("insta", 5, now)
        assertEquals(now + 5 * minute, paused.pausedUntil("insta", now))
    }

    @Test
    fun `pause length stays within bounds`() {
        assertEquals(now + minute, config.withGrayscalePaused("insta", 0, now).pausedUntil("insta", now))
        assertEquals(
            now + MAX_PAUSE_MINUTES * minute,
            config.withGrayscalePaused("insta", 100_000, now).pausedUntil("insta", now),
        )
    }

    @Test
    fun `setting the clock far back does not stretch a pause`() {
        val paused = config.withGrayscalePaused("insta", 5, now)
        assertTrue(isGray(paused, "insta", now - 24 * 60 * minute))
    }

    @Test
    fun `ended pauses are dropped and live ones kept`() {
        val paused = config.withGrayscalePaused("insta", 5, now).withGrayscalePaused("x", 30, now)
        val later = paused.withoutEndedPauses(now + 10 * minute)
        assertNull(later.grayscalePauses["insta"])
        assertNotNull(later.grayscalePauses["x"])
        assertEquals(config.grayscaleApps, later.grayscaleApps)
    }

    @Test
    fun `nothing to drop returns the same object`() {
        val paused = config.withGrayscalePaused("insta", 5, now)
        assertSame(paused, paused.withoutEndedPauses(now))
        assertSame(config, config.withoutEndedPauses(now))
    }

    @Test
    fun `limits apply whether an app is gray, paused or neither`() {
        val limited = config.copy(appLimits = mapOf("insta" to 10))
        val usage = mapOf("insta" to 10 * minute)
        listOf(
            limited,
            limited.withGrayscalePaused("insta", 5, now),
            limited.withoutGrayscale("insta"),
            limited.copy(grayscaleEnabled = false),
        ).forEach { assertEquals(BlockReason.AppLimit(10), LimitEngine.decide("insta", it, usage, now).block) }
    }

    @Test
    fun `pauses survive a round trip`() {
        val paused = config.withGrayscalePaused("insta", 5, now)
        assertEquals(paused, Codec.decodeConfig(Codec.encodeConfig(paused)))
    }

    @Test
    fun `countdown reads naturally`() {
        assertEquals("5m", formatCountdown(5 * minute))
        assertEquals("5m", formatCountdown(4 * minute + 1))
        assertEquals("1m", formatCountdown(minute))
        assertEquals("59s", formatCountdown(59_000))
        assertEquals("1s", formatCountdown(1))
        assertEquals("0s", formatCountdown(-5))
    }

    @Test
    fun `the first short pauses of a day are free, and the rest take a puzzle`() {
        assertTrue(isPauseFree(FREE_PAUSE_MINUTES, pausesToday = 0))
        assertTrue(isPauseFree(5, pausesToday = FREE_PAUSES - 1))
        assertFalse(isPauseFree(5, pausesToday = FREE_PAUSES))
        assertFalse(isPauseFree(FREE_PAUSE_MINUTES + 1, pausesToday = 0))

        val ledger = UsageLedger("2026-12-29").paused("insta", "2026-12-29").paused("insta", "2026-12-29")
        assertEquals(mapOf("insta" to 2), ledger.pauses)
        assertEquals(ledger, Codec.decodeLedger(Codec.encodeLedger(ledger)))
        assertTrue(ledger.forDay("2026-12-30").pauses.isEmpty())
    }
}
