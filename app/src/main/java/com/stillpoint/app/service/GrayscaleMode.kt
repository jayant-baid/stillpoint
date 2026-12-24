package com.stillpoint.app.service

import android.app.AutomaticZenRule
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Build
import android.service.notification.Condition
import android.service.notification.ZenDeviceEffects
import android.util.Log
import androidx.annotation.RequiresApi
import com.stillpoint.app.MainActivity
import com.stillpoint.app.R

/**
 * Grayscale as one of Android's Modes, which any app may add from Android 15 once the person allows Do
 * Not Disturb access. The mode lets every notification through: all it does is take the colour away.
 * The screen fades over about three seconds. Uninstalling Stillpoint removes the mode.
 */
@RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
internal class GrayscaleMode(private val context: Context) {
    private val manager = context.getSystemService(NotificationManager::class.java)

    private val prefs = context.getSharedPreferences("grayscale", Context.MODE_PRIVATE)

    // Survives a restart of the process, since Android keeps a mode on after Stillpoint's process ends.
    private var active = prefs.getBoolean(KEY_ACTIVE, false)
    private var refused = false

    fun set(gray: Boolean) {
        if (gray == active) return
        try {
            val id = ruleId() ?: if (gray) manager.addAutomaticZenRule(rule()) else null
            if (id != null) {
                val state = if (gray) Condition.STATE_TRUE else Condition.STATE_FALSE
                manager.setAutomaticZenRuleState(id, Condition(CONDITION, "", state))
            }
            active = gray
            prefs.edit().putBoolean(KEY_ACTIVE, gray).apply()
            refused = false
        } catch (e: SecurityException) {
            // Without Do Not Disturb access. What the screen was left as is kept, to try again each second.
            if (!refused) Log.w(TAG, "Could not change the grayscale mode", e)
            refused = true
        }
    }

    /** Only Stillpoint's own modes are listed, and it has just the one. */
    private fun ruleId(): String? = manager.automaticZenRules.keys.firstOrNull()

    private fun rule() = AutomaticZenRule.Builder(context.getString(R.string.grayscale_mode), CONDITION)
        .setType(AutomaticZenRule.TYPE_OTHER)
        .setTriggerDescription(context.getString(R.string.grayscale_mode_trigger))
        .setIconResId(R.drawable.ic_notification)
        .setConfigurationActivity(ComponentName(context, MainActivity::class.java))
        .setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
        .setDeviceEffects(ZenDeviceEffects.Builder().setShouldDisplayGrayscale(true).build())
        .build()

    companion object {
        private const val TAG = "GrayscaleMode"
        private const val KEY_ACTIVE = "mode_active"
        private val CONDITION: Uri = Uri.parse("condition://com.stillpoint.app/grayscale")

        fun isAllowed(context: Context): Boolean {
            val manager = context.getSystemService(NotificationManager::class.java)
            if (!manager.isNotificationPolicyAccessGranted) return false
            // Android's own settings can switch a mode off, and then it can't be started.
            return manager.automaticZenRules.values.all { it.isEnabled }
        }
    }
}
