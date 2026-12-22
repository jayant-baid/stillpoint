package com.stillpoint.app.service

import android.content.Context
import android.provider.Settings
import android.util.Log
import com.stillpoint.app.core.OldDnsFilter
import com.stillpoint.app.core.PrivateDns

/**
 * Puts back the Private DNS setting that versions before 0.12 replaced with a family filter. Runs
 * until it has worked once, and never touches a setting Stillpoint didn't make.
 */
object PrivateDnsCleanup {
    private const val TAG = "PrivateDnsCleanup"
    private const val MODE = "private_dns_mode"
    private const val HOST = "private_dns_specifier"
    private const val KEY_ACTIVE = "active"
    private const val KEY_SAVED_MODE = "saved_mode"
    private const val KEY_SAVED_HOST = "saved_host"

    /** Call after [DeviceOwner.sync], which unlocks the setting if an older version locked it. */
    fun run(context: Context) {
        val prefs = context.getSharedPreferences("adult_filter", Context.MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_ACTIVE, false)) return
        try {
            if (OldDnsFilter.isOurs(read(context))) {
                val saved = PrivateDns(prefs.getString(KEY_SAVED_MODE, null), prefs.getString(KEY_SAVED_HOST, null))
                if (GrayscaleController.isPermitted(context)) {
                    write(context, OldDnsFilter.restored(saved))
                } else {
                    DeviceOwner.setAutomaticDns(context)
                }
                // Android can refuse without saying so. What was saved is kept, to try again later.
                if (OldDnsFilter.isOurs(read(context))) return
            }
            prefs.edit().clear().apply()
        } catch (e: SecurityException) {
            Log.w(TAG, "Could not put Private DNS back", e)
        }
    }

    /** Whether the old filter is still set, because Android didn't let Stillpoint change it back. */
    fun isStuck(context: Context): Boolean = try {
        OldDnsFilter.isOurs(read(context))
    } catch (_: SecurityException) {
        false
    }

    private fun read(context: Context) = PrivateDns(
        Settings.Global.getString(context.contentResolver, MODE),
        Settings.Global.getString(context.contentResolver, HOST),
    )

    private fun write(context: Context, dns: PrivateDns) {
        // The mode goes first, so the phone never points at a half-changed host.
        Settings.Global.putString(context.contentResolver, MODE, dns.mode)
        Settings.Global.putString(context.contentResolver, HOST, dns.host)
    }
}
