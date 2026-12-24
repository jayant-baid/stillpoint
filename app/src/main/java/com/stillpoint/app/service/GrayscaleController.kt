package com.stillpoint.app.service

import android.Manifest
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings

/** Whether Stillpoint may write Android's secure settings, which only a computer can allow. */
fun canWriteSettings(context: Context): Boolean =
    context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

/** Takes the colour away and gives it back, in whichever way this phone allows. */
class GrayscaleController(context: Context) {
    private val appContext = context.applicationContext
    private val filter = ColourFilter(appContext)
    private val mode = if (hasModes) GrayscaleMode(appContext) else null

    fun set(gray: Boolean) {
        // The filter is instant, so it's used wherever it was allowed.
        val useFilter = canWriteSettings(appContext)
        filter.set(gray && useFilter)
        if (hasModes) mode?.set(gray && !useFilter)
    }

    companion object {
        /** From Android 15, grayscale needs no computer. */
        val hasModes = Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM

        fun isPermitted(context: Context): Boolean =
            canWriteSettings(context) || (hasModes && GrayscaleMode.isAllowed(context))

        /** Opens the page where Do Not Disturb access is switched on, or the mode if that was switched off. */
        fun openAccessSettings(context: Context) {
            val allowed = context.getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted
            val pages = if (allowed && hasModes) {
                listOf(Intent(Settings.ACTION_AUTOMATIC_ZEN_RULE_SETTINGS), Intent(Settings.ACTION_ZEN_MODE_PRIORITY_SETTINGS))
            } else {
                // The first goes straight to Stillpoint's own switch. Not every phone has it.
                listOf(
                    Intent(ACCESS_DETAILS, Uri.parse("package:${context.packageName}")),
                    Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS),
                )
            }
            for (page in pages) {
                try {
                    context.startActivity(page)
                    return
                } catch (_: ActivityNotFoundException) {
                    continue
                }
            }
        }

        private const val ACCESS_DETAILS = "android.settings.NOTIFICATION_POLICY_ACCESS_DETAIL_SETTINGS"
    }
}
