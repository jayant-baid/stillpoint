package com.stillpoint.app.service

import android.content.Context
import android.os.Build
import android.provider.Settings
import android.util.Log
import com.stillpoint.app.core.AdultFilter
import com.stillpoint.app.core.Dns
import com.stillpoint.app.core.PrivateDns

/**
 * Keeps Android's Private DNS from undermining the adult site block. While the VPN is filtering, strict
 * Private DNS is switched to automatic, or lookups would go around it. While the VPN is off, Private DNS
 * points at the family filter instead, so sites stay blocked. The person's own setting is saved first
 * and put back when blocking is switched off. Call from the main thread only.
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

    /** Makes the phone match [on]. Also undoes a change made in Android's settings meanwhile. */
    fun sync(context: Context, on: Boolean) {
        if (!isSupported || !GrayscaleController.isPermitted(context)) return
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
                if (DnsGuardState.running) {
                    if (AdultFilter.wouldSkipVpn(current)) write(context, AdultFilter.automatic)
                } else if (!AdultFilter.isOn(current)) {
                    write(context, AdultFilter.DNS)
                }
            } else if (active) {
                val saved = PrivateDns(
                    prefs.getString(KEY_SAVED_MODE, null),
                    prefs.getString(KEY_SAVED_HOST, null),
                )
                write(context, AdultFilter.restored(saved))
                prefs.edit().clear().apply()
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "Could not change Private DNS", e)
        }
    }

    /** Whether the phone is really using the filter, whatever the switch says. */
    fun isApplied(context: Context): Boolean = try {
        val current = read(context)
        isSupported && if (DnsGuardState.running) !AdultFilter.wouldSkipVpn(current) else AdultFilter.isOn(current)
    } catch (e: SecurityException) {
        Log.w(TAG, "Could not read Private DNS", e)
        false
    }

    /** The NextDNS profile the phone used before, to save typing it in. */
    fun suggestedNextDnsId(context: Context): String? = try {
        val saved = context.getSharedPreferences("adult_filter", Context.MODE_PRIVATE).getString(KEY_SAVED_HOST, null)
        (saved ?: read(context).host)?.let(Dns::nextDnsId)
    } catch (e: SecurityException) {
        Log.w(TAG, "Could not read Private DNS", e)
        null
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
