package com.stillpoint.app.core

/** Android's Private DNS setting. Either part can be missing on a phone where it was never changed. */
data class PrivateDns(val mode: String?, val host: String?)

object AdultFilter {
    /** Cloudflare for Families, which refuses to look up adult and malware sites. */
    const val HOST = "family.cloudflare-dns.com"

    /** "hostname" is the strict mode: Android won't fall back to an unfiltered DNS server. */
    val DNS = PrivateDns(mode = "hostname", host = HOST)

    /** What Private DNS should go back to. A missing mode means Android's own default, automatic. */
    fun restored(saved: PrivateDns) = saved.copy(mode = saved.mode ?: "opportunistic")

    /**
     * While the VPN does the filtering, the strict mode would send lookups around it. Anything else
     * can stay as it is.
     */
    fun wouldSkipVpn(current: PrivateDns): Boolean = current.mode == DNS.mode

    val automatic = PrivateDns(mode = "opportunistic", host = null)

    fun isOn(current: PrivateDns): Boolean =
        current.mode == DNS.mode && current.host.equals(HOST, ignoreCase = true)
}
