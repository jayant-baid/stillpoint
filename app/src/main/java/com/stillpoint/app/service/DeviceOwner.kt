package com.stillpoint.app.service

import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.os.UserManager
import android.util.Log
import com.stillpoint.app.core.AdultFilter
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Android calls this only after Stillpoint is made the Device Owner over USB, once (see README). It
 * does nothing itself: [DeviceOwner] uses it as the name Android knows the owner by.
 */
class OwnerReceiver : DeviceAdminReceiver()

/**
 * What a Device Owner adds to the adult site block, without a VPN: Private DNS is set and locked in
 * Android's settings, other VPN apps can't be set up to get around it, browsers that read Chrome's
 * policies can't look sites up themselves, and other browsers are hidden. The date and time are locked
 * too, so the 48-hour wait to switch off can't be skipped by moving the clock. While Stillpoint is the
 * owner, it also can't be uninstalled. Everything is taken back when the block switches off.
 */
object DeviceOwner {
    private const val TAG = "DeviceOwner"
    private const val CHECK_MS = 30_000L
    private const val DNS_RETRY_MS = 60_000L
    private const val PREFS = "device_owner"
    private const val KEY_HIDDEN = "hidden_browsers"
    /** Open web links but aren't browsers, and hiding them would break the phone. */
    private val NOT_BROWSERS = setOf("com.google.android.googlequicksearchbox", "com.android.settings")

    /** Setting Private DNS waits for the network, so it never runs on the main thread. */
    private val worker = Executors.newSingleThreadExecutor()
    private val settingDns = AtomicBoolean(false)
    private var lastCheck = Long.MIN_VALUE / 2
    private var lastWanted: Boolean? = null
    private var lastDnsTry = Long.MIN_VALUE / 2

    private fun admin(context: Context) = ComponentName(context, OwnerReceiver::class.java)

    private fun dpm(context: Context) = context.getSystemService(DevicePolicyManager::class.java)

    fun isOwner(context: Context): Boolean = dpm(context).isDeviceOwnerApp(context.packageName)

    /** The adb command that makes this build the owner. */
    fun setupCommand(context: Context) =
        "adb shell dpm set-device-owner ${context.packageName}/${OwnerReceiver::class.java.name}"

    /**
     * Makes the locks match [on]. Cheap to call every second: it acts at once on a change, and
     * otherwise rechecks every [CHECK_MS] to catch a newly installed browser.
     */
    fun sync(context: Context, on: Boolean) {
        val now = SystemClock.elapsedRealtime()
        if (on == lastWanted && now - lastCheck < CHECK_MS) return
        lastWanted = on
        lastCheck = now
        if (!isOwner(context)) return
        try {
            restrict(context, UserManager.DISALLOW_CONFIG_VPN, on)
            restrict(context, UserManager.DISALLOW_CONFIG_DATE_TIME, on)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                restrict(context, UserManager.DISALLOW_CONFIG_PRIVATE_DNS, on)
            }
            browsers(context, on)
            hideOtherBrowsers(context, on)
        } catch (e: SecurityException) {
            Log.w(TAG, "Android refused a lock", e)
        }
    }

    /**
     * Sets the filter as Private DNS when Stillpoint can't write the setting itself. Android checks
     * the server first, so it fails on a network that blocks Private DNS and is tried again later.
     */
    fun setFilterDns(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || !isOwner(context)) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastDnsTry < DNS_RETRY_MS || !settingDns.compareAndSet(false, true)) return
        lastDnsTry = now
        val app = context.applicationContext
        worker.execute {
            try {
                val result = dpm(app).setGlobalPrivateDnsModeSpecifiedHost(admin(app), AdultFilter.HOST)
                if (result != DevicePolicyManager.PRIVATE_DNS_SET_NO_ERROR) {
                    Log.w(TAG, "Android didn't accept the filter yet: $result")
                }
            } catch (e: RuntimeException) {
                Log.w(TAG, "Could not set Private DNS", e)
            } finally {
                settingDns.set(false)
            }
        }
    }

    /** Puts Private DNS back to automatic when Stillpoint can't write the setting itself. */
    fun setAutomaticDns(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || !isOwner(context)) return
        try {
            dpm(context).setGlobalPrivateDnsModeOpportunistic(admin(context))
        } catch (e: RuntimeException) {
            Log.w(TAG, "Could not put Private DNS back", e)
        }
    }

    /**
     * Takes every lock away and gives up being the owner, so Stillpoint can be uninstalled again.
     * Only offered while the block is off.
     */
    @Suppress("DEPRECATION") // Still the only way for an owner to step down by itself.
    fun release(context: Context) {
        if (!isOwner(context)) return
        lastWanted = null
        sync(context, false)
        try {
            dpm(context).clearDeviceOwnerApp(context.packageName)
        } catch (e: SecurityException) {
            Log.w(TAG, "Could not stop being the owner", e)
        }
    }

    private fun restrict(context: Context, restriction: String, on: Boolean) {
        val has = dpm(context).getUserRestrictions(admin(context)).getBoolean(restriction, false)
        if (has == on) return
        if (on) {
            dpm(context).addUserRestriction(admin(context), restriction)
        } else {
            dpm(context).clearUserRestriction(admin(context), restriction)
        }
    }

    private fun browsers(context: Context, on: Boolean) {
        val wanted = if (on) policyBundle() else Bundle()
        AdultFilter.policyBrowsers.filter { isInstalled(context, it) }.forEach { pkg ->
            val current = dpm(context).getApplicationRestrictions(admin(context), pkg)
            if (sameValues(current, wanted)) return@forEach
            dpm(context).setApplicationRestrictions(admin(context), pkg, wanted)
        }
    }

    /**
     * Hides browsers that don't read Chrome's policies, such as Firefox, since they could use a DNS
     * service of their own. Hidden isn't uninstalled: their data stays, and they come back when the
     * block switches off. The list is remembered, so a hidden browser is never forgotten.
     */
    private fun hideOtherBrowsers(context: Context, on: Boolean) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val hidden = prefs.getStringSet(KEY_HIDDEN, emptySet()).orEmpty()
        if (on) {
            val found = otherBrowsers(context) - hidden
            if (found.isEmpty()) return
            val newlyHidden = found.filter { dpm(context).setApplicationHidden(admin(context), it, true) }
            Log.i(TAG, "Hid browsers: $newlyHidden")
            prefs.edit().putStringSet(KEY_HIDDEN, hidden + newlyHidden).apply()
        } else if (hidden.isNotEmpty()) {
            hidden.forEach { dpm(context).setApplicationHidden(admin(context), it, false) }
            prefs.edit().remove(KEY_HIDDEN).apply()
        }
    }

    /** Apps that open any web link, the way only a browser does, minus those that obey the policies. */
    private fun otherBrowsers(context: Context): Set<String> {
        val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")).addCategory(Intent.CATEGORY_BROWSABLE)
        return context.packageManager
            .queryIntentActivities(web, PackageManager.MATCH_ALL or PackageManager.GET_RESOLVED_FILTER)
            // An app for particular sites names them in its filter. A browser names none.
            .filter { it.filter != null && it.filter.countDataAuthorities() == 0 }
            .map { it.activityInfo.packageName }
            .toSet() - AdultFilter.policyBrowsers - NOT_BROWSERS - context.packageName
    }

    private fun policyBundle() = Bundle().apply {
        AdultFilter.browserPolicies.forEach { (key, value) ->
            when (value) {
                is Boolean -> putBoolean(key, value)
                is String -> putString(key, value)
                else -> error("Unsupported policy value for $key")
            }
        }
    }

    @Suppress("DEPRECATION") // Bundle.get is fine for comparing plain values.
    private fun sameValues(a: Bundle, b: Bundle): Boolean =
        a.keySet() == b.keySet() && a.keySet().all { a.get(it) == b.get(it) }

    private fun isInstalled(context: Context, pkg: String): Boolean = try {
        context.packageManager.getApplicationInfo(pkg, 0)
        true
    } catch (e: PackageManager.NameNotFoundException) {
        false
    }
}
