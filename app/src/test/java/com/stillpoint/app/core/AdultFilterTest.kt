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
    fun `switching off waits 48 hours, then happens by itself`() {
        val on = Config(blockAdultSites = true)
        val asked = on.withAdultOffRequested(now = 1_000L)
        assertEquals(1_000L + 48 * 60 * 60 * 1_000L, asked.adultOffAt)
        assertTrue(asked.withAdultOffDue(asked.adultOffAt - 1).blockAdultSites)
        assertEquals(Config(), asked.withAdultOffDue(asked.adultOffAt))
    }

    @Test
    fun `asking again doesn't restart or shorten the wait, and keeping it is free`() {
        val asked = Config(blockAdultSites = true).withAdultOffRequested(now = 1_000L)
        assertEquals(asked, asked.withAdultOffRequested(now = 5_000L))
        assertEquals(Config(blockAdultSites = true), asked.withAdultOffCancelled())
        assertEquals(Config(), Config().withAdultOffRequested(now = 1_000L))
    }

    @Test
    fun `a pending switch-off survives a restart`() {
        val asked = Config(blockAdultSites = true).withAdultOffRequested(now = 1_000L)
        assertEquals(asked, Codec.decodeConfig(Codec.encodeConfig(asked)))
    }

    @Test
    fun `browsers are told to leave lookups to Private DNS`() {
        assertEquals("off", AdultFilter.browserPolicies["DnsOverHttpsMode"])
        assertTrue("com.android.chrome" in AdultFilter.policyBrowsers)
    }

    @Test
    fun `settings saved with the old VPN guard still load`() {
        val old = "{\"dnsGuard\":true,\"nextDnsId\":\"abc123\"," +
            Codec.encodeConfig(Config(blockAdultSites = true)).removePrefix("{")
        assertEquals(Config(blockAdultSites = true), Codec.decodeConfig(old))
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

    @Test
    fun `the strict filter has its own host, and only that counts as on`() {
        assertTrue(AdultFilter.isOn(AdultFilter.dns(strict = true), strict = true))
        assertFalse(AdultFilter.isOn(AdultFilter.DNS, strict = true))
        assertFalse(AdultFilter.isOn(AdultFilter.dns(strict = true), strict = false))
    }

    @Test
    fun `strict is free to switch on, and takes the puzzle to leave while blocking`() {
        val blocking = Config(blockAdultSites = true)
        assertTrue(blocking.withStrictFilterOn().strictFilter)
        val strict = blocking.copy(strictFilter = true)
        assertTrue(strict.withStrictFilterOff().strictFilter)
        assertFalse(strict.withStrictFilterOff(solvedPuzzle = true).strictFilter)
        assertFalse(Config(strictFilter = true).withStrictFilterOff().strictFilter)
        assertEquals(strict, Codec.decodeConfig(Codec.encodeConfig(strict)))
    }
}
