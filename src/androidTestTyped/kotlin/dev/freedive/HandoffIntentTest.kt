package dev.freedive

import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.ContentUris
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.Settings
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class HandoffIntentTest {
    @Test fun clockNeedsNoAlarmPermissionAndStaysInTheSameApp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val packages = context.packageManager
        val handler = Intent(AlarmClock.ACTION_SHOW_ALARMS)
            .resolveActivityInfo(packages, PackageManager.MATCH_DEFAULT_ONLY)
        val permission = handler?.permission
        val intent = Destination.ALARMS.intent(context)
        if (permission != null && context.checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) {
            assertEquals(Intent.ACTION_MAIN, intent.action)
            assertEquals(handler.packageName, intent.component?.packageName)
        } else {
            assertEquals(AlarmClock.ACTION_SHOW_ALARMS, intent.action)
        }
        assertNull(intent.extras)
    }

    @Test fun searchesSendOnlyTheQueryToTheRequestedApp() {
        for ((site, action, pkg) in listOf(
            Triple(SearchSite.GOOGLE, Intent.ACTION_WEB_SEARCH, "com.google.android.googlequicksearchbox"),
            Triple(SearchSite.YOUTUBE, Intent.ACTION_SEARCH, "com.google.android.youtube")
        )) {
            val intent = WebSearch(site, "Moon jellyfish").intent()
            assertEquals(action, intent.action)
            assertEquals(pkg, intent.`package`)
            assertEquals(setOf(SearchManager.QUERY), intent.extras?.keySet())
            assertEquals("Moon jellyfish", intent.getStringExtra(SearchManager.QUERY))
            assertNull(intent.data)
        }
    }

    @Test fun mapSearchEncodesOnlyTheApprovedPlace() {
        for (place in listOf("Tide Park", "潮汐公园 2", "北京颐和园东门", "内蒙古呼和浩特")) {
            val intent = MapSearch(place).intent()
            assertEquals(Intent.ACTION_VIEW, intent.action)
            val uri = requireNotNull(intent.data)
            assertEquals("geo", uri.scheme)
            assertEquals("0,0?q=$place", uri.schemeSpecificPart)
            assertEquals("0,0?q=${android.net.Uri.encode(place)}", uri.encodedSchemeSpecificPart)
            assertNull(uri.fragment)
            assertNull(intent.extras)
            assertEquals(0, intent.flags)
        }
    }

    @Test fun theBrowserReceivesTheSameSearchWithExactlyOneParameter() {
        for ((site, host, key) in listOf(
            Triple(SearchSite.GOOGLE, "www.google.com", "q"),
            Triple(SearchSite.YOUTUBE, "www.youtube.com", "search_query")
        )) {
            val topic = "sea birds & coral #礁"
            val intent = WebSearch(site, topic).browserIntent()
            val uri = requireNotNull(intent.data)
            assertEquals("https", uri.scheme)
            assertEquals(host, uri.host)
            assertEquals(setOf(key), uri.queryParameterNames)
            assertEquals(topic, uri.getQueryParameter(key))
            assertNull(uri.fragment)
            assertNull(intent.extras)
        }
    }

    @Test fun calendarViewsTheRequestedLocalDay() {
        for (day in listOf("2027-03-14", "2027-11-07", "2028-02-29")) {
            val date = LocalDate.parse(day)
            val intent = CalendarDay(date).intent()
            val uri = requireNotNull(intent.data)
            assertEquals(Intent.ACTION_VIEW, intent.action)
            val millis = ContentUris.parseId(uri)
            assertEquals("${CalendarContract.CONTENT_URI}/time/$millis", uri.toString())
            val local = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())
            assertEquals(date, local.toLocalDate())
            assertEquals(12, local.hour)
            assertNull(intent.extras)
            assertEquals(0, intent.flags)
        }
    }

    @Test fun appSelectorsNeverAskTheUserToPickData() {
        val categories = mapOf(
            Destination.CALENDAR to Intent.CATEGORY_APP_CALENDAR,
            Destination.CONTACTS to Intent.CATEGORY_APP_CONTACTS,
            Destination.GALLERY to Intent.CATEGORY_APP_GALLERY,
            Destination.MUSIC to Intent.CATEGORY_APP_MUSIC
        )
        for ((destination, category) in categories) assertSelector(destination, category)
        if (Build.VERSION.SDK_INT >= 29) {
            assertSelector(Destination.FILES, Intent.CATEGORY_APP_FILES)
        } else {
            assertThrows(ActivityNotFoundException::class.java) { Destination.FILES.intent() }
        }
    }

    private fun assertSelector(destination: Destination, category: String) {
        val intent = destination.intent()
        assertEquals(Intent.ACTION_MAIN, intent.action)
        val selector = requireNotNull(intent.selector)
        assertEquals(Intent.ACTION_MAIN, selector.action)
        assertEquals(setOf(category), selector.categories)
        assertNull(intent.data)
        assertNull(intent.extras)
    }

    @Test fun settingsAndAlarmsOnlyRequestNavigation() {
        val actions = mapOf(
            Destination.APPS to Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS,
            Destination.BATTERY to Settings.ACTION_BATTERY_SAVER_SETTINGS,
            Destination.NETWORK to Settings.ACTION_WIRELESS_SETTINGS,
            Destination.STORAGE to Settings.ACTION_INTERNAL_STORAGE_SETTINGS,
            Destination.LANGUAGE to Settings.ACTION_LOCALE_SETTINGS,
            Destination.DATE_TIME to Settings.ACTION_DATE_SETTINGS,
            Destination.ACCESSIBILITY to Settings.ACTION_ACCESSIBILITY_SETTINGS,
            Destination.ALARMS to AlarmClock.ACTION_SHOW_ALARMS
        )
        for ((destination, action) in actions) {
            val intent = destination.intent()
            assertEquals(action, intent.action)
            assertNull(intent.data)
            assertNull(intent.extras)
        }
    }
}
