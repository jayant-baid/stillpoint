package com.stillpoint.app.data

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

data class InstalledApp(
    val pkg: String,
    val label: String,
    val icon: ImageBitmap,
    /** Whether it says it's for social media, video, news or games. */
    val leisure: Boolean = false,
)

object Apps {
    private const val ICON_DP = 40
    private val LEISURE = setOf(
        ApplicationInfo.CATEGORY_SOCIAL,
        ApplicationInfo.CATEGORY_VIDEO,
        ApplicationInfo.CATEGORY_NEWS,
        ApplicationInfo.CATEGORY_GAME,
    )

    /** Everything that changes when an app is updated, or changes its own icon or the language. */
    private data class Source(val activity: String, val apk: String?, val locale: Locale)

    /** Names and icons already drawn. The service keeps the process alive, so reopening is instant. */
    private val drawn = ConcurrentHashMap<String, Pair<Source, InstalledApp>>()

    private fun iconPx(context: Context) = (ICON_DP * context.resources.displayMetrics.density).roundToInt()

    fun homePackages(pm: PackageManager): Set<String> =
        pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
            .map { it.activityInfo.packageName }
            .toSet()

    /** Apps that must keep working no matter what: this app, the home screen and the system UI. */
    fun exemptPackages(context: Context): Set<String> =
        homePackages(context.packageManager) + context.packageName + "com.android.systemui"

    /**
     * Every app in the app drawer, by name. Only new and changed apps are drawn, but the first time
     * is slow enough that it must not run on the main thread.
     */
    suspend fun loadLaunchable(context: Context): List<InstalledApp> = coroutineScope {
        val pm = context.packageManager
        val px = iconPx(context)
        val locale = Locale.getDefault()
        val exempt = exemptPackages(context)
        val apps = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .distinctBy { it.activityInfo.packageName }
            .filter { it.activityInfo.packageName !in exempt }
            .map {
                async {
                    val pkg = it.activityInfo.packageName
                    val source = Source(it.activityInfo.name, it.activityInfo.applicationInfo.sourceDir, locale)
                    drawn[pkg]?.takeIf { (from, _) -> from == source }?.second ?: InstalledApp(
                        pkg = pkg,
                        label = it.loadLabel(pm).toString(),
                        icon = it.loadIcon(pm).toBitmap(px, px).asImageBitmap(),
                        leisure = it.activityInfo.applicationInfo.category in LEISURE,
                    ).also { app -> drawn[pkg] = source to app }
                }
            }
            .awaitAll()
            .sortedBy { it.label.lowercase() }
        drawn.keys.retainAll(apps.map { it.pkg }.toSet())
        apps
    }

    /** Stands for every used app that Android doesn't let Stillpoint look up. */
    const val OTHER = "other"

    /**
     * Name and icon for apps that aren't in the app drawer but were still used, such as Android Auto
     * or the call screen. The rest, and any uninstalled since, share one line. Not for the main thread.
     */
    fun loadUnlisted(context: Context, packages: Set<String>): List<InstalledApp> {
        val pm = context.packageManager
        val px = iconPx(context)
        val known = packages.mapNotNull { pkg ->
            try {
                val info = pm.getApplicationInfo(pkg, 0)
                InstalledApp(pkg, info.loadLabel(pm).toString(), info.loadIcon(pm).toBitmap(px, px).asImageBitmap())
            } catch (_: PackageManager.NameNotFoundException) {
                null
            }
        }
        if (known.size == packages.size) return known
        val icon = pm.defaultActivityIcon.toBitmap(px, px).asImageBitmap()
        return known + InstalledApp(OTHER, "Other apps", icon)
    }
}
