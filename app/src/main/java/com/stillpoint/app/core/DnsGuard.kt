package com.stillpoint.app.core

/** A range of internet addresses, such as 1.1.1.1/32. */
data class AddressRange(val address: String, val prefix: Int)

/**
 * The DNS services a browser can use to look sites up for itself, skipping the phone's adult site
 * filter. Any list like this is incomplete: a lesser-known service isn't caught.
 *
 * It must never hold the addresses of [AdultFilter.HOST], which are 1.1.1.3, 1.0.0.3,
 * 2606:4700:4700::1113 and 2606:4700:4700::1003, or the filter itself would stop working.
 */
object DnsGuard {
    val blocked: List<AddressRange> = """
        1.1.1.1 1.0.0.1 1.1.1.2 1.0.0.2
        104.16.248.249 104.16.249.249
        162.159.61.3 162.159.61.4 172.64.41.3 172.64.41.4
        2606:4700:4700::1111 2606:4700:4700::1001 2606:4700:4700::1112 2606:4700:4700::1002
        2606:4700::6810:f8f9 2606:4700::6810:f9f9 2606:4700:9a63:8ced::/64
        2a06:98c1:52::3 2a06:98c1:52::4 2803:f800:53::3 2803:f800:53::4
        8.8.8.8 8.8.4.4 2001:4860:4860::8888 2001:4860:4860::8844
        9.9.9.9 9.9.9.10 9.9.9.11 9.9.9.12
        149.112.112.9 149.112.112.10 149.112.112.11 149.112.112.12 149.112.112.112
        2620:fe::/48
        208.67.222.222 208.67.220.220 208.67.222.123 208.67.220.123 146.112.41.2 146.112.41.3
        2620:119:35::35 2620:119:53::53 2620:119:fc::2 2620:119:fc::3
        45.90.28.0/24 45.90.30.0/24 2a07:a8c0::/32 2a07:a8c1::/32
        217.146.10.59 139.84.176.72 2a00:11c0:27:1::53 2401:c080:3400:2745:5400:6ff:fe7b:551a
        94.140.14.0/24 94.140.15.0/24 185.113.30.0/24 2a10:50c0::/32
        185.228.168.0/24 185.228.169.0/24 2a0d:2a00:1:: 2a0d:2a00:2::
        194.242.2.0/24 2a07:e340::/32
        76.76.2.0/24 76.76.10.0/24 2606:1a40::/32
        185.222.222.222 45.11.45.11 143.244.128.32 2a09:: 2a11:: 2400:6180:100:d0::798:d001
        185.71.138.138 2001:67c:930::1
        223.5.5.5 223.6.6.6 2400:3200::1 2400:3200:baba::1
        120.53.53.53 1.12.12.12
    """.split(Regex("\\s+")).filter { it.isNotEmpty() }.map {
        val address = it.substringBefore('/')
        val whole = if (':' in address) 128 else 32
        AddressRange(address, it.substringAfter('/', "").toIntOrNull() ?: whole)
    }

    private const val TCP = 6
    private const val UDP = 17
    private val EncryptedDnsPorts = setOf(443, 853)

    /**
     * Whether an IP packet caught by the guard is a browser asking for an encrypted lookup. Ordinary
     * lookups and pings are dropped too, but prove nothing about the browser's settings.
     */
    fun isLookup(packet: ByteArray, length: Int): Boolean {
        if (length < 1) return false
        val header: Int
        val protocol: Int
        when (packet[0].toInt() and 0xF0) {
            0x40 -> {
                if (length < 20) return false
                header = (packet[0].toInt() and 0x0F) * 4
                protocol = packet[9].toInt() and 0xFF
            }
            0x60 -> {
                if (length < 40) return false
                header = 40
                protocol = packet[6].toInt() and 0xFF
            }
            else -> return false
        }
        if (protocol != TCP && protocol != UDP || length < header + 4) return false
        val port = (packet[header + 2].toInt() and 0xFF shl 8) or (packet[header + 3].toInt() and 0xFF)
        return port in EncryptedDnsPorts
    }
}
