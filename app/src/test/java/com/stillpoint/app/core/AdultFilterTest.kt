package com.stillpoint.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdultFilterTest {
    @Test
    fun `only the old filter's own hosts are put back`() {
        assertTrue(OldDnsFilter.isOurs(PrivateDns("hostname", "Family.cloudflare-dns.com")))
        assertTrue(OldDnsFilter.isOurs(PrivateDns("hostname", "family-filter-dns.cleanbrowsing.org")))
        assertFalse("switched off by hand", OldDnsFilter.isOurs(PrivateDns("off", "family.cloudflare-dns.com")))
        assertFalse(OldDnsFilter.isOurs(PrivateDns("hostname", "dns.google")))
        assertFalse(OldDnsFilter.isOurs(PrivateDns(null, null)))
    }

    @Test
    fun `restoring keeps the saved DNS, or falls back to automatic`() {
        val nextDns = PrivateDns("hostname", "abc123.dns.nextdns.io")
        assertEquals(nextDns, OldDnsFilter.restored(nextDns))
        assertEquals("opportunistic", OldDnsFilter.restored(PrivateDns(null, null)).mode)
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
    fun `browsers get the list as JSON text, within Chrome's limit`() {
        val list = org.json.JSONArray(AdultFilter.browserPolicies["URLBlocklist"] as String)
        assertEquals(AdultFilter.blocked.size, list.length())
        assertTrue(list.length() in 100..AdultFilter.MAX_BLOCKED)
        assertEquals(true, AdultFilter.browserPolicies["ForceGoogleSafeSearch"])
        assertFalse("DNS is left alone", AdultFilter.browserPolicies.keys.any { "Dns" in it })
        assertTrue("com.brave.browser" in AdultFilter.policyBrowsers)
    }

    @Test
    fun `every entry is a plain host, so none can block more than it says`() {
        AdultFilter.blocked.forEach { assertTrue(it, Regex("[a-z0-9-]+(\\.[a-z0-9-]+)*").matches(it)) }
        listOf("com", "org", "net", "google.com", "reddit.com", "youtube.com").forEach { assertFalse(it, it in AdultFilter.blocked) }
    }

    @Test
    fun `settings saved with the DNS filter and browser lock still load`() {
        val old = "{\"browserSettingsLock\":true,\"strictFilter\":true,\"browserSettingsOpenUntil\":5," +
            Codec.encodeConfig(Config(blockAdultSites = true)).removePrefix("{")
        assertEquals(Config(blockAdultSites = true), Codec.decodeConfig(old))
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
}
