package com.stillpoint.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stillpoint.app.R
import com.stillpoint.app.copyToClipboard
import com.stillpoint.app.core.Config
import com.stillpoint.app.service.DeviceOwner
import kotlinx.coroutines.delay

/** Becoming the owner happens over USB, outside the app, so it's checked while the page is open. */
@Composable
internal fun rememberIsOwner(): State<Boolean> {
    val context = LocalContext.current
    return produceState(DeviceOwner.isOwner(context)) {
        while (true) {
            value = DeviceOwner.isOwner(context)
            delay(1_500)
        }
    }
}

/** The Device Owner lock card, with its setup and step-down dialogs. Lives in Settings. */
@Composable
internal fun OwnerLockCard(config: Config) {
    val context = LocalContext.current
    val owner by rememberIsOwner()
    var open by remember { mutableStateOf(false) }

    LinkCard(
        title = "Device Owner lock",
        body = when {
            !owner -> "Not set up. Locks the adult site block so it can't be undone in Android's settings. One-time setup from a computer."
            config.blockAdultSites ->
                "On. Private DNS, VPN and date settings are locked, other browsers are hidden, and Stillpoint can't be uninstalled."
            else -> "Set up. While adult sites aren't blocked, only uninstalling is locked."
        },
        onClick = { open = true },
    )

    if (!open) return
    val close = { open = false }
    if (owner) {
        OwnerDialog(
            blocking = config.blockAdultSites,
            onRelease = {
                DeviceOwner.release(context)
                close()
            },
            onDismiss = close,
        )
    } else {
        OwnerSetupDialog(
            command = DeviceOwner.setupCommand(context),
            onCopy = { copyToClipboard(context, DeviceOwner.setupCommand(context)) },
            onDismiss = close,
        )
    }
}

/** The one-time USB setup. Android allows it only with no accounts on the phone. */
@Composable
private fun OwnerSetupDialog(command: String, onCopy: () -> Unit, onDismiss: () -> Unit) {
    Popup(onDismiss) {
        Text("Set up the Device Owner lock", style = MaterialTheme.typography.titleMedium)
        Column(
            Modifier.padding(top = 12.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Muted("1. Android allows this only while the phone has no accounts. In Settings, open Accounts and remove each one for now: Google, WhatsApp and your phone maker's. Turn off App cloner or Parallel apps too. Nothing is deleted from the accounts themselves.")
            Muted("2. Turn on USB debugging, connect a computer and run:")
            Text(
                command,
                style = MaterialTheme.typography.bodyMedium,
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
            )
            TextAction("Copy command", onCopy)
            Muted("3. When it says Success, add your accounts back.")
            Muted("Afterwards Stillpoint can't be uninstalled until you stop being Device Owner here, which needs adult site blocking switched off first.")
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            TextAction("Close", onDismiss)
        }
    }
}

/** Stepping down is free, but only once the block is off, which already took the wait. */
@Composable
private fun OwnerDialog(blocking: Boolean, onRelease: () -> Unit, onDismiss: () -> Unit) {
    Popup(onDismiss) {
        Text("Device Owner lock", style = MaterialTheme.typography.titleMedium)
        Muted(
            if (blocking) {
                "While adult sites are blocked, Private DNS, VPN and date settings stay locked, other browsers stay hidden and Stillpoint can't be uninstalled. To stop being Device Owner, switch blocking off first."
            } else {
                "Only uninstalling is locked now. Stop being Device Owner if you want to uninstall Stillpoint. Setting it up again needs the computer and the accounts step."
            },
            Modifier.padding(top = 12.dp, bottom = 20.dp),
        )
        if (!blocking) InkButton("Stop being Device Owner", onRelease)
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.Center) {
            TextAction("Close", onDismiss)
        }
    }
}

/** A setting that opens something else. */
@Composable
internal fun LinkCard(title: String, body: String, onClick: () -> Unit) {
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
