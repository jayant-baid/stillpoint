package com.stillpoint.app.service

import com.stillpoint.app.core.BlockReason
import com.stillpoint.app.data.Store
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * What the stop screen should show. It lives in memory rather than in an Intent, so the screen
 * accepts no outside input and nothing else on the phone can make it appear.
 */
object BlockGate {
    data class Info(
        val pkg: String,
        val appLabel: String,
        val reason: BlockReason,
        val resetLabel: String,
        /** When it appeared, in time since the phone started. */
        val since: Long,
    )

    val current = MutableStateFlow<Info?>(null)

    /** An adult site closed in the browser [pkg], [at] a time since the phone started. */
    data class ClosedSite(val pkg: String, val at: Long)

    /** Set from when a site is closed until the person leaves the stop page. */
    val closedSite = MutableStateFlow<ClosedSite?>(null)

    /** Lets an app that asks first open, for as long as was chosen. */
    fun openFor(minutes: Int) {
        val info = current.value ?: return
        if (info.reason !is BlockReason.Pause) return
        Store.openFor(info.pkg, minutes)
        current.value = null
    }

    /**
     * True while the stop screen is on display. Existing isn't enough: one that has been left behind,
     * under the home screen or another app, isn't stopping anything.
     */
    var screenShowing = false
}
