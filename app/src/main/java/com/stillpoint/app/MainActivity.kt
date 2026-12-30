package com.stillpoint.app

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stillpoint.app.data.Apps
import com.stillpoint.app.data.InstalledApp
import com.stillpoint.app.data.Store
import com.stillpoint.app.service.GrayscaleController
import com.stillpoint.app.service.OldDeviceOwner
import com.stillpoint.app.service.PrivateDnsCleanup
import com.stillpoint.app.service.StillpointService
import com.stillpoint.app.service.SystemUsage
import com.stillpoint.app.service.hasUsageAccess
import com.stillpoint.app.ui.FocusAppsScreen
import com.stillpoint.app.ui.FocusScreen
import com.stillpoint.app.ui.GRANT_COMMAND
import com.stillpoint.app.ui.GrayscaleScreen
import com.stillpoint.app.ui.LimitsScreen
import com.stillpoint.app.ui.LimitsView
import com.stillpoint.app.ui.PageGutter
import com.stillpoint.app.ui.PauseAppsScreen
import com.stillpoint.app.ui.ScheduleAppsScreen
import com.stillpoint.app.ui.ProtectScreen
import com.stillpoint.app.ui.SettingsScreen
import com.stillpoint.app.ui.SetupState
import com.stillpoint.app.ui.StillpointTheme
import com.stillpoint.app.ui.TodayScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private enum class Tab(val title: String, @DrawableRes val icon: Int) {
    Today("Today", R.drawable.ic_today),
    Focus("Focus", R.drawable.ic_focus),
    Limits("Limits", R.drawable.ic_limits),
    Protect("Protect", R.drawable.ic_protect),
}

/** A page opened from a tab, which Back closes. */
private enum class Page { Grayscale, FocusApps, PauseApps, ScheduleApps, Settings, Setup }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Store.init(this)
        enableEdgeToEdge()
        // Nothing but a starting tab is read from outside, so it doesn't matter who sends it.
        val startTab = if (intent.getBooleanExtra(OPEN_PROTECT, false)) Tab.Protect else Tab.Today
        setContent { StillpointTheme { Root(startTab) } }
    }

    companion object {
        const val OPEN_PROTECT = "open_protect"
    }
}

private fun readSetup(context: Context) = SetupState(
    usageAccess = hasUsageAccess(context),
    canShowStopScreen = Settings.canDrawOverlays(context),
    grayscaleAllowed = GrayscaleController.isPermitted(context),
    grayscaleNeedsComputer = !GrayscaleController.hasModes,
    batteryUnrestricted = context.getSystemService(PowerManager::class.java)
        .isIgnoringBatteryOptimizations(context.packageName),
    developerOptionsOn = Settings.Global.getInt(
        context.contentResolver,
        Settings.Global.DEVELOPMENT_SETTINGS_ENABLED,
        0,
    ) == 1,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Root(startTab: Tab) {
    val context = LocalContext.current
    var tab by rememberSaveable { mutableStateOf(startTab) }
    var page by rememberSaveable { mutableStateOf<Page?>(null) }
    var scheduleId by rememberSaveable { mutableStateOf("") }
    var limitsView by rememberSaveable { mutableStateOf(LimitsView.Apps) }
    var editingGroup by remember { mutableStateOf(false) }
    var setup by remember { mutableStateOf(readSetup(context)) }
    var resumes by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        resumes++
        setup = readSetup(context)
        StillpointService.start(context)
        onPauseOrDispose { }
    }

    val config by Store.config.collectAsStateWithLifecycle()
    val ledger by Store.ledger.collectAsStateWithLifecycle()
    val history by Store.history.collectAsStateWithLifecycle()
    val usage = ledger.forDay(Store.today()).usageMs
    // Reloads on every return, so an app installed meanwhile shows up.
    val apps by produceState<List<InstalledApp>?>(initialValue = null, resumes) {
        value = withContext(Dispatchers.Default) { Apps.loadLaunchable(context) }
    }

    // Counted in today's total, so Today lists them too, though they can't be given a limit.
    val unlistedPackages = apps?.let { loaded -> usage.keys - loaded.map { it.pkg }.toSet() }.orEmpty()
    val unlisted by produceState(emptyList<InstalledApp>(), unlistedPackages) {
        value = withContext(Dispatchers.Default) { Apps.loadUnlisted(context, unlistedPackages) }
    }

    // Fills in time used while Stillpoint wasn't running, from Android's own usage record.
    LaunchedEffect(resumes, setup.usageAccess) {
        withContext(Dispatchers.Default) { SystemUsage.refresh(context) }
    }

    LaunchedEffect(resumes) {
        // Here too, since the service that counts time doesn't run without usage access.
        Store.endAdultBlockIfDue()
        OldDeviceOwner.release(context)
        PrivateDnsCleanup.run(context)
        StillpointService.start(context)
    }
    BackHandler(enabled = page != null || tab != Tab.Today) {
        if (page != null) page = null else tab = Tab.Today
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .systemBarsPadding()
            .imePadding(),
    ) {
        val nudge = when {
            page == Page.Settings || page == Page.Setup -> null
            !setup.usageAccess || !setup.canShowStopScreen -> "Limits and grayscale are off. Finish setup"
            page == Page.Grayscale && !setup.grayscaleAllowed && setup.grayscaleNeedsComputer -> "Grayscale needs one more step"
            else -> null
        }
        if (nudge != null) SetupNudge(nudge, onClick = { page = Page.Setup })

        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (val open = page) {
                null -> when (tab) {
                    Tab.Today -> TodayScreen(
                        apps,
                        unlisted,
                        config,
                        usage,
                        history,
                        onOpenSettings = { page = Page.Settings },
                        onOpenApps = {
                            limitsView = LimitsView.Apps
                            tab = Tab.Limits
                        },
                        onOpenGroups = {
                            limitsView = LimitsView.Groups
                            tab = Tab.Limits
                        },
                    )
                    Tab.Focus -> FocusScreen(
                        config,
                        onOpenSettings = { page = Page.Settings },
                        onOpenFocusApps = { page = Page.FocusApps },
                        onOpenPauseApps = { page = Page.PauseApps },
                        onOpenScheduleApps = {
                            scheduleId = it
                            page = Page.ScheduleApps
                        },
                    )
                    Tab.Limits -> LimitsScreen(
                        view = limitsView,
                        onViewChange = { limitsView = it },
                        apps = apps,
                        config = config,
                        usage = usage,
                        editingGroup = editingGroup,
                        onEditingGroupChange = { editingGroup = it },
                        onOpenSettings = { page = Page.Settings },
                    )
                    Tab.Protect -> ProtectScreen(
                        config,
                        usage,
                        onOpenSettings = { page = Page.Settings },
                        onOpenGrayscale = { page = Page.Grayscale },
                    )
                }
                Page.Grayscale -> GrayscaleScreen(
                    apps,
                    config,
                    needsAccess = !setup.grayscaleAllowed && !setup.grayscaleNeedsComputer,
                    onOpenAccess = { GrayscaleController.openAccessSettings(context) },
                    onBack = { page = null },
                )
                Page.FocusApps -> FocusAppsScreen(apps, config, onBack = { page = null })
                Page.ScheduleApps -> ScheduleAppsScreen(scheduleId, apps, config, onBack = { page = null })
                Page.PauseApps -> PauseAppsScreen(apps, config, onBack = { page = null })
                Page.Settings, Page.Setup -> SettingsScreen(
                    setup = setup,
                    config = config,
                    showSetup = open == Page.Setup,
                    onBack = { page = null },
                    versionName = context.packageManager
                        .getPackageInfo(context.packageName, 0).versionName.orEmpty(),
                    onOpenUsageAccess = {
                        context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                    },
                    onOpenDisplayOver = {
                        context.startActivity(
                            Intent(
                                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.parse("package:${context.packageName}"),
                            ),
                        )
                    },
                    onOpenGrayscaleAccess = { GrayscaleController.openAccessSettings(context) },
                    onOpenAppInfo = {
                        context.startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")),
                        )
                    },
                    onOpenDeveloperOptions = {
                        context.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
                    },
                    onCopyCommand = { copyToClipboard(context, GRANT_COMMAND) },
                    onOpenPrivacyPolicy = { openWebPage(context, PRIVACY_POLICY) },
                )
            }
        }

        // Tabs give way to the keyboard, and to the group editor so unsaved edits aren't lost.
        if (page == null && !editingGroup && !WindowInsets.isImeVisible) TabBar(tab, onSelect = { tab = it })
    }
}

@Composable
private fun SetupNudge(text: String, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .background(colors.primaryContainer)
            .clickable(onClick = onClick)
            .padding(horizontal = PageGutter, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelLarge,
            color = colors.onPrimaryContainer,
        )
    }
}

@Composable
private fun TabBar(selected: Tab, onSelect: (Tab) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp).selectableGroup()) {
        Tab.entries.forEach { tab ->
            val active = tab == selected
            Column(
                Modifier
                    .weight(1f)
                    .clip(MaterialTheme.shapes.medium)
                    .selectable(active, role = Role.Tab, onClick = { onSelect(tab) })
                    .padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier
                        .clip(CircleShape)
                        .background(if (active) colors.primaryContainer else Color.Transparent)
                        .padding(horizontal = 20.dp, vertical = 4.dp),
                ) {
                    Icon(
                        painterResource(tab.icon),
                        contentDescription = null,
                        tint = if (active) colors.onPrimaryContainer else colors.onSurfaceVariant,
                    )
                }
                Text(
                    tab.title,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (active) colors.onBackground else colors.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

private const val PRIVACY_POLICY = "https://github.com/jayant-baid/stillpoint/blob/main/docs/privacy-policy.md"

/** Opens in the browser, since Stillpoint has no internet access of its own. */
private fun openWebPage(context: Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (_: ActivityNotFoundException) {
        copyToClipboard(context, url)
    }
}

internal fun copyToClipboard(context: Context, text: String) {
    context.getSystemService(ClipboardManager::class.java)
        .setPrimaryClip(ClipData.newPlainText("Stillpoint", text))
}
