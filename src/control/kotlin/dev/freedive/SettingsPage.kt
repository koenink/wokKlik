package dev.freedive

import android.provider.Settings
import android.os.Build

// Only Android's built-in display intents. Never accept a component, URI or permission from a model.
internal enum class SettingsPage(val tool: String, val action: String, val label: Int) {
    GENERAL("settings", Settings.ACTION_SETTINGS, R.string.page_general),
    WIFI("wifi", Settings.ACTION_WIFI_SETTINGS, R.string.page_wifi),
    NETWORK("network", Settings.ACTION_WIRELESS_SETTINGS, R.string.page_network),
    BLUETOOTH("bluetooth", Settings.ACTION_BLUETOOTH_SETTINGS, R.string.page_bluetooth),
    DISPLAY("display", Settings.ACTION_DISPLAY_SETTINGS, R.string.page_display),
    SOUND("sound", Settings.ACTION_SOUND_SETTINGS, R.string.page_sound),
    BATTERY("battery", Settings.ACTION_BATTERY_SAVER_SETTINGS, R.string.page_battery),
    STORAGE("storage", Settings.ACTION_INTERNAL_STORAGE_SETTINGS, R.string.page_storage),
    APPS("apps", Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS, R.string.page_apps),
    NOTIFICATIONS("notifications", if (Build.VERSION.SDK_INT >= 33) Settings.ACTION_ALL_APPS_NOTIFICATION_SETTINGS else "", R.string.page_notifications),
    LOCATION("location", Settings.ACTION_LOCATION_SOURCE_SETTINGS, R.string.page_location),
    DATE_TIME("date_time", Settings.ACTION_DATE_SETTINGS, R.string.page_date_time),
    LANGUAGE("language", Settings.ACTION_LOCALE_SETTINGS, R.string.page_language),
    KEYBOARD("keyboard", Settings.ACTION_INPUT_METHOD_SETTINGS, R.string.page_keyboard),
    ACCESSIBILITY("accessibility", Settings.ACTION_ACCESSIBILITY_SETTINGS, R.string.page_accessibility),
    NFC("nfc", Settings.ACTION_NFC_SETTINGS, R.string.page_nfc),
    CAST("cast", Settings.ACTION_CAST_SETTINGS, R.string.page_cast),
    PRINT("print", Settings.ACTION_PRINT_SETTINGS, R.string.page_print),
    ABOUT("about", Settings.ACTION_DEVICE_INFO_SETTINGS, R.string.page_about)
}

internal val settingsPageTools = SettingsPage.entries.filter { it.action.isNotBlank() }.joinToString(",") { it.tool }
