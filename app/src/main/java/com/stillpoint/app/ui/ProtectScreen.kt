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
import com.stillpoint.app.core.withoutAdultBlock
import com.stillpoint.app.data.Store
import com.stillpoint.app.service.PrivateDnsCleanup
import com.stillpoint.app.service.SiteBlockService
import com.stillpoint.app.service.canWriteSettings
import com.stillpoint.app.service.hasSiteAccess
import com.stillpoint.app.service.setSiteAccess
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

private enum class Ask { AdultOn, SiteAccess, AdultOff, Banking, LockOff }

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
    val canSwitchAccess = canWriteSettings(context)
    val onDemand = config.siteAccessOnDemand && canSwitchAccess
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
                    config.blockAdultSites && (siteAccess || onDemand) ->
                        "On. Adult sites and searches close in your browsers. Switching this off takes $OFF_DELAY_HOURS hours."
                    config.adultBlockReady -> "Your browsers stay closed until accessibility access is back on."
                    config.blockAdultSites -> "Not blocking yet. Finish the step below."
                    else -> "Closes adult sites and searches as soon as they open in your browsers."
                },
                checked = config.blockAdultSites,
                onToggle = {
                    when {
                        // Keeping the block is always free and instant.
                        config.adultOffAt != 0L -> Store.updateConfig { it.withAdultOffCancelled() }
                        // It never started, so there's nothing to wait for.
                        config.blockAdultSites && !config.adultBlockReady && !siteAccess ->
                            Store.updateConfig { it.withoutAdultBlock() }
                        config.blockAdultSites -> ask = Ask.AdultOff
                        else -> ask = Ask.AdultOn
                    }
                },
            )
        }
        if (config.blockAdultSites && !siteAccess && !onDemand) {
            item {
                LinkCard(
                    title = "Turn on accessibility access",
                    body = if (config.adultBlockReady) {
                        "Do this once you've finished banking. In Android's settings, find Stillpoint and turn it on."
                    } else {
                        "Nothing is blocked without it. In Android's settings, find Stillpoint under downloaded or installed apps and turn it on."
                    },
                    // Agreed to already if it was on before.
                    onClick = { if (config.adultBlockReady) openSiteAccess() else ask = Ask.SiteAccess },
                )
            }
        }
        if (config.adultBlockReady && canSwitchAccess) {
            item {
                SwitchCard(
                    title = "Work with banking apps",
                    body = if (onDemand) {
                        "On. Accessibility access is on only while a browser is open, so banking apps don't see it."
                    } else {
                        "Some banking apps don't open beside accessibility access. This keeps it off unless a browser is open."
                    },
                    checked = onDemand,
                    onToggle = {
                        Store.updateConfig { it.copy(siteAccessOnDemand = !onDemand) }
                        // Stillpoint itself is in front now, and it isn't a browser.
                        setSiteAccess(context, on = onDemand)
                    },
                )
            }
        } else if (config.blockAdultSites && siteAccess) {
            item {
                LinkCard(
                    title = "Banking app won't open?",
                    body = "Some, such as iMobile, don't open beside accessibility access. Turn it off while you bank.",
                    onClick = { ask = Ask.Banking },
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
                if (siteAccess) {
                    Store.updateConfig { it.copy(blockAdultSites = true, adultBlockReady = true) }
                    close()
                } else {
                    ask = Ask.SiteAccess
                }
            },
            onDismiss = close,
        )
        // Nothing is switched on until this is agreed to, so saying no leaves everything as it was.
        Ask.SiteAccess -> SiteAccessDialog(
            onAgree = {
                Store.updateConfig { it.copy(blockAdultSites = true) }
                close()
                openSiteAccess()
            },
            onDismiss = close,
        )
        Ask.Banking -> BankingDialog(
            onConfirm = {
                SiteBlockService.turnOff()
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
        null -> Unit
    }
}

/** What changes, and what it can get in the way of. */
@Composable
private fun AdultOnDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    Popup(onDismiss) {
        Text("Block adult sites?", style = MaterialTheme.typography.titleMedium)
        Column(
            Modifier.padding(top = 12.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Switching this off again takes $OFF_DELAY_HOURS hours.", style = MaterialTheme.typography.bodyLarge)
            Muted("Adult sites and searches close as soon as they open in Chrome, Edge, Brave and JioSphere.")
            Muted("Some payment apps, such as Paytm, may refuse to run while it's on. Other browsers stay closed, because Stillpoint can't check them.")
        }
        InkButton("Block adult sites", onConfirm)
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.Center) {
            TextAction("Cancel", onDismiss)
        }
    }
}

/**
 * Google Play's rules ask for this before Android's accessibility settings open: on its own, inside
 * the app, saying what is read and why, with a clear way to say no.
 */
@Composable
private fun SiteAccessDialog(onAgree: () -> Unit, onDismiss: () -> Unit) {
    Popup(onDismiss) {
        Text("Let Stillpoint read web addresses?", style = MaterialTheme.typography.titleMedium)
        Column(
            Modifier.padding(top = 12.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "To close adult sites, Stillpoint uses Android's AccessibilityService API. It isn't used for anything else.",
                style = MaterialTheme.typography.bodyLarge,
            )
            Muted("What it reads: the web address in the address bar of Chrome, Edge, Brave and JioSphere, while one of them is open.")
            Muted("What it does: checks the address against a list on your phone. If it's an adult site or search, Stillpoint leaves the page and shows a stop page.")
            Muted("Web addresses are never saved, and never leave your phone. Stillpoint doesn't read the page, what you type, or any other app.")
            Muted("If you agree, Android's settings open. Find Stillpoint there and turn it on. You can turn it off there at any time.")
        }
        InkButton("Agree", onAgree)
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.Center) {
            TextAction("Not now", onDismiss)
        }
    }
}

/** Really gives the access up, so there's nothing for a banking app to find. Browsers close meanwhile. */
@Composable
private fun BankingDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    Popup(onDismiss) {
        Text("Turn off access while you bank?", style = MaterialTheme.typography.titleMedium)
        Column(
            Modifier.padding(top = 12.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("All your browsers stay closed until you turn it back on.", style = MaterialTheme.typography.bodyLarge)
            Muted("Limits, focus and grayscale keep working. When you've finished, come back here to turn access on again in Android's settings.")
        }
        InkButton("Turn off access", onConfirm)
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
