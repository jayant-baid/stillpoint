package com.stillpoint.app.service

import android.content.Context
import android.content.Intent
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.stillpoint.app.MainActivity
import com.stillpoint.app.core.BlockReason
import com.stillpoint.app.core.formatMinutes
import com.stillpoint.app.ui.InkButton
import com.stillpoint.app.ui.Muted
import com.stillpoint.app.ui.PageGutter
import com.stillpoint.app.ui.StillpointTheme
import com.stillpoint.app.ui.TextAction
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

private fun openStillpoint(context: Context) {
    context.startActivity(
        Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(MainActivity.OPEN_PROTECT, true),
    )
}

@Composable
internal fun StopPage(info: BlockGate.Info, onLeave: () -> Unit) {
    val context = LocalContext.current
    Column(
        Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .padding(start = PageGutter, end = PageGutter, top = 32.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.Bottom,
    ) {
        when (val reason = info.reason) {
            is BlockReason.AppLimit -> LimitMessage(info, reason.minutes, "That was its daily limit.")
            is BlockReason.GroupLimit ->
                LimitMessage(info, reason.minutes, "That was the shared limit for ${reason.groupName}.")
            is BlockReason.AdultSite -> Message(
                "This site is blocked",
                "Your adult site block stopped ${reason.host}. If you didn't mean to go there, an ad on the page may have tried to.",
            )
            BlockReason.FilterSkipped -> Message(
                "${info.appLabel} is skipping your adult site filter",
                "It's set to use a DNS service of its own, so pages won't load. In ${info.appLabel}'s settings, look under Privacy and security for Use secure DNS, and switch it off.",
            )
            BlockReason.GuardOff -> Message(
                "Your adult site block is off",
                "${info.appLabel} opens again when it's back on. Stillpoint has the switch, under Protect.",
            )
        }
        when (info.reason) {
            is BlockReason.AdultSite -> {
                InkButton("Go to home screen", onLeave)
                TextAction("Go back to ${info.appLabel}", {
                    DnsGuardState.goBack()
                    BlockGate.current.value = null
                }, Modifier.align(Alignment.CenterHorizontally))
            }
            BlockReason.FilterSkipped -> {
                InkButton("Go to ${info.appLabel} to fix it", {
                    DnsGuardState.startFixing()
                    BlockGate.current.value = null
                })
                TextAction("Go to home screen", onLeave, Modifier.align(Alignment.CenterHorizontally))
            }
            BlockReason.GuardOff -> {
                InkButton("Open Stillpoint", { openStillpoint(context) })
                TextAction("Go to home screen", onLeave, Modifier.align(Alignment.CenterHorizontally))
            }
            else -> InkButton("Go to home screen", onLeave)
        }
    }
}

@Composable
private fun LimitMessage(info: BlockGate.Info, minutes: Int, detail: String) {
    Text(
        formatMinutes(minutes),
        style = MaterialTheme.typography.displayLarge,
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier.padding(bottom = 12.dp),
    )
    Message("${info.appLabel} is done for now", "$detail It opens again at ${info.resetLabel}.")
}

@Composable
private fun Message(title: String, detail: String) {
    Text(title, style = MaterialTheme.typography.titleMedium)
    Muted(detail, Modifier.padding(top = 8.dp, bottom = 32.dp))
}
