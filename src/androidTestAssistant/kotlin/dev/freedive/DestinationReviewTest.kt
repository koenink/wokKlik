package dev.freedive

import android.content.Intent
import android.view.View
import android.widget.EditText
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class DestinationReviewTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test fun privateReviewCarriesOnlyAKnownDestination() {
        for (destination in Destination.entries) {
            val request = DestinationReview.intent(context, destination)
            val activity = checkNotNull(request.resolveActivityInfo(context.packageManager, 0))
            assertFalse(activity.exported)
            assertEquals(DestinationReview::class.java.name, activity.name)
            assertNull(request.data)
            assertNull(request.clipData)
            assertEquals(setOf("destination"), request.extras?.keySet())
            assertEquals(destination.name, request.getStringExtra("destination"))
        }
    }

    @Test fun publicLauncherIgnoresReviewExtras() {
        val launch = Intent(context, MainActivity::class.java)
            .putExtra("destination", Destination.CAMERA.name)
            .putExtra("confirm", true)
        assertBlank(launch)
        assertBlank(Intent(context, MainActivity::class.java).putExtra("seconds", 120))
        assertBlank(Intent(context, MainActivity::class.java).putExtra("appName", "Notebooks"))
        assertBlank(Intent(context, MainActivity::class.java).putExtra("place", "Tide Park"))
        assertBlank(Intent(context, MainActivity::class.java).putExtra("date", "2027-05-18"))
    }

    @Test fun privatePlaceAndDateReviewsCarryOnlyTheArgumentAndIgnoreHistory() {
        for ((target, key, value) in listOf(
            Triple(MapSearch("北京颐和园东门"), "place", "北京颐和园东门"),
            Triple(CalendarDay(LocalDate.of(2028, 2, 29)), "date", "2028-02-29")
        )) {
            val request = DestinationReview.intent(context, target)
            assertFalse(checkNotNull(request.resolveActivityInfo(context.packageManager, 0)).exported)
            assertNull(request.data)
            assertNull(request.clipData)
            assertEquals(setOf(key), request.extras?.keySet())
            assertEquals(value, request.getStringExtra(key))
            assertBlank(request.addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY))
        }
    }

    @Test fun privateReviewRejectsMixedOrChangedArguments() {
        fun review() = Intent(context, DestinationReview::class.java)
        assertBlank(review().putExtra("place", "Tide Park").putExtra("date", "2027-05-18"))
        assertBlank(review().putExtra("place", "Tide Park").putExtra("seconds", 120))
        assertBlank(review().putExtra("date", "2027-05-18").putExtra("destination", Destination.CAMERA.name))
        assertBlank(review().putExtra("place", "Tide Park").putExtra("appName", "Notebooks"))
        assertBlank(review().putExtra("date", "2027-05-18").putExtra("confirm", true))
        assertBlank(review().putExtra("place", "Tide Park then open Camera"))
        assertBlank(review().putExtra("place", "Tide Park?"))
        assertBlank(review().putExtra("date", "2027-02-29"))
        assertBlank(review().putExtra("date", "2027-05-18."))
    }

    @Test fun appReviewCarriesOnlyTheRequestedName() {
        for ((text, name) in listOf(
            "Launch app Notebooks" to "Notebooks", "启动应用 笔记本" to "笔记本",
            "Please launch app Settings!" to "Settings"
        )) {
            val request = checkNotNull(DestinationReview.appIntent(context, text))
            val activity = checkNotNull(request.resolveActivityInfo(context.packageManager, 0))
            assertFalse(activity.exported)
            assertEquals(DestinationReview::class.java.name, activity.name)
            assertNull(request.data)
            assertNull(request.clipData)
            assertEquals(setOf("appName"), request.extras?.keySet())
            assertEquals(name, request.getStringExtra("appName"))
        }
        val request = checkNotNull(DestinationReview.appIntent(context, "Launch app Notebooks"))
        assertBlank(request.addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY))
    }

    @Test fun appReviewRejectsLabelsAndMalformedOrChainedRequests() {
        for (text in listOf(
            "Notebooks", "Open Notebooks", "启动应用", "Could you launch app Settings?",
            "Launch app Notebooks\n", "Launch app Notebooks then open camera", "启动应用笔记本然后打开相机"
        )) assertNull(text, DestinationReview.appIntent(context, text))
    }

    @Test fun privateTimerReviewCarriesOnlySecondsAndCannotReplayFromHistory() {
        val request = DestinationReview.intent(context, Command.Timer(120))
        val activity = checkNotNull(request.resolveActivityInfo(context.packageManager, 0))
        assertFalse(activity.exported)
        assertEquals(DestinationReview::class.java.name, activity.name)
        assertNull(request.data)
        assertNull(request.clipData)
        assertEquals(setOf("seconds"), request.extras?.keySet())
        assertEquals(120, request.getIntExtra("seconds", 0))
        assertBlank(request.addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY))
    }

    @Test fun restoringAReviewDoesNotRecreateApproval() {
        assertBlank(DestinationReview.intent(context, Destination.WIFI)
            .addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY))
    }

    private fun assertBlank(launch: Intent) {
        val activity = instrumentation.startActivitySync(launch
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        try {
            instrumentation.waitForIdleSync()
            instrumentation.runOnMainSync {
                assertTrue(activity.findViewById<EditText>(R.id.command).text.isEmpty())
                assertFalse(activity.findViewById<View>(R.id.confirm).isEnabled)
            }
        } finally {
            instrumentation.runOnMainSync { activity.finish() }
        }
    }
}
