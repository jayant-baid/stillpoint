package com.stillpoint.app.service

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Gravity
import android.view.WindowManager
import android.view.accessibility.AccessibilityManager
import android.widget.FrameLayout
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.stillpoint.app.R
import com.stillpoint.app.core.LimitWarning
import com.stillpoint.app.ui.StillpointTheme
import com.stillpoint.app.ui.WarningNote

/**
 * Says at the top of the screen that a limit is about to run out. Drawn by Stillpoint, because many people
 * switch off the banners of notifications, and then a notification would go unseen. It needs only the
 * access the stop page has already. The app underneath goes on, and can be used around it.
 */
internal class WarningOverlay(private val context: Context) {
    private val windowManager = context.getSystemService(WindowManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private var view: FrameLayout? = null
    private var owner: OverlayOwner? = null

    /** Shows [warning], and whether that worked. */
    fun show(warning: LimitWarning, appLabel: String, resetLabel: String): Boolean {
        hide()
        val minutes = warning.minutesLeft
        val title = context.resources.getQuantityString(R.plurals.warning_title, minutes, minutes, warning.name ?: appLabel)
        val newOwner = OverlayOwner()
        val newView = FrameLayout(context)
        newView.setViewTreeLifecycleOwner(newOwner)
        newView.setViewTreeSavedStateRegistryOwner(newOwner)
        newView.addView(
            ComposeView(context).apply {
                setContent {
                    StillpointTheme(seeThrough = true) {
                        WarningNote(title, context.getString(R.string.warning_text, resetLabel), ::hide)
                    }
                }
            },
        )
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            windowAnimations = android.R.style.Animation_Toast
        }
        try {
            windowManager.addView(newView, params)
        } catch (e: WindowManager.BadTokenException) {
            // Display over other apps was switched off a moment ago.
            Log.w(TAG, "Could not show the warning", e)
            return false
        }
        newOwner.start()
        view = newView
        owner = newOwner
        handler.postDelayed(::hide, showMs())
        return true
    }

    fun hide() {
        handler.removeCallbacksAndMessages(null)
        view?.let { windowManager.removeView(it) }
        owner?.stop()
        view = null
        owner = null
    }

    /** Longer for those who asked Android for more time to read. */
    private fun showMs(): Long {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return SHOW_MS.toLong()
        return context.getSystemService(AccessibilityManager::class.java)
            .getRecommendedTimeoutMillis(SHOW_MS, AccessibilityManager.FLAG_CONTENT_TEXT).toLong()
    }

    private companion object {
        const val TAG = "WarningOverlay"
        const val SHOW_MS = 8_000
    }
}
