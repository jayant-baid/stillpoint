package com.stillpoint.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdultFilterTest {
    @Test
    fun `the filter counts as on only in strict mode with our host`() {
        assertTrue(AdultFilter.isOn(AdultFilter.DNS))
        assertFalse(AdultFilter.isOn(PrivateDns("opportunistic", AdultFilter.HOST)))
        assertFalse(AdultFilter.isOn(PrivateDns("hostname", "dns.google")))
        assertFalse(AdultFilter.isOn(PrivateDns(null, null)))
    }

    @Test
    fun `restoring keeps the saved DNS, or falls back to automatic`() {
        val nextDns = PrivateDns("hostname", "abc123.dns.nextdns.io")
        assertEquals(nextDns, AdultFilter.restored(nextDns))
        assertEquals("opportunistic", AdultFilter.restored(PrivateDns(null, null)).mode)
    }

    @Test
    fun `the setting survives a round trip`() {
        val config = Config(blockAdultSites = true)
        assertEquals(config, Codec.decodeConfig(Codec.encodeConfig(config)))
    }

    @Test
    fun `an app is used up by its own limit or a shared one`() {
        val config = Config(
            appLimits = mapOf("a" to 1),
            groups = listOf(LimitGroup("g", "G", 2, setOf("b", "c"))),
        )
        val usage = mapOf("a" to 60_000L, "b" to 120_000L)
        assertTrue(LimitEngine.isUsedUp("a", config, usage))
        assertTrue(LimitEngine.isUsedUp("c", config, usage))
        assertFalse(LimitEngine.isUsedUp("a", config, mapOf("a" to 59_999L)))
        assertFalse(LimitEngine.isUsedUp("d", config, usage))
    }

    @Test
    fun `three right answers in a row finish a run, each a different kind`() {
        repeat(200) {
            var run = PuzzleRun(3)
            repeat(3) {
                assertFalse(run.isFinished)
                run = run.answer(run.current.answer.toString())
            }
            assertTrue(run.isFinished)
            assertEquals(3, run.solved.map { it.instruction }.toSet().size)
        }
    }

    @Test
    fun `a wrong answer goes back to the start`() {
        var run = PuzzleRun(3)
        repeat(2) { run = run.answer(run.current.answer.toString()) }
        run = run.answer("0")
        assertEquals(0, run.solved.size)
        assertFalse(run.isFinished)
    }
}
