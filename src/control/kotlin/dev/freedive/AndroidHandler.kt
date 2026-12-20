package dev.freedive

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.os.Process
import android.os.UserHandle
import android.provider.Telephony
import androidx.core.net.toUri

internal enum class AndroidHandler(val destination: Destination? = null, val custom: (() -> Intent)? = null) {
    CAMERA(Destination.CAMERA),
    BROWSER(Destination.BROWSER),
    CALCULATOR(Destination.CALCULATOR),
    CALENDAR(Destination.CALENDAR),
    CONTACTS(Destination.CONTACTS),
    EMAIL(custom = { Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_EMAIL) }),
    FILES(Destination.FILES),
    GALLERY(Destination.GALLERY),
    MAPS(Destination.MAPS),
    MESSAGING(custom = { Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MESSAGING) }),
    MUSIC(Destination.MUSIC)
}

internal val AndroidHandler.tool get() = name.lowercase()
internal fun AndroidHandler.intent() = destination?.intent() ?: requireNotNull(custom).invoke()

// Check the role the model chose. Never use these names to select a route.
internal fun AndroidHandler.isNamedIn(goal: String): Boolean {
    if (goal.supplies(tool)) return true
    val role = destination ?: return false
    return goal.supplies(role.title) || goal.supplies(role.chineseName) || role.aliases.any(goal::supplies)
}

internal val androidHandlerTools = AndroidHandler.entries.joinToString(",") { it.tool }

private fun Context.resolvedActivity(intent: Intent): ActivityInfo? {
    val flags = if (intent.component == null) PackageManager.MATCH_DEFAULT_ONLY else 0
    val info = packageManager.resolveActivity(intent, flags)?.activityInfo ?: return null
    val owner = info.applicationInfo ?: return null
    if (!info.enabled || !info.exported || !info.permission.isNullOrEmpty() || !owner.enabled ||
        !controlApp(info.packageName, packageName) || owner.packageName != info.packageName ||
        UserHandle.getUserHandleForUid(owner.uid) != Process.myUserHandle()) return null

    // A chooser returned by Android is not one of the matching activities.
    if (intent.component == null) {
        val matches = packageManager.queryIntentActivities(intent, flags)
        if (matches.none { it.activityInfo?.packageName == info.packageName && it.activityInfo.name == info.name }) return null
    }
    return info
}

internal fun Context.defaultLaunch(
    handler: AndroidHandler, apps: List<LaunchableApp>, goal: String, verifyRoleName: Boolean = false
): AgentLaunch? {
    val request = handler.intent()
    val category = request.selector ?: request
    val candidate = resolvedActivity(category)
    // The browser probe is only a query. No URL is ever opened.
    val preferred = when (handler) {
        AndroidHandler.BROWSER -> resolvedActivity(
            Intent(Intent.ACTION_VIEW, "https://".toUri()).addCategory(Intent.CATEGORY_BROWSABLE)
        )?.packageName
        AndroidHandler.MESSAGING -> Telephony.Sms.getDefaultSmsPackage(this)
        else -> null
    }
    val destination = preferred ?: candidate?.packageName ?: return null
    val app = apps.singleOrNull { it.packageName == destination } ?: return null
    if (apps.uniqueApp(app.label) != app) return null

    val intent = if (preferred != null) {
        val launch = Intent.makeMainActivity(ComponentName(app.packageName, app.className))
        if (resolvedActivity(launch)?.applicationInfo?.uid != app.uid) return null
        launch
    } else {
        if (candidate == null || candidate.applicationInfo?.uid != app.uid) return null
        category.setClassName(candidate.packageName, candidate.name)
    }
    val role = handler == AndroidHandler.BROWSER || handler == AndroidHandler.MESSAGING
    val conflicting = role && (preferred == null || candidate != null && candidate.packageName != preferred)
    val roleNamed = verifyRoleName && handler.isNamedIn(goal) && apps.none { it != app && goal.supplies(it.label) }
    val decision = if (!conflicting && (goal.supplies(app.label) || roleNamed)) Decision.DIRECT else Decision.REVIEW
    return AgentLaunch(app.label, app.packageName, decision, intent, app, handler = handler, resolvedRole = !conflicting)
}
