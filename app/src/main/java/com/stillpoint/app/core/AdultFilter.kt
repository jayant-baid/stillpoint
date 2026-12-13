package com.stillpoint.app.core

/** Android's Private DNS setting. Either part can be missing on a phone where it was never changed. */
data class PrivateDns(val mode: String?, val host: String?)

object AdultFilter {
    /** How long switching the block off takes. Long enough for any urge to pass. */
    const val OFF_DELAY_MS = 48 * 60 * 60 * 1_000L

    /** Cloudflare for Families, which refuses to look up adult and malware sites. */
    const val HOST = "family.cloudflare-dns.com"

    /**
     * CleanBrowsing's family filter. It also refuses the secure DNS services browsers use to skip
     * Private DNS, so a browser's own secure DNS can't get around it. It puts YouTube in Restricted
     * Mode and blocks Reddit and VPN sites too.
     */
    const val STRICT_HOST = "family-filter-dns.cleanbrowsing.org"

    /** The filter's host for the chosen level. */
    fun host(strict: Boolean) = if (strict) STRICT_HOST else HOST

    /** "hostname" is the strict mode: Android won't fall back to an unfiltered DNS server. */
    fun dns(strict: Boolean) = PrivateDns(mode = "hostname", host = host(strict))

    val DNS = dns(strict = false)

    /** What Private DNS should go back to. A missing mode means Android's own default, automatic. */
    fun restored(saved: PrivateDns) = saved.copy(mode = saved.mode ?: "opportunistic")

    fun isOn(current: PrivateDns, strict: Boolean = false): Boolean =
        current.mode == DNS.mode && current.host.equals(host(strict), ignoreCase = true)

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

/** Switches to the strict filter. Free at any time. */
fun Config.withStrictFilterOn(): Config = if (strictFilter) this else copy(strictFilter = true)

/** Back to the standard filter. While adult sites are blocked, only after the puzzle. */
fun Config.withStrictFilterOff(solvedPuzzle: Boolean = false): Config =
    if (!strictFilter || (blockAdultSites && !solvedPuzzle)) this else copy(strictFilter = false)

/** Keeps the block on. Free at any time. */
fun Config.withAdultOffCancelled(): Config = if (adultOffAt == 0L) this else copy(adultOffAt = 0L)

/** Switches the block off once its time has come, or returns the same config. */
fun Config.withAdultOffDue(now: Long): Config =
    if (blockAdultSites && adultOffAt != 0L && now >= adultOffAt) {
        copy(blockAdultSites = false, adultOffAt = 0L)
    } else {
        this
    }
