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
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.stillpoint.app.core.AdultFilter
import com.stillpoint.app.core.withAdultBlockReady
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
 * Switches Stillpoint's accessibility access, and nobody else's, the way Android's settings do. Needs
 * the permission only a computer can give. The person has to have switched it on themselves first.
 */
fun setSiteAccess(context: Context, on: Boolean) {
    if (!canWriteSettings(context) || hasSiteAccess(context) == on) return
    val own = ComponentName(context, SiteBlockService::class.java)
    val others = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        .orEmpty()
        .split(':')
        .filter { it.isNotEmpty() && ComponentName.unflattenFromString(it) != own }
    val services = if (on) others + own.flattenToString() else others
    try {
        Settings.Secure.putString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            services.joinToString(":"),
        )
        if (on) Settings.Secure.putInt(context.contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
    } catch (e: SecurityException) {
        Log.w("SiteBlockService", "Could not switch accessibility access", e)
    }
}

/**
 * Closes adult sites. Android tells it only about the browsers named in its settings file, and it reads
 * only their address bar: never the page, what's being typed, or what is in any other app. To find a
 * browser in a floating window it sees which app each window belongs to. Nothing it reads is saved.
 */
class SiteBlockService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private var closing = false

    override fun onServiceConnected() {
        Store.init(this)
        Store.updateConfig { it.withAdultBlockReady() }
        running = this
        StillpointService.start(this)
        lookAround(LOOKS)
    }

    /** The page that was open already sends no event, so it's looked at a few times while it loads. */
    private fun lookAround(times: Int) {
        if (times == 0 || running != this) return
        if (!closing && Store.config.value.blockAdultSites) {
            browserWindows().firstOrNull { it.isOnAdultSite() }?.let(::close)
        }
        handler.postDelayed({ lookAround(times - 1) }, LOOK_MS)
    }

    override fun onUnbind(intent: Intent?): Boolean {
        running = null
        return super.onUnbind(intent)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (closing || !Store.config.value.blockAdultSites) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg !in AdultFilter.readableBrowsers) return
        browserWindows().firstOrNull { it.pkg == pkg && it.isOnAdultSite() }?.let(::close)
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    /** A window of the browser [pkg]. Back goes to it only if it [hasFocus]. */
    private class BrowserWindow(val pkg: String, val root: AccessibilityNodeInfo, val hasFocus: Boolean)

    /**
     * Every browser on screen. One in a floating window or a split screen isn't always the active window,
     * so they're all looked for. Of any other app's window, only the name of the app is read.
     */
    private fun browserWindows(): List<BrowserWindow> = windows
        .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
        .mapNotNull { window ->
            val root = window.root ?: return@mapNotNull null
            val pkg = root.packageName?.toString()
            if (pkg in AdultFilter.readableBrowsers) BrowserWindow(pkg!!, root, window.isFocused) else null
        }

    private fun BrowserWindow.isOnAdultSite(): Boolean =
        ADDRESS_BARS.any { id ->
            root.findAccessibilityNodeInfosByViewId("$pkg:id/$id").any { bar ->
                // While it's focused someone is typing, and the browser may be suggesting the rest.
                !bar.isFocused && AdultFilter.isBlocked(bar.text?.toString().orEmpty())
            }
        }

    /**
     * Goes back first, so the browser isn't still on the site when it's next opened. The stop page
     * comes after, since Back would otherwise go to it.
     */
    private fun close(window: BrowserWindow) {
        val pkg = window.pkg
        closing = true
        // In a floating window that isn't being used, Back would go to the app behind instead.
        if (window.hasFocus) performGlobalAction(GLOBAL_ACTION_BACK)
        handler.postDelayed({
            // Some sites catch Back. A new tab leaves them.
            if (browserWindows().any { it.pkg == pkg && it.isOnAdultSite() }) openSafePage(pkg)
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

    companion object {
        private var running: SiteBlockService? = null

        /** Whether Android has really started it, which takes a moment after access is switched on. */
        val isRunning: Boolean get() = running != null

        /**
         * Gives the access up, exactly as switching it off in Android's settings does. Some banking apps
         * don't open beside it. Only the person can switch it on again.
         */
        fun turnOff() {
            running?.disableSelf()
        }

        private const val TAG = "SiteBlockService"
        private const val BACK_MS = 400L
        private const val LOOKS = 12
        private const val LOOK_MS = 250L
        private const val SAFE_PAGE = "https://www.google.com"

        /** What browsers call their address bar. The first is Chromium's, the second JioSphere's own. */
        private val ADDRESS_BARS = listOf("url_bar", "jio_display_url")
    }
}
