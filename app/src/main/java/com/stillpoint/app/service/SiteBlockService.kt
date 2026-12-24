package com.stillpoint.app.service

import android.accessibilityservice.AccessibilityService
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import com.stillpoint.app.core.AdultFilter
import com.stillpoint.app.data.Store

/** Whether the person has switched Stillpoint on in Android's accessibility settings. */
fun hasSiteAccess(context: Context): Boolean {
    val wanted = ComponentName(context, SiteBlockService::class.java)
    return Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        .orEmpty()
        .split(':')
        .any { ComponentName.unflattenFromString(it) == wanted }
}

/**
 * Closes adult sites. Android tells it only about the browsers named in its settings file, and it reads
 * only their address bar: never the page, what's being typed, or any other app. Nothing it reads is
 * saved.
 */
class SiteBlockService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private var closing = false

    override fun onServiceConnected() {
        Store.init(this)
        StillpointService.start(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (closing || !Store.config.value.blockAdultSites) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg in AdultFilter.readableBrowsers && isOnAdultSite(pkg)) close(pkg)
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun isOnAdultSite(pkg: String): Boolean {
        val root = rootInActiveWindow ?: return false
        if (root.packageName?.toString() != pkg) return false
        return ADDRESS_BARS.any { id ->
            root.findAccessibilityNodeInfosByViewId("$pkg:id/$id").any { bar ->
                // While it's focused someone is typing, and the browser may be suggesting the rest.
                !bar.isFocused && AdultFilter.isBlocked(bar.text?.toString().orEmpty())
            }
        }
    }

    /**
     * Goes back first, so the browser isn't still on the site when it's next opened. The stop page
     * comes after, since Back would otherwise go to it.
     */
    private fun close(pkg: String) {
        closing = true
        performGlobalAction(GLOBAL_ACTION_BACK)
        handler.postDelayed({
            // Some sites catch Back. A new tab leaves them.
            if (isOnAdultSite(pkg)) openSafePage(pkg)
            BlockGate.closedSite.value = BlockGate.ClosedSite(pkg, SystemClock.elapsedRealtime())
            closing = false
        }, BACK_MS)
    }

    private fun openSafePage(pkg: String) {
        try {
            startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(SAFE_PAGE)).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "Could not leave the site", e)
        }
    }

    private companion object {
        const val TAG = "SiteBlockService"
        const val BACK_MS = 400L
        const val SAFE_PAGE = "https://www.google.com"

        /** What browsers call their address bar. The first is Chromium's, the second JioSphere's own. */
        val ADDRESS_BARS = listOf("url_bar", "jio_display_url")
    }
}
