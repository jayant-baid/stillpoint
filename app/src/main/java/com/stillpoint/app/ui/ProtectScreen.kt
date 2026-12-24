package com.stillpoint.app.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.stillpoint.app.core.AdultFilter
import com.stillpoint.app.core.Config
import com.stillpoint.app.core.LimitEngine
import com.stillpoint.app.core.formatResetTime
import com.stillpoint.app.core.withAdultOffCancelled
import com.stillpoint.app.core.withAdultOffRequested
import com.stillpoint.app.data.Store
import com.stillpoint.app.service.PrivateDnsCleanup
import com.stillpoint.app.service.hasSiteAccess
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private const val OFF_DELAY_HOURS = AdultFilter.OFF_DELAY_MS / (60 * 60 * 1_000L)
private val WhenFormat = DateTimeFormatter.ofPattern("EEE d MMM, h:mm a", Locale.ENGLISH)

/** "Tue 15 Dec, 6:02 PM" */
private fun formatWhen(epochMs: Long): String =
    Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()).format(WhenFormat)

private enum class Ask { AdultOn, AdultOff, LockOff }

@Composable
fun ProtectScreen(
    config: Config,
    usage: Map<String, Long>,
    onOpenSettings: () -> Unit,
    onOpenGrayscale: () -> Unit,
) {
    val context = LocalContext.current
    var ask by remember { mutableStateOf<Ask?>(null) }
    val anyLocked = LimitEngine.anyLocked(config, usage)
    val openSiteAccess = { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
    // Given in Android's settings, so it's checked while the page is open.
    val siteAccess by produceState(hasSiteAccess(context)) {
        while (true) {
            value = hasSiteAccess(context)
            delay(1_500)
        }
    }
    val dnsStuck by produceState(false) {
        while (true) {
            value = PrivateDnsCleanup.isStuck(context)
            delay(1_500)
        }
    }
    val resetLabel = formatResetTime(config.resetMinute)

    LazyColumn(Modifier.fillMaxSize()) {
        item { PageHeader("Protect", onSettings = onOpenSettings) }
        if (dnsStuck) {
            item {
                LinkCard(
                    title = "Switch off Private DNS",
                    body = "It still points at a filter an older version set. In Android's settings, find Private DNS and set it to automatic.",
                    onClick = { context.startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS)) },
                )
            }
        }
        item {
            SwitchCard(
                title = "Block adult sites",
                body = when {
                    config.blockAdultSites && config.adultOffAt != 0L ->
                        "Switching off on ${formatWhen(config.adultOffAt)}, as you asked. Tap to keep it on."
                    config.blockAdultSites && siteAccess ->
                        "On. Adult sites and searches close in your browsers. Switching this off takes $OFF_DELAY_HOURS hours."
                    config.blockAdultSites -> "Not blocking yet. Finish the step below."
                    else -> "Closes adult sites and searches as soon as they open in your browsers."
                },
                checked = config.blockAdultSites,
                onToggle = {
                    when {
                        // Keeping the block is always free and instant.
                        config.adultOffAt != 0L -> Store.updateConfig { it.withAdultOffCancelled() }
                        config.blockAdultSites -> ask = Ask.AdultOff
                        else -> ask = Ask.AdultOn
                    }
                },
            )
        }
        if (config.blockAdultSites && !siteAccess) {
            item {
                LinkCard(
                    title = "Turn on accessibility access",
                    body = "Nothing is blocked without it. In Android's settings, find Stillpoint under downloaded or installed apps and turn it on.",
                    onClick = openSiteAccess,
                )
            }
        }
        item {
            val count = config.grayscaleApps.size
            LinkCard(
                title = "Grayscale",
                body = when {
                    !config.grayscaleEnabled -> "Off. Every app shows normal colours."
                    count == 0 -> "Choose apps to open without colour."
                    else -> "$count ${if (count == 1) "app opens" else "apps open"} without colour."
                },
                onClick = onOpenGrayscale,
            )
        }
        item {
            SwitchCard(
                title = "Lock limits",
                body = when {
                    anyLocked -> "A limit has run out, so this stays on until $resetLabel."
                    config.lockExhausted ->
                        "On. Limits can't be raised or removed, and can't change at all once they run out. Switching this off takes a puzzle."
                    else -> "Stops you raising or removing a limit on impulse."
                },
                checked = config.lockExhausted,
                enabled = !anyLocked,
                onToggle = {
                    // Switching on is free. Switching off takes a puzzle.
                    if (config.lockExhausted) {
                        ask = Ask.LockOff
                    } else {
                        Store.updateConfig { it.copy(lockExhausted = true) }
                    }
                },
            )
        }
    }

    val close = { ask = null }
    when (ask) {
        Ask.AdultOn -> AdultOnDialog(
            onConfirm = {
                Store.updateConfig { it.copy(blockAdultSites = true) }
                close()
                if (!siteAccess) openSiteAccess()
            },
            onDismiss = close,
        )
        Ask.AdultOff -> AdultOffDialog(
            onConfirm = {
                Store.updateConfig { it.withAdultOffRequested(System.currentTimeMillis()) }
                close()
            },
            onDismiss = close,
        )
        // A limit that runs out meanwhile takes the choice away.
        Ask.LockOff -> if (!anyLocked) {
            PuzzleDialog(
                title = "Turn off the lock?",
                keepLabel = "Keep the lock on",
                onSolved = {
                    Store.updateConfig { it.copy(lockExhausted = false) }
                    close()
                },
                onDismiss = close,
            )
        }
        null -> Unit
    }
}

/** Says what it reads and what it can break before Android's own warning does. */
@Composable
private fun AdultOnDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    Popup(onDismiss) {
        Text("Block adult sites?", style = MaterialTheme.typography.titleMedium)
        Column(
            Modifier.padding(top = 12.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Switching this off again takes $OFF_DELAY_HOURS hours.", style = MaterialTheme.typography.bodyLarge)
            Muted("It needs Android's accessibility access. Stillpoint uses it only to read the address bar in Chrome, Edge, Brave and JioSphere. Nothing is saved or sent.")
            Muted("Some payment apps, such as Paytm, may refuse to run while it's on. Other browsers stay closed, because Stillpoint can't check them.")
        }
        InkButton("Block adult sites", onConfirm)
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.Center) {
            TextAction("Cancel", onDismiss)
        }
    }
}

/** Starts the wait. Nothing changes now, and keeping the block stays one tap away. */
@Composable
private fun AdultOffDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    Popup(onDismiss) {
        Text("Switch off in $OFF_DELAY_HOURS hours?", style = MaterialTheme.typography.titleMedium)
        Column(
            Modifier.padding(top = 12.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "Adult sites stay blocked until ${formatWhen(System.currentTimeMillis() + AdultFilter.OFF_DELAY_MS)}.",
                style = MaterialTheme.typography.bodyLarge,
            )
            Muted("An urge passes long before that. If you change your mind, one tap keeps the block on.")
        }
        InkButton("Keep blocking", onDismiss)
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.Center) {
            TextAction("Start the $OFF_DELAY_HOURS hours", onConfirm)
        }
    }
}
