package com.stillpoint.app.service

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.stillpoint.app.core.BlockReason
import com.stillpoint.app.core.formatMinutes
import com.stillpoint.app.ui.InkButton
import com.stillpoint.app.ui.Muted
import com.stillpoint.app.ui.PageGutter
import com.stillpoint.app.ui.StillpointTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * The full-screen stop page. It is an ordinary activity rather than a window drawn over other
 * apps, so the notification shade still opens on top of it.
 */
class BlockActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        onBackPressedDispatcher.addCallback(this) { goHome() }
        // Not done in Compose, which stops updating while this screen is hidden and so would leave it
        // open after the person goes home.
        lifecycleScope.launch {
            BlockGate.current.first { it == null }
            finish()
        }
        setContent {
            StillpointTheme {
                val info by BlockGate.current.collectAsState()
                info?.let { StopPage(it, onLeave = ::goHome) }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        BlockGate.screenShowing = true
    }

    override fun onStop() {
        BlockGate.screenShowing = false
        super.onStop()
    }

    /** The service sees the home screen open, clears the gate, and that closes this screen. */
    private fun goHome() {
        openHomeScreen(this)
    }
}

@Composable
internal fun StopPage(info: BlockGate.Info, onLeave: () -> Unit) {
    val (minutes, detail) = when (val reason = info.reason) {
        is BlockReason.AppLimit -> reason.minutes to "That was its daily limit."
        is BlockReason.GroupLimit ->
            reason.minutes to "That was the shared limit for ${reason.groupName}."
    }
    Column(
        Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .padding(start = PageGutter, end = PageGutter, top = 32.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.Bottom,
    ) {
        Text(
            formatMinutes(minutes),
            style = MaterialTheme.typography.displayLarge,
            color = MaterialTheme.colorScheme.error,
        )
        Text(
            "${info.appLabel} is done for now",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(top = 12.dp),
        )
        Muted(
            "$detail It opens again at ${info.resetLabel}.",
            Modifier.padding(top = 8.dp, bottom = 32.dp),
        )
        InkButton("Go to home screen", onLeave)
    }
}
