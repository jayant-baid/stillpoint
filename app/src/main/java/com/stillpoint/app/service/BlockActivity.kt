package com.stillpoint.app.service

import android.os.Bundle
import android.os.SystemClock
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
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.stillpoint.app.core.BlockReason
import com.stillpoint.app.core.askWaitMs
import com.stillpoint.app.core.formatClock
import com.stillpoint.app.core.formatCountdown
import com.stillpoint.app.core.formatMinutes
import com.stillpoint.app.core.formatOpened
import com.stillpoint.app.core.formatTimes
import com.stillpoint.app.ui.ChoiceRow
import com.stillpoint.app.ui.InkButton
import com.stillpoint.app.ui.Muted
import com.stillpoint.app.ui.PageGutter
import com.stillpoint.app.ui.StillpointTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private val OpenMinutes = listOf(5, 10, 15, 30)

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
                info?.let { StopPage(it, onLeave = ::goHome, onOpen = BlockGate::openFor) }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        BlockGate.screenShowing = true
    }

    override fun onStop() {
        BlockGate.screenShowing = false
        BlockGate.closedSite.value = null
        super.onStop()
    }

    /** The service sees the home screen open, clears the gate, and that closes this screen. */
    private fun goHome() {
        BlockGate.leave()
        openHomeScreen(this)
    }
}

@Composable
internal fun StopPage(info: BlockGate.Info, onLeave: () -> Unit, onOpen: (minutes: Int) -> Unit) {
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
            is BlockReason.InFocus -> Message(
                "${info.appLabel} can wait",
                "${reason.focus.name} is on until ${formatClock(reason.focus.until)}." +
                    if (reason.focus.strict) " It can't be ended early." else " To end it early, open Focus in Stillpoint.",
            )
            BlockReason.AdultSite -> Message(
                "That page is closed",
                "The urge will pass, even if it doesn't feel like it yet. Put the phone down for a few minutes.",
            )
            BlockReason.SiteAccessOff -> Message(
                "${info.appLabel} is waiting",
                "Stillpoint's accessibility access is off, so it can't check sites. Turn it back on in Protect to use your browsers.",
            )
            BlockReason.UnreadableBrowser -> Message(
                "${info.appLabel} stays closed",
                "Stillpoint can't check sites in this browser, so it doesn't open while adult sites are blocked.",
            )
            is BlockReason.Pause -> {
                PauseMessage(info, reason, onLeave, onOpen)
                return@Column
            }
        }
        if (info.floating && info.reason != BlockReason.AdultSite) FloatingNote(info)
        InkButton("Go to home screen", onLeave)
    }
}

/** A moment to think, then how long to open for. Not opening is always the easier choice. */
@Composable
private fun PauseMessage(
    info: BlockGate.Info,
    reason: BlockReason.Pause,
    onLeave: () -> Unit,
    onOpen: (minutes: Int) -> Unit,
) {
    val wait = askWaitMs(reason.opens)
    val left by produceState(wait, info.pkg, info.since) {
        while (true) {
            value = (info.since + wait - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
            if (value == 0L) break
            delay(200)
        }
    }
    Text(
        if (left > 0) formatCountdown(left) else "Still want to?",
        style = if (left > 0) MaterialTheme.typography.displayLarge else MaterialTheme.typography.headlineLarge,
        modifier = Modifier.padding(bottom = 12.dp),
    )
    Message(
        "Open ${info.appLabel}?",
        formatOpened(reason.opens, info.usedMinutes) +
            if (reason.refusals > 0) " You've said no ${formatTimes(reason.refusals)}." else "",
    )
    if (left == 0L) {
        Muted("Open it for", Modifier.padding(bottom = 8.dp))
        ChoiceRow(OpenMinutes, null, ::formatMinutes, onOpen)
    }
    if (info.floating) FloatingNote(info)
    InkButton("Not now", onLeave, Modifier.padding(top = 20.dp))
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
private fun FloatingNote(info: BlockGate.Info) {
    Muted(
        "${info.appLabel} is still open in a small window. Once you leave this page, you have a few seconds to close it.",
        Modifier.padding(bottom = 20.dp),
    )
}

@Composable
private fun Message(title: String, detail: String) {
    Text(title, style = MaterialTheme.typography.titleMedium)
    Muted(detail, Modifier.padding(top = 8.dp, bottom = 32.dp))
}
