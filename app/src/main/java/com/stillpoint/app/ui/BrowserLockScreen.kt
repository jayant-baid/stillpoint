package com.stillpoint.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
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
import com.stillpoint.app.core.BrowserLock
import com.stillpoint.app.core.Config
import com.stillpoint.app.core.withBrowserLockOff
import com.stillpoint.app.core.withBrowserSettingsOpen
import com.stillpoint.app.core.withBrowserLockOn
import com.stillpoint.app.data.InstalledApp
import com.stillpoint.app.data.Store
import com.stillpoint.app.service.Browsers
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** An installed browser, and whether its settings can be kept closed. */
private data class BrowserChoice(val app: InstalledApp, val lockable: Boolean)

/** The Protect card for the browser lock. */
internal fun browserLockSummary(config: Config): String = when {
    !config.browserLock -> "Off. A browser's own secure DNS can get around the adult site block."
    !config.blockAdultSites -> "On, but only works while adult sites are blocked."
    else -> "On. Browser settings stay closed, so secure DNS stays off."
}

@Composable
fun BrowserLockScreen(apps: List<InstalledApp>?, config: Config, onBack: () -> Unit) {
    val context = LocalContext.current
    var confirming by remember { mutableStateOf(false) }
    var fixing by remember { mutableStateOf(false) }
    var unlocking by remember { mutableStateOf(false) }
    // Ticks each second, so the fix window counts down and closes on screen.
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            value = System.currentTimeMillis()
            delay(1_000)
        }
    }
    val openLeft = config.browserSettingsOpenUntil - now
    val active = BrowserLock.isActive(config)
    // Asking the system which apps are browsers is slow, so it's done once the apps are loaded.
    val browsers by produceState<List<BrowserChoice>?>(null, apps) {
        val loaded = apps ?: return@produceState
        value = withContext(Dispatchers.Default) {
            val found = Browsers.installed(context)
            loaded.filter { it.pkg in found }.map { BrowserChoice(it, Browsers.canLockSettings(context, it.pkg)) }
        }
    }

    LazyColumn(Modifier.fillMaxSize()) {
        item { PageHeader("Browser lock", onBack = onBack) }
        item {
            SwitchCard(
                title = "Lock browser settings",
                body = when {
                    active -> "On. Switching it off takes a puzzle while adult sites are blocked."
                    config.browserLock -> "On. Starts working whenever adult sites are blocked."
                    else -> "While adult sites are blocked, browser settings stay closed, so secure DNS can't be switched on."
                },
                checked = config.browserLock,
                onToggle = {
                    when {
                        active -> unlocking = true
                        config.browserLock -> Store.updateConfig { it.withBrowserLockOff() }
                        else -> confirming = true
                    }
                },
            )
        }
        item {
            Muted(
                "A browser can look sites up with its own secure DNS, which skips the adult site filter. Browsing works as normal; only the settings screen is closed.",
                Modifier.padding(horizontal = PageGutter, vertical = 8.dp),
            )
        }
        if (active) {
            item {
                LinkCard(
                    title = if (openLeft > 0) "Browser settings open for ${(openLeft + 999) / 1000} s" else "Fix secure DNS",
                    body = if (openLeft > 0) {
                        "Open each browser's settings now and switch off Use secure DNS. They lock again when the time runs out."
                    } else {
                        "Opens browser settings for 2 minutes after a puzzle, so you can switch secure DNS off."
                    },
                    onClick = { if (openLeft <= 0) fixing = true },
                )
            }
        }
        item { SectionLabel("Your browsers") }
        val list = browsers
        if (list == null) {
            item { Muted("Finding your browsers", Modifier.padding(PageGutter)) }
        } else {
            itemsIndexed(list, key = { _, it -> it.app.pkg }) { index, choice ->
                AppRow(
                    app = choice.app,
                    subtitle = if (choice.lockable) {
                        "Opens as normal. Its settings stay closed."
                    } else {
                        "Its settings can't be kept closed, so it won't open."
                    },
                    modifier = Modifier.listRow(index, list.size),
                    grayIcon = !choice.lockable && config.browserLock,
                ) { }
            }
        }
    }

    if (unlocking) {
        PuzzleDialog(
            title = "Switch the browser lock off?",
            keepLabel = "Keep it on",
            onSolved = {
                Store.updateConfig { it.withBrowserLockOff(solvedPuzzle = true) }
                unlocking = false
            },
            onDismiss = { unlocking = false },
        )
    }

    if (fixing) {
        PuzzleDialog(
            title = "Open browser settings for 2 minutes?",
            keepLabel = "Keep them locked",
            onSolved = {
                Store.updateConfig { it.withBrowserSettingsOpen(System.currentTimeMillis()) }
                fixing = false
            },
            onDismiss = { fixing = false },
        )
    }

    if (confirming) {
        BrowserLockDialog(
            onConfirm = {
                Store.updateConfig { it.withBrowserLockOn() }
                confirming = false
            },
            onDismiss = { confirming = false },
        )
    }
}

/** Secure DNS has to be off before the settings close, or it stays on until blocking ends. */
@Composable
private fun BrowserLockDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    Popup(onDismiss) {
        Text("First, switch off secure DNS", style = MaterialTheme.typography.titleMedium)
        Column(
            Modifier.padding(top = 12.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                "Once this is on, browser settings don't open until adult sites stop being blocked.",
                style = MaterialTheme.typography.bodyLarge,
            )
            Muted("In each browser, open Settings, then Privacy and security, and switch off Use secure DNS. In Brave it's called Secure DNS.")
            Muted("Firefox won't open at all while adult sites are blocked, as its settings can't be kept closed.")
        }
        InkButton("I've done that, lock settings", onConfirm)
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.Center) {
            TextAction("Not yet", onDismiss)
        }
    }
}
