package com.stillpoint.app.ui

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
import com.stillpoint.app.core.withStrictFilterOff
import com.stillpoint.app.core.withStrictFilterOn
import com.stillpoint.app.data.Store
import com.stillpoint.app.service.AdultFilterController
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val OffDelayHours = AdultFilter.OFF_DELAY_MS / (60 * 60 * 1_000L)
private val WhenFormat = DateTimeFormatter.ofPattern("EEE d MMM, h:mm a", Locale.ENGLISH)

/** "Tue 15 Dec, 6:02 PM" */
private fun formatWhen(epochMs: Long): String =
    Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()).format(WhenFormat)

private enum class Ask { AdultOn, AdultOff, LockOff, StrictOff }

@Composable
fun ProtectScreen(
    config: Config,
    usage: Map<String, Long>,
    setup: SetupState,
    onOpenSettings: () -> Unit,
    onOpenSetup: () -> Unit,
    onOpenGrayscale: () -> Unit,
    onOpenBrowsers: () -> Unit,
) {
    val context = LocalContext.current
    var ask by remember { mutableStateOf<Ask?>(null) }
    val anyLocked = LimitEngine.anyLocked(config, usage)
    // Checked late and often, as the filter takes a moment to go on and can be changed elsewhere.
    val filterWorks by produceState(true, config.blockAdultSites, config.strictFilter) {
        value = true
        while (config.blockAdultSites) {
            delay(1_500)
            value = AdultFilterController.isApplied(context, config.strictFilter)
        }
    }
    val owner by rememberIsOwner()
    val canApply = AdultFilterController.canApply(context) || owner
    val resetLabel = formatResetTime(config.resetMinute)

    LazyColumn(Modifier.fillMaxSize()) {
        item { PageHeader("Protect", onSettings = onOpenSettings) }
        item {
            SwitchCard(
                title = "Block adult sites",
                body = when {
                    !AdultFilterController.isSupported -> "Needs Android 9 or newer."
                    config.blockAdultSites && config.adultOffAt != 0L ->
                        "Switching off on ${formatWhen(config.adultOffAt)}, as you asked. Tap to keep it on."
                    config.blockAdultSites ->
                        "On, through Android's Private DNS. No VPN. Switching this off takes $OffDelayHours hours."
                    !canApply -> "Needs the one-time permission or the Device Owner lock, both in Settings. Tap to set it up."
                    else -> "Stops adult websites from opening on the whole phone, using a family filter."
                },
                checked = config.blockAdultSites,
                enabled = AdultFilterController.isSupported,
                warning = when {
                    !config.blockAdultSites -> null
                    !canApply -> "Not protected. The permission is missing, so finish setup in Settings."
                    !filterWorks -> "Not protected yet. Android hasn't accepted the filter. Some Wi-Fi blocks Private DNS."
                    else -> null
                },
                onToggle = {
                    when {
                        // Keeping the block is always free and instant.
                        config.adultOffAt != 0L -> Store.updateConfig { it.withAdultOffCancelled() }
                        config.blockAdultSites -> ask = Ask.AdultOff
                        !canApply -> onOpenSetup()
                        else -> ask = Ask.AdultOn
                    }
                },
            )
        }
        if (AdultFilterController.isSupported) {
            item {
                SwitchCard(
                    title = "Strict filter",
                    body = when {
                        config.strictFilter && config.blockAdultSites ->
                            "On. A browser's own secure DNS can't get around the block. Going back to standard takes a puzzle."
                        config.strictFilter -> "On. Used whenever adult sites are blocked."
                        else -> "Standard filter. Strict also stops a browser's own secure DNS, but puts YouTube in Restricted Mode and blocks Reddit."
                    },
                    checked = config.strictFilter,
                    onToggle = {
                        when {
                            !config.strictFilter -> Store.updateConfig { it.withStrictFilterOn() }
                            config.blockAdultSites -> ask = Ask.StrictOff
                            else -> Store.updateConfig { it.withStrictFilterOff() }
                        }
                    },
                )
            }
            item {
                LinkCard(
                    title = "Browser lock",
                    body = browserLockSummary(config),
                    onClick = onOpenBrowsers,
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
        Ask.AdultOn -> AdultFilterDialog(
            owner = owner,
            onConfirm = {
                Store.updateConfig { it.copy(blockAdultSites = true) }
                close()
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
        Ask.StrictOff -> PuzzleDialog(
            title = "Go back to the standard filter?",
            keepLabel = "Keep it strict",
            onSolved = {
                Store.updateConfig { it.withStrictFilterOff(solvedPuzzle = true) }
                close()
            },
            onDismiss = close,
        )
        null -> Unit
    }
}

/** Says what changes before it does, because getting back out is deliberately slow. */
@Composable
internal fun AdultFilterDialog(owner: Boolean, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    Popup(onDismiss) {
        Text("Block adult sites?", style = MaterialTheme.typography.titleMedium)
        Column(
            Modifier.padding(top = 12.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "Switching this off again takes $OffDelayHours hours.",
                style = MaterialTheme.typography.bodyLarge,
            )
            Muted("Android's Private DNS is set to a family filter, which refuses adult and malware sites for every app. There's no VPN, so no app complains about one.")
            if (owner) {
                Muted("As Device Owner, Stillpoint also locks Private DNS and VPN settings, and stops Chrome, Edge and Brave using a DNS service of their own.")
            } else {
                Muted("A browser set to its own secure DNS can get around the standard filter. Switch that off in your browser, or use the Strict filter.")
            }
            Muted("On a Wi-Fi that blocks Private DNS, pages won't load until you switch networks.")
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
        Text("Switch off in $OffDelayHours hours?", style = MaterialTheme.typography.titleMedium)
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
            TextAction("Start the $OffDelayHours hours", onConfirm)
        }
    }
}
