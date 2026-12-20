package dev.freedive

import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.MediaStore
import android.provider.Settings
import java.time.LocalTime
import java.time.ZoneId

private fun app(category: String) = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, category)

private fun clockIntent(context: Context?): Intent {
    val alarms = Intent(AlarmClock.ACTION_SHOW_ALARMS)
    val packages = context?.packageManager ?: return alarms
    val handler = alarms.resolveActivityInfo(packages, PackageManager.MATCH_DEFAULT_ONLY) ?: return alarms
    val permission = handler.permission ?: return alarms
    if (context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED) return alarms
    // Some clocks require SET_ALARM even to show the list. Open the same app normally.
    return packages.getLaunchIntentForPackage(handler.packageName)
        ?.takeIf { it.component?.packageName == handler.packageName }
        ?: throw ActivityNotFoundException()
}

internal fun WebSearch.browserIntent(): Intent {
    val google = site == SearchSite.GOOGLE
    val base = if (google) "https://www.google.com/search" else "https://www.youtube.com/results"
    val url = Uri.parse(base).buildUpon().appendQueryParameter(if (google) "q" else "search_query", query)
    return Intent(Intent.ACTION_VIEW, url.build()).addCategory(Intent.CATEGORY_BROWSABLE)
}

fun PhoneTask.intent(context: Context? = null): Intent = when (this) {
    is WebSearch -> {
        val google = site == SearchSite.GOOGLE
        val native = Intent(if (google) Intent.ACTION_WEB_SEARCH else Intent.ACTION_SEARCH)
            .setPackage(if (google) "com.google.android.googlequicksearchbox" else "com.google.android.youtube")
            .putExtra(SearchManager.QUERY, query)
        if (context == null || native.resolveActivity(context.packageManager) != null) native
        else browserIntent()
    }
    is MapSearch -> Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=${Uri.encode(place)}"))
    is CalendarDay -> {
        // Local noon avoids midnight daylight saving transitions.
        val noon = date.atTime(LocalTime.NOON).atZone(ZoneId.systemDefault())
        if (noon.toLocalDate() != date) throw ActivityNotFoundException()
        val time = CalendarContract.CONTENT_URI.buildUpon().appendPath("time")
        val uri = ContentUris.appendId(time, noon.toInstant().toEpochMilli()).build()
        Intent(Intent.ACTION_VIEW, uri)
    }
    is Destination -> when (this) {
        Destination.WIFI -> Intent(Settings.ACTION_WIFI_SETTINGS)
        Destination.BLUETOOTH -> Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
        Destination.DISPLAY -> Intent(Settings.ACTION_DISPLAY_SETTINGS)
        Destination.SOUND -> Intent(Settings.ACTION_SOUND_SETTINGS)
        Destination.BATTERY -> Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS)
        Destination.SETTINGS -> Intent(Settings.ACTION_SETTINGS)
        Destination.CAMERA -> Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
        Destination.ALARMS -> clockIntent(context)
        Destination.CALCULATOR -> app(Intent.CATEGORY_APP_CALCULATOR)
        Destination.MAPS -> app(Intent.CATEGORY_APP_MAPS)
        Destination.BROWSER -> app(Intent.CATEGORY_APP_BROWSER)
        Destination.CALENDAR -> app(Intent.CATEGORY_APP_CALENDAR)
        Destination.CONTACTS -> app(Intent.CATEGORY_APP_CONTACTS)
        Destination.FILES -> {
            if (Build.VERSION.SDK_INT < 29) throw ActivityNotFoundException()
            app(Intent.CATEGORY_APP_FILES)
        }
        Destination.GALLERY -> app(Intent.CATEGORY_APP_GALLERY)
        Destination.MUSIC -> app(Intent.CATEGORY_APP_MUSIC)
        Destination.APPS -> Intent(Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS)
        Destination.NETWORK -> Intent(Settings.ACTION_WIRELESS_SETTINGS)
        Destination.STORAGE -> Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)
        Destination.LANGUAGE -> Intent(Settings.ACTION_LOCALE_SETTINGS)
        Destination.DATE_TIME -> Intent(Settings.ACTION_DATE_SETTINGS)
        Destination.ACCESSIBILITY -> Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
    }
}
