package com.stillpoint.app.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.stillpoint.app.core.Backups
import com.stillpoint.app.core.Config
import com.stillpoint.app.data.Store
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.LocalDate

/** Far more than years of history take. A bigger file isn't a backup. */
private const val MAX_BYTES = 2_000_000

private fun write(context: Context, file: Uri, text: String): Boolean = try {
    context.contentResolver.openOutputStream(file, "wt")?.use { it.write(text.toByteArray()) } != null
} catch (_: IOException) {
    false
} catch (_: SecurityException) {
    false
}

private fun read(context: Context, file: Uri): String? = try {
    context.contentResolver.openInputStream(file)?.use { input ->
        val bytes = ByteArray(MAX_BYTES + 1)
        var size = 0
        while (size <= MAX_BYTES) {
            val count = input.read(bytes, size, bytes.size - size)
            if (count <= 0) break
            size += count
        }
        if (size > MAX_BYTES) null else String(bytes, 0, size)
    }
} catch (_: IOException) {
    null
} catch (_: SecurityException) {
    null
}

/** Saves the rules and history to a file the person chooses, and brings them back on a fresh install. */
@Composable
internal fun BackupSection(config: Config) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<String?>(null) }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { file ->
        if (file == null) return@rememberLauncherForActivityResult
        scope.launch {
            val text = Backups.encode(Store.config.value, Store.history.value)
            val saved = withContext(Dispatchers.IO) { write(context, file, text) }
            message = if (saved) "Backup saved." else "The file couldn't be saved. Try another folder."
        }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { file ->
        if (file == null) return@rememberLauncherForActivityResult
        scope.launch {
            val backup = withContext(Dispatchers.IO) { read(context, file)?.let(Backups::decode) }
            message = when {
                backup == null -> "That file isn't a Stillpoint backup."
                Store.restore(backup) -> "Restored. If you blocked adult sites, switch that on again in Protect."
                else -> "Something is set up already, so nothing was changed."
            }
        }
    }
    fun launch(start: () -> Unit) {
        message = null
        try {
            start()
        } catch (_: ActivityNotFoundException) {
            message = "This phone has no app for choosing files."
        }
    }
    Column {
        LinkCard(
            "Back up to a file",
            "Your limits, groups, schedules and history, saved where you choose. Anyone who opens the file can read which apps you use.",
            onClick = { launch { save.launch("stillpoint-backup-${LocalDate.now()}.json") } },
        )
        if (Backups.canRestore(config)) {
            LinkCard(
                "Restore from a file",
                "Brings a backup back. Only possible while nothing is set up, so it can't be a way around your rules.",
                onClick = { launch { open.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) } },
            )
        }
        message?.let { Muted(it, Modifier.padding(horizontal = PageGutter, vertical = 8.dp)) }
    }
}
