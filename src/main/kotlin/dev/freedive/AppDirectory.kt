package dev.freedive

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import android.os.UserHandle

internal class AppDirectory(context: Context, private val accepts: (String, String) -> Boolean = ::eligibleApp) {
    private val manager = context.packageManager
    private val self = context.packageName

    @Suppress("DEPRECATION")
    fun entries(): List<LaunchableApp> {
        val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return try {
            manager.queryIntentActivities(query, 0).asSequence()
                .filterNot { it.isInstantAppAvailable }
                .mapNotNull { it.activityInfo }
                .distinctBy { it.packageName to it.name }
                .mapNotNull(::snapshot)
                .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })
                .toList()
        } catch (_: PackageManager.NameNotFoundException) {
            // A package disappeared during the scan.
            emptyList()
        } catch (_: RuntimeException) {
            // Partial results cannot establish a unique match.
            emptyList()
        }
    }

    @Suppress("DEPRECATION")
    private fun snapshot(activity: ActivityInfo): LaunchableApp? {
        val app = activity.applicationInfo ?: return null
        // The query honors runtime overrides. ActivityInfo.enabled is only the manifest default.
        if (activity.packageName == self || !app.enabled || !activity.exported ||
            !activity.permission.isNullOrEmpty() || app.packageName != activity.packageName ||
            app.flags and ApplicationInfo.FLAG_INSTALLED == 0 ||
            app.flags and ApplicationInfo.FLAG_SUSPENDED != 0 ||
            UserHandle.getUserHandleForUid(app.uid) != Process.myUserHandle()) return null

        val label = activity.loadLabel(manager).toString()
        if (!accepts(label, activity.packageName)) return null
        val info = manager.getPackageInfo(activity.packageName, 0)
        if (info.applicationInfo?.uid != app.uid || info.packageName != activity.packageName) return null
        val version = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
        return LaunchableApp(label, info.packageName, activity.name, version, info.lastUpdateTime, app.uid)
    }

    @Suppress("DEPRECATION")
    fun checkedIntent(target: LaunchableApp): Intent? {
        if (entries().singleOrNull { it.label.equals(target.label, ignoreCase = true) } != target) return null
        val component = ComponentName(target.packageName, target.className)
        return try {
            if (snapshot(manager.getActivityInfo(component, 0)) != target) return null
            Intent.makeMainActivity(component).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } catch (_: PackageManager.NameNotFoundException) {
            null
        } catch (_: RuntimeException) {
            null
        }
    }
}
