package com.example.ilauncher

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import java.text.Collator
import java.util.Locale

/** One launchable app on the home screen. */
class AppEntry(
    var label: String,
    val packageName: String,
    val className: String,
    var category: Int = ApplicationInfo.CATEGORY_UNDEFINED,
    val firstInstallTime: Long = 0L,
    /** Package last-update stamp; versions the disk icon cache. */
    val lastUpdateTime: Long = 0L,
) {
    fun launchIntent(): Intent = Intent(Intent.ACTION_MAIN).apply {
        component = ComponentName(packageName, className)
        addCategory(Intent.CATEGORY_LAUNCHER)
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
    }
}

object AppLoader {

    /** All launchable apps, sorted by label (locale-aware), excluding this app. */
    fun load(context: Context): List<AppEntry> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val collator = Collator.getInstance(Locale.JAPAN)
        return pm.queryIntentActivities(intent, 0)
            .map { ri ->
                val ai = ri.activityInfo
                var installed = 0L
                var updated = 0L
                try {
                    val info = pm.getPackageInfo(ai.packageName, 0)
                    installed = info.firstInstallTime
                    updated = info.lastUpdateTime
                } catch (e: Exception) {
                    // Stamps stay 0; the disk icon cache skips such apps.
                }
                AppEntry(
                    label = ri.loadLabel(pm).toString(),
                    packageName = ai.packageName,
                    className = ai.name,
                    category = ai.applicationInfo?.category ?: ApplicationInfo.CATEGORY_UNDEFINED,
                    firstInstallTime = installed,
                    lastUpdateTime = updated,
                )
            }
            .filter { it.packageName != context.packageName }
            .distinctBy { it.packageName + "/" + it.className }
            .sortedWith(compareBy(collator) { it.label })
    }

    fun loadIcon(context: Context, entry: AppEntry): Drawable? =
        try {
            context.packageManager.getActivityIcon(ComponentName(entry.packageName, entry.className))
        } catch (e: Exception) {
            null
        }

    /** Resolve a generic intent (dialer, browser, ...) to its default app, if any. */
    fun resolveDefault(context: Context, intent: Intent): AppEntry? {
        val pm = context.packageManager
        val ri = pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY) ?: return null
        if (ri.activityInfo.packageName == "android") return null
        return AppEntry(
            label = ri.loadLabel(pm).toString(),
            packageName = ri.activityInfo.packageName,
            className = ri.activityInfo.name,
        )
    }
}
