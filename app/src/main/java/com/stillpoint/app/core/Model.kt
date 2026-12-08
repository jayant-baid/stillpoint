package com.stillpoint.app.core

/** One limit shared by every app in the group: time in any of them counts against the same total. */
data class LimitGroup(
    val id: String,
    val name: String,
    val minutes: Int,
    val packages: Set<String>,
)

data class Config(
    /** Package name to daily limit in minutes. */
    val appLimits: Map<String, Int> = emptyMap(),
    val groups: List<LimitGroup> = emptyList(),
    /** Apps that show in grayscale while they are in the foreground. */
    val grayscaleApps: Set<String> = emptySet(),
    /** Grayscale apps showing in colour for now: package name to when that ends, in epoch milliseconds. */
    val grayscalePauses: Map<String, Long> = emptyMap(),
    /** Master switch, so grayscale can be paused without losing the list. */
    val grayscaleEnabled: Boolean = true,
    /**
     * When on, limits can only get stricter, and one that has run out can't change at all until
     * limits reset.
     */
    val lockExhausted: Boolean = false,
    /** When all limits reset, in minutes after midnight. 360 means 6:00 AM. */
    val resetMinute: Int = 0,
    /** Whether adult websites are blocked across the phone. */
    val blockAdultSites: Boolean = false,
    /** Whether browsers are also kept from skipping that block. It needs Android's OK for a VPN. */
    val dnsGuard: Boolean = false,
    /** The NextDNS profile that looks sites up, for its ad blocking. Empty for none. */
    val nextDnsId: String = "",
)

/** Why an app is blocked. */
sealed interface BlockReason {
    data class AppLimit(val minutes: Int) : BlockReason
    data class GroupLimit(val groupName: String, val minutes: Int) : BlockReason
    /** A browser tried to open a site the family filter refuses. */
    data class AdultSite(val host: String) : BlockReason
    /** A browser tried to use a DNS service that skips the adult site filter. */
    data object FilterSkipped : BlockReason
    /** The browser guard should be on, but was switched off outside Stillpoint. */
    data object GuardOff : BlockReason
}

data class Decision(
    val block: BlockReason?,
    val grayscale: Boolean,
)
