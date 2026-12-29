package com.stillpoint.app.service

import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.util.Log
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.stillpoint.app.ui.StillpointTheme

fun openHomeScreen(context: Context) {
    context.startActivity(
        Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_HOME)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )
}

/**
 * The stop page as a window over the blocked app. Some phones, OnePlus among them, won't let a
 * background app open an activity even when Display over other apps is allowed, so [BlockActivity]
 * alone can silently fail to appear. This always appears, and while it is on display the phone lets
 * the activity open too, which pauses whatever was playing underneath. A floating window is drawn above
 * activities, so over one of those this stays.
 */
class StopOverlay(private val context: Context) {
    private val windowManager = context.getSystemService(WindowManager::class.java)
    private var view: View? = null
    private var owner: Owner? = null

    val isShowing: Boolean get() = view != null

    fun show() {
        if (isShowing) return
        val newOwner = Owner()
        val newView = object : FrameLayout(context) {
            // From Android 16 a window hears about Back this way, and no longer as a key.
            override fun onAttachedToWindow() {
                super.onAttachedToWindow()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    findOnBackInvokedDispatcher()?.registerOnBackInvokedCallback(
                        OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                        OnBackInvokedCallback { leave() },
                    )
                }
            }

            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (event.keyCode != KeyEvent.KEYCODE_BACK) return super.dispatchKeyEvent(event)
                if (event.action == KeyEvent.ACTION_UP) leave()
                return true
            }
        }
        newView.setViewTreeLifecycleOwner(newOwner)
        newView.setViewTreeSavedStateRegistryOwner(newOwner)
        newView.addView(
            ComposeView(context).apply {
                setContent {
                    StillpointTheme {
                        val info by BlockGate.current.collectAsState()
                        info?.let { StopPage(it, onLeave = ::leave, onOpen = BlockGate::openFor) }
                    }
                }
            },
        )
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_INSET_DECOR,
            PixelFormat.OPAQUE,
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            params.fitInsetsTypes = 0
            params.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }
        try {
            windowManager.addView(newView, params)
        } catch (e: WindowManager.BadTokenException) {
            // Display over other apps was switched off a moment ago.
            Log.w(TAG, "Could not show the stop page", e)
            return
        }
        newOwner.start()
        view = newView
        owner = newOwner
    }

    fun hide() {
        view?.let { windowManager.removeViewImmediate(it) }
        owner?.stop()
        view = null
        owner = null
    }

    private fun leave() {
        BlockGate.leave()
        // In this order, because being on display is what allows opening the home screen.
        openHomeScreen(context)
        hide()
    }

    /** What Compose needs from an activity, for a window that doesn't have one. */
    private class Owner : SavedStateRegistryOwner {
        private val registry = LifecycleRegistry(this)
        private val savedState = SavedStateRegistryController.create(this).apply { performRestore(null) }
        override val lifecycle: Lifecycle get() = registry
        override val savedStateRegistry get() = savedState.savedStateRegistry

        fun start() {
            registry.currentState = Lifecycle.State.RESUMED
        }

        fun stop() {
            registry.currentState = Lifecycle.State.DESTROYED
        }
    }

    private companion object {
        const val TAG = "StopOverlay"
    }
}
