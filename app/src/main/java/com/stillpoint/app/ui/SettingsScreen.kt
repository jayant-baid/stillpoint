package com.stillpoint.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stillpoint.app.R
import com.stillpoint.app.core.Config
import com.stillpoint.app.core.LimitEngine
import com.stillpoint.app.core.formatResetTime
import com.stillpoint.app.data.Store
import kotlin.math.roundToInt

data class SetupState(
    val usageAccess: Boolean,
    val canShowStopScreen: Boolean,
    val grayscaleAllowed: Boolean,
    val grayscaleNeedsComputer: Boolean,
    val batteryUnrestricted: Boolean,
    val developerOptionsOn: Boolean,
) {
    val stepsLeft: Int
        get() = listOf(usageAccess, canShowStopScreen, grayscaleAllowed, batteryUnrestricted, !developerOptionsOn).count { !it }
}

private const val SETUP_STEPS = 5
private const val RESET_STEP = 15
private const val MINUTES_PER_DAY = 24 * 60
private val ResetPresets = listOf(0, 4 * 60, 6 * 60, 8 * 60)

/** Android files this under a name that sounds like something else, so it needs explaining. */
const val GRAYSCALE_ACCESS =
    "Android calls this Do Not Disturb access. Stillpoint uses it only to turn the screen gray. Your notifications and calls aren't affected."

const val GRANT_COMMAND =
    "adb shell pm grant com.stillpoint.app android.permission.WRITE_SECURE_SETTINGS"

@Composable
fun SettingsScreen(
    setup: SetupState,
    config: Config,
    versionName: String,
    onOpenUsageAccess: () -> Unit,
    onOpenDisplayOver: () -> Unit,
    onOpenGrayscaleAccess: () -> Unit,
    onOpenAppInfo: () -> Unit,
    onOpenDeveloperOptions: () -> Unit,
    onCopyCommand: () -> Unit,
    onOpenPrivacyPolicy: () -> Unit,
    onBack: () -> Unit,
    showSetup: Boolean,
) {
    var pickingReset by remember { mutableStateOf(false) }
    // Moving the reset closer would give a spent limit its time back, so that takes a puzzle.
    var earningReset by remember { mutableStateOf<Int?>(null) }
    // Starts open only when sent here to finish it, or while limits can't work yet.
    var setupOpen by rememberSaveable { mutableStateOf(showSetup || !setup.usageAccess || !setup.canShowStopScreen) }
    LazyColumn(Modifier.fillMaxSize()) {
        item { PageHeader("Settings", onBack = onBack) }

        item {
            SetupHeader(
                stepsLeft = setup.stepsLeft,
                open = setupOpen,
                onToggle = { setupOpen = !setupOpen },
            )
        }
        if (setupOpen) {
            item {
                SetupStep(
                    number = 1,
                    title = "Usage access",
                    done = setup.usageAccess,
                    body = "Needed for limits and grayscale, so Stillpoint knows which app is open. Find Stillpoint in the list and allow it.",
                ) { TextAction("Open usage access settings", onOpenUsageAccess) }
            }
            item {
                SetupStep(
                    number = 2,
                    title = "Stop screen",
                    done = setup.canShowStopScreen,
                    body = "Lets the stop screen open when a limit runs out. Allow Display over other apps for Stillpoint.",
                ) { TextAction("Open display over other apps", onOpenDisplayOver) }
            }
            item {
                SetupStep(
                    number = 3,
                    title = "Grayscale (optional)",
                    done = setup.grayscaleAllowed,
                    body = if (setup.grayscaleNeedsComputer) {
                        "Only for grayscale. Before Android 15, it's only given over USB, once. On OnePlus, Oppo and Realme, first turn on Disable permission monitoring in Developer options and restart. Then run this on a computer:"
                    } else {
                        GRAYSCALE_ACCESS
                    },
                ) {
                    if (setup.grayscaleNeedsComputer) {
                        Text(
                            GRANT_COMMAND,
                            style = MaterialTheme.typography.bodyMedium,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                        TextAction("Copy command", onCopyCommand)
                    } else {
                        TextAction("Allow grayscale", onOpenGrayscaleAccess)
                    }
                }
            }
            item {
                SetupStep(
                    number = 4,
                    title = "Keep it running",
                    done = setup.batteryUnrestricted,
                    body = "Some phones close apps to save battery, and then nothing is counted or stopped. In Stillpoint's app info, open Battery usage and let it run in the background without limits.",
                ) { TextAction("Open app info", onOpenAppInfo) }
            }
            item {
                val finished = setup.usageAccess && setup.canShowStopScreen && setup.grayscaleAllowed
                SetupStep(
                    number = 5,
                    title = "Turn Developer options off",
                    done = !setup.developerOptionsOn,
                    body = if (finished) {
                        "The steps above are done, so you can turn this off now. Doing so also closes the USB debugging connection."
                    } else {
                        "Do this last. It also closes the USB debugging connection."
                    },
                ) {
                    if (finished) TextAction("Open developer options", onOpenDeveloperOptions)
                }
            }
        }

        item { SectionLabel("Limits") }
        item { WarningSwitch(config) }
        item {
            Row(
                Modifier
                    .card(if (config.lockExhausted) null else ({ pickingReset = true }))
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f).padding(end = 16.dp)) {
                    Text("Limits reset at", style = MaterialTheme.typography.bodyLarge)
                    Muted(
                        if (config.lockExhausted) {
                            "The lock is on, so this can't change."
                        } else {
                            "Used up apps stay blocked until this time, even past midnight."
                        },
                    )
                }
                Text(
                    formatResetTime(config.resetMinute).replaceFirstChar { it.uppercase() },
                    style = MaterialTheme.typography.labelLarge,
                    color = if (config.lockExhausted) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                )
            }
        }

        item { SectionLabel("Backup") }
        item { BackupSection(config) }

        item { SectionLabel("Privacy and security") }
        item {
            Column(Modifier.card().fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
                Fact("No internet access", "Stillpoint can't go online at all, and sends nothing.")
                Fact("Stays on this phone", "Your limits and usage are stored only in this app, and are left out of Android's backups. A backup file is made only when you ask.")
                Fact("Accessibility access, only for adult sites", "Optional. It reads the address bar in Chrome, Edge, Brave and JioSphere: not the page, what you type, or what is in any other app. To find a browser in a floating window, it sees which app each open window belongs to.")
                Fact("Grayscale changes only the colour", "It uses Do Not Disturb access, or on older phones a permission given by computer. Notifications stay as they are.")
                Fact("No VPN and no DNS changes", "Your connection isn't touched.")
                Fact("Easy to remove", "Uninstalling removes Stillpoint's permissions and data.")
            }
            TextAction("Privacy policy", onOpenPrivacyPolicy, Modifier.padding(horizontal = PageGutter, vertical = 8.dp))
            Muted("Version $versionName", Modifier.padding(horizontal = PageGutter, vertical = 20.dp))
        }
    }

    if (pickingReset && !config.lockExhausted) {
        ResetTimeSheet(
            current = config.resetMinute,
            onDismiss = { pickingReset = false },
            onSave = {
                if (it != config.resetMinute && LimitEngine.anySpent(config, Store.usageToday())) {
                    earningReset = it
                } else {
                    Store.setResetMinute(it)
                }
                pickingReset = false
            },
        )
    }
    earningReset?.takeIf { !config.lockExhausted }?.let { minute ->
        PuzzleDialog(
            title = "A limit is nearly spent. Change when limits reset?",
            keepLabel = "Keep ${formatResetTime(config.resetMinute)}",
            onSolved = {
                Store.setResetMinute(minute)
                earningReset = null
            },
            onDismiss = { earningReset = null },
        )
    }
}

@Composable
private fun ResetTimeSheet(current: Int, onDismiss: () -> Unit, onSave: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    var minute by remember { mutableIntStateOf(current) }
    BottomSheet(onDismiss) {
        Column(
            Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                "Limits reset at",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.fillMaxWidth(),
            )
            Muted(
                "For all apps and groups. Time already used today is kept.",
                Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 12.dp),
            )
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    formatResetTime(minute).replaceFirstChar { it.uppercase() },
                    style = MaterialTheme.typography.headlineLarge,
                    modifier = Modifier.weight(1f),
                )
                // The slider gets close in 15 minute jumps; these reach any exact minute.
                TextAction("-1m", {
                    minute = (minute - 1 + MINUTES_PER_DAY) % MINUTES_PER_DAY
                }, Modifier.padding(end = 20.dp))
                TextAction("+1m", { minute = (minute + 1) % MINUTES_PER_DAY })
            }
            Slider(
                value = minute.toFloat(),
                onValueChange = { minute = it.roundToInt() },
                valueRange = 0f..(MINUTES_PER_DAY - RESET_STEP).toFloat(),
                steps = MINUTES_PER_DAY / RESET_STEP - 2,
                colors = sliderColors(),
            )
            Row(
                Modifier.fillMaxWidth().padding(bottom = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ResetPresets.forEach { preset ->
                    val active = preset == minute
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(MaterialTheme.shapes.small)
                            .background(if (active) colors.primary else colors.surfaceVariant)
                            .clickable { minute = preset }
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            formatResetTime(preset).replace(":00", "").replaceFirstChar { it.uppercase() },
                            style = MaterialTheme.typography.labelLarge,
                            color = if (active) colors.onPrimary else colors.onBackground,
                        )
                    }
                }
            }
            InkButton("Save", { onSave(minute) })
            TextAction("Cancel", onDismiss, Modifier.padding(top = 4.dp))
        }
    }
}

@Composable
private fun SetupHeader(stepsLeft: Int, open: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier
            .card()
            .clickable(onClickLabel = if (open) "Hide setup steps" else "Show setup steps", onClick = onToggle)
            .fillMaxWidth()
            .padding(20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Setup", style = MaterialTheme.typography.bodyLarge)
            Muted(
                when (stepsLeft) {
                    0 -> "All done"
                    1 -> "1 step left"
                    else -> "$stepsLeft steps left"
                },
            )
        }
        Icon(
            painterResource(R.drawable.ic_chevron),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.rotate(if (open) -90f else 90f),
        )
    }
}

@Composable
private fun SetupStep(
    number: Int,
    title: String,
    done: Boolean,
    body: String,
    content: @Composable () -> Unit,
) {
    Column(Modifier.listRow(number - 1, SETUP_STEPS).fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("$number  $title", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(
                if (done) "Done" else "To do",
                style = MaterialTheme.typography.labelLarge,
                color = if (done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (!done) {
            Muted(body, Modifier.padding(top = 4.dp))
            content()
        }
    }
}

@Composable
private fun Fact(title: String, body: String) {
    Column(Modifier.padding(vertical = 8.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        Muted(body)
    }
}
