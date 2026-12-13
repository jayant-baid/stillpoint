package com.stillpoint.app.service

import android.content.Context
import android.os.Build
import android.provider.Settings
import android.util.Log
import com.stillpoint.app.core.AdultFilter
import com.stillpoint.app.core.PrivateDns

/**
 * Blocks adult sites with Android's own Private DNS, pointed at a family filter. No VPN.
 * The person's own setting is saved first and put back when blocking is switched off. If Stillpoint is
 * the Device Owner, [DeviceOwner] also locks the setting and closes the browser loophole. Call from
 * the main thread only.
 */
object AdultFilterController {
    private const val TAG = "AdultFilter"
    private const val MODE = "private_dns_mode"
    private const val HOST = "private_dns_specifier"
    private const val KEY_ACTIVE = "active"
    private const val KEY_SAVED_MODE = "saved_mode"
    private const val KEY_SAVED_HOST = "saved_host"

    /** Private DNS arrived in Android 9. */
    val isSupported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P

    /** Whether Stillpoint can change Private DNS at all: with the adb permission, or as Device Owner. */
    fun canApply(context: Context): Boolean =
        isSupported && (GrayscaleController.isPermitted(context) || DeviceOwner.isOwner(context))

    /**
     * Makes the phone match [on], with the [strict] filter or the standard one. Also undoes a change
     * made in Android's settings meanwhile.
     */
    fun sync(context: Context, on: Boolean, strict: Boolean) {
        DeviceOwner.sync(context, on)
        if (!canApply(context)) return
        val canWrite = GrayscaleController.isPermitted(context)
        val prefs = context.getSharedPreferences("adult_filter", Context.MODE_PRIVATE)
        val active = prefs.getBoolean(KEY_ACTIVE, false)
        try {
            if (on) {
                val current = read(context)
                if (!active) {
                    prefs.edit()
                        .putString(KEY_SAVED_MODE, current.mode)
                        .putString(KEY_SAVED_HOST, current.host)
                        .putBoolean(KEY_ACTIVE, true)
                        .apply()
                }
                if (AdultFilter.isOn(current, strict)) return
                // Writing the setting is instant. Android's owner route checks the server first, so
                // it's the fallback for when the adb permission isn't there.
                if (canWrite) write(context, AdultFilter.dns(strict)) else DeviceOwner.setFilterDns(context, strict)
            } else if (active) {
                val saved = PrivateDns(
                    prefs.getString(KEY_SAVED_MODE, null),
                    prefs.getString(KEY_SAVED_HOST, null),
                )
                if (canWrite) write(context, AdultFilter.restored(saved)) else DeviceOwner.setAutomaticDns(context)
                prefs.edit().clear().apply()
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "Could not change Private DNS", e)
        }
    }

    /** Whether the phone is really using the filter, whatever the switch says. */
    fun isApplied(context: Context, strict: Boolean): Boolean = try {
        isSupported && AdultFilter.isOn(read(context), strict)
    } catch (e: SecurityException) {
        Log.w(TAG, "Could not read Private DNS", e)
        false
    }

    private fun read(context: Context) = PrivateDns(
        Settings.Global.getString(context.contentResolver, MODE),
        Settings.Global.getString(context.contentResolver, HOST),
    )

    private fun write(context: Context, dns: PrivateDns) {
        // The host goes first, so the strict mode never points at the wrong one.
        if (dns.host != null) Settings.Global.putString(context.contentResolver, HOST, dns.host)
        Settings.Global.putString(context.contentResolver, MODE, dns.mode)
    }
}
