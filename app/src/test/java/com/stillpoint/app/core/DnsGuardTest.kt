package com.stillpoint.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger
import java.net.InetAddress

class DnsGuardTest {
    private fun AddressRange.contains(text: String): Boolean {
        val start = InetAddress.getByName(address).address
        val other = InetAddress.getByName(text).address
        if (start.size != other.size) return false
        val shift = start.size * 8 - prefix
        return BigInteger(1, start).shiftRight(shift) == BigInteger(1, other).shiftRight(shift)
    }

    private fun isBlocked(address: String) = DnsGuard.blocked.any { it.contains(address) }

    @Test
    fun `the filter's own addresses are never blocked`() =
        listOf("1.1.1.3", "1.0.0.3", "2606:4700:4700::1113", "2606:4700:4700::1003")
            .forEach { assertFalse(it, isBlocked(it)) }

    @Test
    fun `well-known DNS services are blocked`() =
        listOf("1.1.1.1", "1.0.0.1", "162.159.61.3", "8.8.8.8", "9.9.9.9", "45.90.28.77", "2606:4700:4700::1111")
            .forEach { assertTrue(it, isBlocked(it)) }

    @Test
    fun `ranges start on a boundary, as Android insists`() = DnsGuard.blocked.forEach {
        val start = InetAddress.getByName(it.address).address
        val rest = BigInteger.ONE.shiftLeft(start.size * 8 - it.prefix) - BigInteger.ONE
        assertEquals(it.toString(), BigInteger.ZERO, BigInteger(1, start).and(rest))
    }

    private fun ipv4(protocol: Int, port: Int) = ByteArray(40).also {
        it[0] = 0x45
        it[9] = protocol.toByte()
        it[22] = (port shr 8).toByte()
        it[23] = port.toByte()
    }

    private fun ipv6(protocol: Int, port: Int) = ByteArray(60).also {
        it[0] = 0x60
        it[6] = protocol.toByte()
        it[42] = (port shr 8).toByte()
        it[43] = port.toByte()
    }

    @Test
    fun `encrypted lookups are noticed`() {
        for (protocol in listOf(6, 17)) for (port in listOf(443, 853)) {
            assertTrue(DnsGuard.isLookup(ipv4(protocol, port), 40))
            assertTrue(DnsGuard.isLookup(ipv6(protocol, port), 60))
        }
    }

    @Test
    fun `other and broken packets are not`() {
        assertFalse(DnsGuard.isLookup(ipv4(17, 53), 40))
        assertFalse(DnsGuard.isLookup(ipv4(1, 443), 40))
        assertFalse(DnsGuard.isLookup(ipv6(58, 443), 60))
        assertFalse(DnsGuard.isLookup(ipv4(6, 443), 21))
        assertFalse(DnsGuard.isLookup(ipv6(6, 443), 12))
        assertFalse(DnsGuard.isLookup(ByteArray(0), 0))
    }

    @Test
    fun `the setting survives a round trip`() {
        val config = Config(blockAdultSites = true, dnsGuard = true)
        assertEquals(config, Codec.decodeConfig(Codec.encodeConfig(config)))
    }
}
