package com.stillpoint.app.ui

import android.app.Activity
import android.net.VpnService
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import com.stillpoint.app.core.Dns
import com.stillpoint.app.core.LimitEngine
import com.stillpoint.app.core.formatResetTime
import com.stillpoint.app.data.Store
import com.stillpoint.app.service.AdultFilterController
import com.stillpoint.app.service.DnsGuardState
import com.stillpoint.app.service.guardWanted
import kotlinx.coroutines.delay

private const val ADULT_FILTER_PUZZLES = 3

private enum class Ask { AdultOn, AdultOff, NextDns, LockOff }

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
    // Reads the real state, so it's right even when the VPN is switched off in Android's settings.
    val guardRuns by produceState(true, config.guardWanted) {
        value = true
        while (config.guardWanted) {
            delay(1_500)
            value = DnsGuardState.running
        }
    }

    fun startGuard() {
        DnsGuardState.setRevoked(context, false)
        Store.updateConfig { it.copy(blockAdultSites = true, dnsGuard = true) }
        DnsGuardState.sync(context, Store.config.value.guardWanted)
    }

    val askAndroid = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == Activity.RESULT_OK) startGuard()
    }

    fun allowGuard() {
        val request = try {
            VpnService.prepare(context)
        } catch (e: IllegalStateException) {
            Log.w("ProtectScreen", "Another VPN is locked on", e)
            return
        }
        if (request == null) startGuard() else askAndroid.launch(request)
    }

    val unfinished = config.blockAdultSites && (!config.dnsGuard || !guardRuns)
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
                    else -> "Stops adult websites from opening, and shows a stop screen if a browser tries one."
                },
                checked = config.blockAdultSites,
                enabled = AdultFilterController.isSupported,
                warning = when {
                    !config.blockAdultSites -> null
                    !setup.grayscaleAllowed -> "Not protected. The permission is missing, so finish setup in Settings."
                    !config.dnsGuard -> "Not finished. Tap to add the stop screen and close the browser loophole."
                    !guardRuns -> "Browsers are stopped, because the VPN was switched off. Tap to switch it on."
                    !filterWorks -> "Not protected. Android hasn't accepted the filter."
                    else -> null
                },
                onToggle = {
                    when {
                        unfinished -> allowGuard()
                        config.blockAdultSites -> ask = Ask.AdultOff
                        !setup.grayscaleAllowed -> onOpenSetup()
                        else -> ask = Ask.AdultOn
                    }
                },
            )
        }
        if (unfinished) {
            // Someone who needs another VPN must still have a way out.
            item {
                TextAction(
                    "Turn blocking off instead",
                    { ask = Ask.AdultOff },
                    Modifier.padding(horizontal = PageGutter),
                )
            }
        }
        if (config.blockAdultSites) {
            item {
                LinkCard(
                    title = "Ad blocking",
                    body = if (config.nextDnsId.isEmpty()) {
                        "Off. Connect your NextDNS profile to block ads too."
                    } else {
                        "Using your NextDNS profile, ${config.nextDnsId}."
                    },
                    onClick = { ask = Ask.NextDns },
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
            onConfirm = {
                close()
                allowGuard()
            },
            onDismiss = close,
        )
        Ask.AdultOff -> PuzzleDialog(
            title = "Stop blocking adult sites?",
            keepLabel = "Keep blocking",
            puzzles = ADULT_FILTER_PUZZLES,
            onSolved = {
                Store.updateConfig { it.copy(blockAdultSites = false, dnsGuard = false) }
                close()
            },
            onDismiss = close,
        )
        Ask.NextDns -> NextDnsDialog(
            current = config.nextDnsId.ifEmpty { AdultFilterController.suggestedNextDnsId(context).orEmpty() },
            connected = config.nextDnsId.isNotEmpty(),
            onSave = { id ->
                Store.updateConfig { it.copy(nextDnsId = id) }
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
            Muted("Android will ask to set up a VPN. It checks each site's name with Cloudflare's family filter, which refuses adult and malware sites. It can't see what's on a page. Payment apps stay outside it.")
            Muted("You can't use another VPN at the same time. If this one is switched off outside Stillpoint, browsers are stopped until it's back on.")
            Muted("In your browser's settings, switch off Use secure DNS, or its pages won't load.")
        }
        InkButton("Block adult sites", onConfirm)
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.Center) {
            TextAction("Cancel", onDismiss)
        }
    }
}

/** The adult site block doesn't depend on this, so changing it needs no puzzle. */
@Composable
private fun NextDnsDialog(
    current: String,
    connected: Boolean,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf(current) }
    val id = Dns.nextDnsId(text)
    Popup(onDismiss) {
        Text("Block ads with NextDNS", style = MaterialTheme.typography.titleMedium)
        Muted(
            "Your NextDNS profile will look sites up, so its block lists apply. Adult sites stay blocked whatever the profile says.",
            Modifier.padding(top = 4.dp, bottom = 16.dp),
        )
        LineField(text, { text = it }, "Profile ID, such as abc123")
        InkButton(
            if (id == null) "Enter your profile ID" else "Use this profile",
            { id?.let(onSave) },
            Modifier.padding(top = 20.dp),
            enabled = id != null,
        )
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            TextAction("Cancel", onDismiss)
            if (connected) TextAction("Stop using NextDNS", { onSave("") })
        }
    }
}

/** A setting that opens something else. */
@Composable
private fun LinkCard(title: String, body: String, onClick: () -> Unit) {
    Row(
        Modifier
            .card(onClick)
            .fillMaxWidth()
            .padding(20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Muted(body, Modifier.padding(top = 4.dp))
        }
        Icon(
            painterResource(R.drawable.ic_chevron),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
