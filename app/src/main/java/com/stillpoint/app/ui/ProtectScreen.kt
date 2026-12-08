package com.stillpoint.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.stillpoint.app.R
import com.stillpoint.app.core.Config
import com.stillpoint.app.core.LimitEngine
import com.stillpoint.app.core.formatResetTime
import com.stillpoint.app.data.Store
import com.stillpoint.app.service.AdultFilterController
import kotlinx.coroutines.delay

private const val ADULT_FILTER_PUZZLES = 3

private enum class Ask { AdultOn, AdultOff, LockOff }

@Composable
fun ProtectScreen(
    config: Config,
    usage: Map<String, Long>,
    setup: SetupState,
    onOpenSettings: () -> Unit,
    onOpenSetup: () -> Unit,
    onOpenGrayscale: () -> Unit,
) {
    val context = LocalContext.current
    var ask by remember { mutableStateOf<Ask?>(null) }
    val anyLocked = LimitEngine.anyLocked(config, usage)
    // Checked late and often, as the filter takes a moment to go on and can be changed elsewhere.
    val filterWorks by produceState(true, config.blockAdultSites) {
        value = true
        while (config.blockAdultSites) {
            delay(1_500)
            value = AdultFilterController.isApplied(context)
        }
    }
    val resetLabel = formatResetTime(config.resetMinute)

    LazyColumn(Modifier.fillMaxSize()) {
        item { PageHeader("Protect", onSettings = onOpenSettings) }
        item {
            SwitchCard(
                title = "Block adult sites",
                body = when {
                    !AdultFilterController.isSupported -> "Needs Android 9 or newer."
                    config.blockAdultSites ->
                        "On. Switching this off takes $ADULT_FILTER_PUZZLES puzzles in a row."
                    !setup.grayscaleAllowed -> "Needs the one-time permission in Settings. Tap to set it up."
                    else -> "Stops pornographic websites from opening on this phone."
                },
                checked = config.blockAdultSites,
                enabled = AdultFilterController.isSupported,
                warning = when {
                    !config.blockAdultSites -> null
                    !setup.grayscaleAllowed -> "Not protected. The permission is missing, so finish setup in Settings."
                    !filterWorks -> "Not protected. Android hasn't accepted the filter."
                    else -> null
                },
                onToggle = {
                    when {
                        config.blockAdultSites -> ask = Ask.AdultOff
                        !setup.grayscaleAllowed -> onOpenSetup()
                        else -> ask = Ask.AdultOn
                    }
                },
            )
        }
        item {
            Row(
                Modifier
                    .card(onOpenGrayscale)
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f).padding(end = 16.dp)) {
                    Text("Grayscale", style = MaterialTheme.typography.titleMedium)
                    val count = config.grayscaleApps.size
                    Muted(
                        when {
                            !config.grayscaleEnabled -> "Off. Every app shows normal colours."
                            count == 0 -> "Choose apps to open without colour."
                            else -> "$count ${if (count == 1) "app opens" else "apps open"} without colour."
                        },
                        Modifier.padding(top = 4.dp),
                    )
                }
                Icon(
                    painterResource(R.drawable.ic_chevron),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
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
        Ask.AdultOn -> AdultFilterDialog(
            onConfirm = {
                Store.updateConfig { it.copy(blockAdultSites = true) }
                close()
            },
            onDismiss = close,
        )
        Ask.AdultOff -> PuzzleDialog(
            title = "Stop blocking adult sites?",
            keepLabel = "Keep blocking",
            puzzles = ADULT_FILTER_PUZZLES,
            onSolved = {
                Store.updateConfig { it.copy(blockAdultSites = false) }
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

/** Says what changes before it does, because getting back out is deliberately slow. */
@Composable
internal fun AdultFilterDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    Popup(onDismiss) {
        Text("Block adult sites?", style = MaterialTheme.typography.titleMedium)
        Column(
            Modifier.padding(top = 12.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "Switching this off again takes $ADULT_FILTER_PUZZLES puzzles in a row.",
                style = MaterialTheme.typography.bodyLarge,
            )
            Muted("Your phone will look up websites through Cloudflare's family filter, which refuses adult and malware sites. Cloudflare can see those lookups.")
            Muted("This replaces your Private DNS setting, including NextDNS. A VPN, or a browser with its own secure DNS, can get around it.")
            Muted("On Wi-Fi that doesn't allow it, such as some offices and hotels, the internet may not work until you switch this off.")
        }
        InkButton("Block adult sites", onConfirm)
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.Center) {
            TextAction("Cancel", onDismiss)
        }
    }
}
