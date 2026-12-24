package com.stillpoint.app.service

import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.UserManager
import android.util.Log

/** The name Android knows the owner by. Kept only so [OldDeviceOwner] can step down. */
class OwnerReceiver : DeviceAdminReceiver()

/**
 * Versions before 0.13 could be made Device Owner to block adult sites. Without this, a phone set up
 * that way would keep its browsers hidden and couldn't uninstall Stillpoint. It takes every lock
 * back and gives up being the owner, and does nothing on any other phone.
 */
object OldDeviceOwner {
    private const val TAG = "OldDeviceOwner"
    private const val PREFS = "device_owner"
    private const val KEY_HIDDEN = "hidden_browsers"

    /** Browsers that were given a list of sites to refuse. */
    private val policyBrowsers = listOf(
        "com.android.chrome",
        "com.chrome.beta",
        "com.chrome.dev",
        "com.chrome.canary",
        "com.microsoft.emmx",
        "com.brave.browser",
    )

    private fun admin(context: Context) = ComponentName(context, OwnerReceiver::class.java)

    private fun dpm(context: Context) = context.getSystemService(DevicePolicyManager::class.java)

    private fun isOwner(context: Context): Boolean = dpm(context).isDeviceOwnerApp(context.packageName)

    /** Steps down only once everything else is undone, since only the owner can undo it. */
    @Suppress("DEPRECATION") // Still the only way for an owner to step down by itself.
    fun release(context: Context) {
        if (!isOwner(context)) return
        val dpm = dpm(context)
        val admin = admin(context)
        try {
            dpm.clearUserRestriction(admin, UserManager.DISALLOW_CONFIG_DATE_TIME)
            dpm.clearUserRestriction(admin, UserManager.DISALLOW_CONFIG_VPN)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                dpm.clearUserRestriction(admin, UserManager.DISALLOW_CONFIG_PRIVATE_DNS)
            }
            PrivateDnsCleanup.run(context)
            policyBrowsers.filter { isInstalled(context, it) }
                .forEach { dpm.setApplicationRestrictions(admin, it, Bundle()) }
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            prefs.getStringSet(KEY_HIDDEN, emptySet()).orEmpty()
                .forEach { dpm.setApplicationHidden(admin, it, false) }
            prefs.edit().clear().apply()
            dpm.clearDeviceOwnerApp(context.packageName)
        } catch (e: SecurityException) {
            Log.w(TAG, "Could not stop being the owner", e)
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

    private fun isInstalled(context: Context, pkg: String): Boolean = try {
        context.packageManager.getApplicationInfo(pkg, 0)
        true
    } catch (e: PackageManager.NameNotFoundException) {
        false
    }
}
