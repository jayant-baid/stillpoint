package com.stillpoint.app.core

/** Android's Private DNS setting. Either part can be missing on a phone where it was never changed. */
data class PrivateDns(val mode: String?, val host: String?)

/**
 * Versions before 0.12 blocked adult sites by pointing Private DNS at a family filter, which slowed
 * every lookup on the phone. This is only what's needed to put the person's own setting back.
 */
object OldDnsFilter {
    private val hosts = setOf("family.cloudflare-dns.com", "family-filter-dns.cleanbrowsing.org")

    /** Whether [current] is a filter Stillpoint set. Anything else is the person's own choice. */
    fun isOurs(current: PrivateDns): Boolean =
        current.mode == "hostname" && current.host?.lowercase() in hosts

    /** What Private DNS should go back to. A missing mode means Android's own default, automatic. */
    fun restored(saved: PrivateDns) = saved.copy(mode = saved.mode ?: "opportunistic")
}
