package com.stillpoint.app.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import kotlin.random.Random

class DnsTest {
    private fun query(name: String, type: Int = 1, extra: Int = 0): ByteArray {
        val labels = name.split(".").flatMap { listOf(it.length.toByte()) + it.toByteArray().toList() }
        return byteArrayOf(0x12, 0x34, 1, 0, 0, 1, 0, 0, 0, 0, 0, extra.toByte()) +
            labels + byteArrayOf(0, 0, type.toByte(), 0, 1) + ByteArray(extra * 11)
    }

    /** A response with one compressed answer, as real servers send. */
    private fun response(name: String, type: Int, data: ByteArray): ByteArray {
        val out = query(name, type)
        out[2] = 0x81.toByte()
        out[7] = 1
        return out + byteArrayOf(0xC0.toByte(), 12, 0, type.toByte(), 0, 1, 0, 0, 0, 60, 0, data.size.toByte()) + data
    }

    @Test
    fun `reads the question`() {
        val question = Dns.question(query("Www.Example.com", 28, extra = 1))!!
        assertEquals("www.example.com", question.name)
        assertEquals(28, question.type)
    }

    @Test
    fun `ignores responses and broken messages`() {
        assertNull(Dns.question(response("a.com", 1, ByteArray(4))))
        assertNull(Dns.question(query("example.com").copyOf(20)))
        assertNull(Dns.question(ByteArray(0)))
    }

    @Test
    fun `the address query asks for the same name`() {
        val original = query("example.com", 65, extra = 1)
        val changed = Dns.addressQuery(original, Dns.question(original)!!)
        assertArrayEquals(query("example.com", 1), changed)
    }

    @Test
    fun `a refusal answers the query`() {
        val original = query("example.com", extra = 1)
        val refusal = Dns.refusal(original, Dns.question(original)!!, Dns.NO_SUCH_NAME)
        assertTrue(Dns.answers(refusal, original))
        assertEquals(3, refusal[3].toInt() and 0x0F)
        assertEquals(0, refusal[11].toInt())
    }

    @Test
    fun `spots a filtered site and nothing else`() {
        assertTrue(Dns.isFiltered(response("bad.com", 1, ByteArray(4))))
        assertTrue(Dns.isFiltered(response("bad.com", 28, ByteArray(16))))
        assertFalse(Dns.isFiltered(response("good.com", 1, byteArrayOf(10, 0, 0, 0))))
        assertFalse(Dns.isFiltered(response("good.com", 65, ByteArray(4))))
    }

    @Test
    fun `garbage never crashes it`() = repeat(20_000) {
        val random = Random(it)
        val bytes = random.nextBytes(random.nextInt(0, 80))
        Dns.isFiltered(bytes)
        Dns.question(bytes)
        LookupPacket.parse(bytes, bytes.size)?.reply(bytes)
        Unit
    }

    private fun packet(payload: ByteArray, port: Int = 53): ByteArray =
        ByteBuffer.allocate(28 + payload.size)
            .put(0x45).put(0).putShort((28 + payload.size).toShort())
            .putInt(0x00004000).put(64).put(17).putShort(0)
            .put(byteArrayOf(10, 83, 80, 1)).put(byteArrayOf(10, 83, 80, 2))
            .putShort(40_000.toShort()).putShort(port.toShort())
            .putShort((8 + payload.size).toShort()).putShort(0)
            .put(payload).array()

    @Test
    fun `a lookup is unwrapped and its answer goes back to the sender`() {
        val asked = query("example.com")
        val bytes = packet(asked)
        val lookup = LookupPacket.parse(bytes + ByteArray(50), bytes.size)!!
        assertArrayEquals(asked, lookup.query)

        val reply = lookup.reply(byteArrayOf(1, 2, 3))
        assertEquals(31, reply.size)
        assertArrayEquals(byteArrayOf(10, 83, 80, 2, 10, 83, 80, 1), reply.copyOfRange(12, 20))
        val ports = ByteBuffer.wrap(reply, 20, 4)
        assertEquals(53, ports.getShort().toInt())
        assertEquals(40_000, ports.getShort().toInt() and 0xFFFF)
        // A correct IP header, checksum included, adds up to all ones.
        var sum = (0 until 20 step 2).sumOf { ByteBuffer.wrap(reply).getShort(it).toInt() and 0xFFFF }
        sum = (sum and 0xFFFF) + (sum shr 16)
        assertEquals(0xFFFF, sum)
    }

    @Test
    fun `other packets are left alone`() =
        packet(query("example.com"), port = 443).let { assertNull(LookupPacket.parse(it, it.size)) }

    @Test
    fun `finds the NextDNS profile however it was copied`() {
        listOf("abc123", " ABC123 ", "abc123.dns.nextdns.io", "my-phone-abc123.dns.nextdns.io", "https://dns.nextdns.io/abc123")
            .forEach { assertEquals(it, "abc123", Dns.nextDnsId(it)) }
        listOf("", "hello", "dns.google", "abc123.evil.com", "https://evil.com/abc123")
            .forEach { assertNull(it, Dns.nextDnsId(it)) }
    }
}
