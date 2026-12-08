package com.stillpoint.app.core

/** Just enough of the DNS format to tell which site is being looked up, and to refuse. */
object Dns {
    const val SERVER_FAILURE = 2
    const val NO_SUCH_NAME = 3
    private const val HEADER = 12
    const val TYPE_A = 1
    private const val TYPE_AAAA = 28

    /** [end] is where the question stops in the message. */
    data class Question(val name: String, val type: Int, val end: Int)

    /** The one question in a [query], or null if it isn't a query we understand. */
    fun question(query: ByteArray): Question? {
        if (query.size < HEADER || query[2].toInt() and 0x80 != 0 || query.u16(4) != 1) return null
        val labels = mutableListOf<String>()
        var at = HEADER
        while (true) {
            if (at >= query.size) return null
            val length = query.u8(at++)
            if (length == 0) break
            if (length > 63 || at + length > query.size) return null
            labels += String(query, at, length, Charsets.ISO_8859_1).lowercase()
            at += length
        }
        if (at + 4 > query.size) return null
        return Question(labels.joinToString("."), query.u16(at), at + 4)
    }

    /** The same question, asking only for the site's ordinary address. */
    fun addressQuery(query: ByteArray, question: Question): ByteArray =
        query.copyOf(question.end).also {
            it.put16(2, 0x0100)
            for (count in 6..10 step 2) it.put16(count, 0)
            it.put16(question.end - 4, TYPE_A)
        }

    /** A refusal, with nothing but the question and a [code] saying why. */
    fun refusal(query: ByteArray, question: Question, code: Int): ByteArray =
        query.copyOf(question.end).also {
            it.put16(2, 0x8180 or code)
            for (count in 6..10 step 2) it.put16(count, 0)
        }

    /** Whether [response] answers [query], rather than something else. */
    fun answers(response: ByteArray, query: ByteArray): Boolean =
        response.size >= HEADER && response[2].toInt() and 0x80 != 0 && response.u16(0) == query.u16(0)

    /** Whether the family filter refused the site, which it does by giving the address 0.0.0.0. */
    fun isFiltered(response: ByteArray): Boolean {
        if (response.size < HEADER) return false
        var at = HEADER
        repeat(response.u16(4)) { at = skipName(response, at) + 4 }
        repeat(response.u16(6)) {
            at = skipName(response, at)
            if (at + 10 > response.size) return false
            val type = response.u16(at)
            val length = response.u16(at + 8)
            at += 10
            if (at + length > response.size) return false
            if ((type == TYPE_A || type == TYPE_AAAA) && (at until at + length).all { response[it].toInt() == 0 }) {
                return true
            }
            at += length
        }
        return false
    }

    /** Where the name at [start] ends. Past the end of the message if it's broken. */
    private fun skipName(message: ByteArray, start: Int): Int {
        var at = start
        while (at < message.size) {
            val length = message.u8(at)
            if (length == 0) return at + 1
            if (length >= 0xC0) return at + 2
            at += length + 1
        }
        return at
    }

    /** The profile in a NextDNS address, however it was copied: a bare ID, a host name or a link. */
    fun nextDnsId(text: String): String? =
        Regex("""(?:https://dns\.nextdns\.io/)?(?:[a-z0-9-]+-)?([0-9a-f]{6})(?:\.dns\.nextdns\.io)?/?""")
            .matchEntire(text.trim().lowercase())?.groupValues?.get(1)
}

/** A DNS lookup as it arrives from the phone: an IPv4 packet holding a UDP message to port 53. */
class LookupPacket private constructor(private val ip: ByteArray, private val header: Int) {
    val query: ByteArray get() = ip.copyOfRange(header + UDP_HEADER, ip.size)

    /** The packet that takes [response] back to whoever asked. */
    fun reply(response: ByteArray): ByteArray {
        val out = ByteArray(IP_HEADER + UDP_HEADER + response.size)
        out[0] = 0x45
        out.put16(2, out.size)
        out[8] = 64
        out[9] = UDP.toByte()
        ip.copyInto(out, 12, 16, 20)
        ip.copyInto(out, 16, 12, 16)
        out.put16(10, checksum(out))
        ip.copyInto(out, IP_HEADER, header + 2, header + 4)
        ip.copyInto(out, IP_HEADER + 2, header, header + 2)
        out.put16(IP_HEADER + 4, UDP_HEADER + response.size)
        // The UDP checksum stays at zero, which in IPv4 means there isn't one.
        response.copyInto(out, IP_HEADER + UDP_HEADER)
        return out
    }

    companion object {
        private const val IP_HEADER = 20
        private const val UDP_HEADER = 8
        private const val UDP = 17

        fun parse(buffer: ByteArray, length: Int): LookupPacket? {
            if (length < IP_HEADER + UDP_HEADER || buffer.u8(0) shr 4 != 4 || buffer.u8(9) != UDP) return null
            val header = (buffer.u8(0) and 0x0F) * 4
            val total = buffer.u16(2)
            // A later piece of a split packet has no UDP header. A lookup is never big enough to split.
            if (buffer.u16(6) and 0x3FFF != 0 || header < IP_HEADER) return null
            if (total > length || total < header + UDP_HEADER || buffer.u16(header + 2) != 53) return null
            return LookupPacket(buffer.copyOf(total), header)
        }

        private fun checksum(header: ByteArray): Int {
            var sum = (0 until IP_HEADER step 2).sumOf { header.u16(it) }
            while (sum shr 16 != 0) sum = (sum and 0xFFFF) + (sum shr 16)
            return sum.inv() and 0xFFFF
        }
    }
}

private fun ByteArray.u8(at: Int): Int = this[at].toInt() and 0xFF

private fun ByteArray.u16(at: Int): Int = if (at + 1 < size) (u8(at) shl 8) or u8(at + 1) else 0

private fun ByteArray.put16(at: Int, value: Int) {
    this[at] = (value shr 8).toByte()
    this[at + 1] = value.toByte()
}
