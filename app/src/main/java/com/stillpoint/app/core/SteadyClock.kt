package com.stillpoint.app.core

/** The right [time] when the phone had been on for [elapsed], both in milliseconds. */
data class ClockState(
    val time: Long,
    val elapsed: Long,
    /** Which start of the phone [elapsed] counts from. */
    val boot: Int,
    /** Whether this phone has ever had a time from the network, so that it's worth waiting for one. */
    val hasNetworkTime: Boolean = false,
)

/**
 * Works out the time without trusting the phone's clock, which anyone can set forward to end a wait or
 * start a new day. Time from the network is best. Without it, time goes on from what was last known.
 */
object SteadyClock {
    /**
     * [phone] is what the phone's clock says, [network] the network's time if known, and [automatic]
     * whether the phone sets its own clock.
     */
    fun next(
        last: ClockState?,
        phone: Long,
        elapsed: Long,
        boot: Int,
        network: Long?,
        automatic: Boolean,
    ): ClockState {
        val hasNetworkTime = network != null || last?.hasNetworkTime == true
        val time = when {
            network != null -> network
            last == null -> phone
            // Before Android 13 an app can't ask for the network's time, and some phones never have one.
            !hasNetworkTime && automatic -> phone
            last.boot == boot -> last.time + (elapsed - last.elapsed)
            !hasNetworkTime -> maxOf(phone, last.time)
            // Just restarted. Nobody can say how long it was off until the network does.
            else -> last.time + elapsed
        }
        return ClockState(time, elapsed, boot, hasNetworkTime)
    }
}
