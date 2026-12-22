package com.stillpoint.app.service

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri

object Browsers {
    /** Open web links but aren't browsers, and blocking them would break the phone. */
    private val NOT_BROWSERS = setOf("com.google.android.googlequicksearchbox", "com.android.settings")

    /** Apps that open any web link, the way only a browser does. */
    fun installed(context: Context): Set<String> {
        val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")).addCategory(Intent.CATEGORY_BROWSABLE)
        return context.packageManager
            .queryIntentActivities(web, PackageManager.MATCH_ALL or PackageManager.GET_RESOLVED_FILTER)
            // An app for particular sites names them in its filter. A browser names none.
            .filter { it.filter != null && it.filter.countDataAuthorities() == 0 }
            .map { it.activityInfo.packageName }
            .toSet() - NOT_BROWSERS - context.packageName
    }
}
