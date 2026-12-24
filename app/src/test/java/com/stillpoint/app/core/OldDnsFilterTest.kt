package com.stillpoint.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OldDnsFilterTest {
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
}
