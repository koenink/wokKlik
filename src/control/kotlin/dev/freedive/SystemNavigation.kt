package dev.freedive

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent

// Only named navigation actions can reach performGlobalAction.
internal enum class SystemNavigation(val tool: String, val action: Int, val label: Int) {
    HOME("home", AccessibilityService.GLOBAL_ACTION_HOME, R.string.agent_home),
    ALL_APPS("allApps", AccessibilityService.GLOBAL_ACTION_ACCESSIBILITY_ALL_APPS, R.string.agent_all_apps),
    BACK("back", AccessibilityService.GLOBAL_ACTION_BACK, R.string.agent_back),
    HIDE_KEYBOARD("hideKeyboard", AccessibilityService.GLOBAL_ACTION_BACK, R.string.agent_hide_keyboard),
    RECENTS("recents", AccessibilityService.GLOBAL_ACTION_RECENTS, R.string.agent_recents),
    NOTIFICATIONS("notifications", AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS, R.string.agent_notifications),
    QUICK_SETTINGS("quick_settings", AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS, R.string.agent_quick_settings)
}

internal fun Context.homePackage(): String? =
    Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).resolveActivity(packageManager)?.packageName
