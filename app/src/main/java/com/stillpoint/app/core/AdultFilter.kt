package com.stillpoint.app.core

/** Android's Private DNS setting. Either part can be missing on a phone where it was never changed. */
data class PrivateDns(val mode: String?, val host: String?)

object AdultFilter {
    /** How long switching the block off takes. Long enough for any urge to pass. */
    const val OFF_DELAY_MS = 48 * 60 * 60 * 1_000L

    /** Cloudflare for Families, which refuses to look up adult and malware sites. */
    const val HOST = "family.cloudflare-dns.com"

    /** "hostname" is the strict mode: Android won't fall back to an unfiltered DNS server. */
    val DNS = PrivateDns(mode = "hostname", host = HOST)

    /** What Private DNS should go back to. A missing mode means Android's own default, automatic. */
    fun restored(saved: PrivateDns) = saved.copy(mode = saved.mode ?: "opportunistic")

    fun isOn(current: PrivateDns): Boolean =
        current.mode == DNS.mode && current.host.equals(HOST, ignoreCase = true)

    /**
     * Browsers that read Chrome's enterprise policies. Only a Device Owner can give them these, and
     * a browser not listed here can still use a DNS service of its own.
     */
    val policyBrowsers = setOf(
        "com.android.chrome",
        "com.chrome.beta",
        "com.chrome.dev",
        "com.chrome.canary",
        "com.microsoft.emmx",
        "com.brave.browser",
    )

    /**
     * Stops a browser looking sites up itself, which would skip Private DNS and so the filter, and
     * keeps Google search results safe. The names and values are Chrome's own policy names.
     */
    val browserPolicies: Map<String, Any> = mapOf(
        "DnsOverHttpsMode" to "off",
        "ForceGoogleSafeSearch" to true,
    )
}

/** Asks for the block to switch off once the delay has passed. */
fun Config.withAdultOffRequested(now: Long): Config =
    if (blockAdultSites && adultOffAt == 0L) copy(adultOffAt = now + AdultFilter.OFF_DELAY_MS) else this

/** Keeps the block on. Free at any time. */
fun Config.withAdultOffCancelled(): Config = if (adultOffAt == 0L) this else copy(adultOffAt = 0L)

/** Switches the block off once its time has come, or returns the same config. */
fun Config.withAdultOffDue(now: Long): Config =
    if (blockAdultSites && adultOffAt != 0L && now >= adultOffAt) {
        copy(blockAdultSites = false, adultOffAt = 0L)
    } else {
        this
    }
