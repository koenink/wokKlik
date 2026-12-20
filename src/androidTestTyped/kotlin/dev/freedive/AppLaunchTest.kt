package dev.freedive

import android.app.Dialog
import android.content.Intent
import android.widget.EditText
import android.widget.TextView
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.Condition
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

@SdkSuppress(minSdkVersion = 31)
class AppLaunchTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(instrumentation)
    private val context = instrumentation.targetContext
    private val app = context.packageName
    private val query = By.res(app, "app_query")
    private val fixture by lazy {
        val entries = AppDirectory(context).entries()
        entries.first { it.isCurrent(entries) && it.packageName in setOf(
            "com.android.deskclock", "com.google.android.deskclock", "com.android.calculator2", "com.google.android.calculator"
        ) }.packageName
    }
    private lateinit var activity: MainActivity
    private val command get() = activity.findViewById<EditText>(R.id.command)
    private val confirm get() = activity.findViewById<TextView>(R.id.confirm)

    @Before fun launch() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("guide") == "true")
        check(device.executeShellCommand("getprop ro.boot.qemu").trim() == "1")
        val intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        activity = instrumentation.startActivitySync(intent) as MainActivity
        instrumentation.waitForIdleSync()
    }

    @After fun close() {
        if (::activity.isInitialized) onMain { activity.finish() }
    }

    private fun onMain(block: () -> Unit) {
        instrumentation.runOnMainSync { block() }
        instrumentation.waitForIdleSync()
    }

    private fun tap(id: Int) {
        val button = activity.findViewById<TextView>(id)
        assertTrue(button.isEnabled && button.isShown)
        assertTrue(button.performClick())
    }

    private fun visible(selector: BySelector) =
        checkNotNull(device.wait(Until.findObject(selector), 8000)) { "Missing $selector" }

    @Test fun filteringByPackageCannotDisambiguateTwoAppsWithTheSameName() {
        val first = LaunchableApp("Harbor", "sample.first", "sample.First", 1, 10, 10100)
        val second = first.copy(label = "HARBOR", packageName = "sample.second", className = "sample.Second")
        val unique = first.copy(label = "Pier", packageName = "sample.third", className = "sample.Third")
        var choice: LaunchableApp? = null
        lateinit var dialog: Dialog
        onMain {
            dialog = appPicker(activity, listOf(first, second, unique)) { choice = it }
            dialog.show()
        }
        try {
            visible(query).text = first.packageName
            val other = By.res(app, "app_row").textContains(second.packageName)
            assertTrue(device.wait(Until.gone(other), 5000))
            val duplicate = visible(By.res(app, "app_row").textContains(first.packageName))
            val field = visible(query).visibleBounds
            assertTrue("Filtered apps should start below the field",
                duplicate.visibleBounds.top - field.bottom < field.height())
            assertFalse(duplicate.isEnabled)
            duplicate.click()
            onMain {
                assertNull(choice)
                assertTrue(dialog.isShowing)
            }
            visible(query).text = "pier"
            visible(By.res(app, "app_row").textContains(unique.packageName)).click()
            assertTrue(device.wait(Until.gone(query), 5000))
            onMain { assertSame(unique, choice) }
        } finally {
            onMain { dialog.dismiss() }
        }
    }

    @Test fun controlCharactersNeverFallThroughToAndroidSettings() {
        onMain {
            for (separator in '\u001c'..'\u001f') {
                command.setText("Launch ${separator}app settings")
                tap(R.id.preview)
                assertFalse(confirm.isEnabled)
            }
        }
    }

    private fun openAndCloseNotifications() {
        fun focus(value: Boolean) = Condition<UiDevice, Boolean> {
            var focused = false
            onMain { focused = activity.hasWindowFocus() }
            focused == value
        }
        try {
            assertTrue(device.openNotification())
            assertTrue(device.wait(focus(false), 5000))
        } finally {
            device.executeShellCommand("cmd statusbar collapse")
        }
        assertTrue(device.wait(focus(true), 5000))
    }

    @Test fun openingNotificationsRevokesApprovalEvenIfTheActivityStaysResumed() {
        val target = AppDirectory(context).entries().single { it.packageName == fixture }
        onMain {
            command.setText(activity.getString(R.string.launch_app, target.label))
            tap(R.id.preview)
        }
        visible(By.res(app, "confirm").enabled(true))
        openAndCloseNotifications()
        onMain { assertFalse(confirm.isEnabled) }
        assertFalse(device.hasObject(By.pkg(fixture)))
    }

    @Test fun losingFocusRevokesALookupOffer() {
        val suggestion = By.res(app, "suggestion")
        onMain {
            command.setText("Open Field Notes")
            tap(R.id.preview)
        }
        visible(suggestion)
        openAndCloseNotifications()
        onMain {
            val lookup = activity.findViewById<TextView>(R.id.suggestion)
            assertFalse(lookup.isShown)
            assertFalse(lookup.performClick())
            assertFalse(confirm.isEnabled)
        }
    }

    @Test fun combinedRequestsCannotOfferLookupOrStartAnAppCheck() {
        onMain {
            val lookup = activity.findViewById<TextView>(R.id.suggestion)
            val status = activity.findViewById<TextView>(R.id.status)
            command.setText("Open Notebooks")
            tap(R.id.preview)
            assertTrue(lookup.isShown)
            for ((text, reason) in listOf(
                "Open a private tab in Chrome" to R.string.no_match,
                "Open Chrome in incognito" to R.string.no_match,
                "Open camera to take a video" to R.string.no_match,
                "Open Camera to record a short video" to R.string.no_match,
                "Open Camera to take two photos" to R.string.no_match,
                "Launch app Camera to capture 3 pictures" to R.string.app_missing,
                "打开地图搜咖啡店" to R.string.no_match,
                "Open the browser in a new private tab" to R.string.no_match,
                "打开相机给我拍张照" to R.string.no_match,
                "打开地图搜一下附近的地铁站" to R.string.no_match,
                "Launch app Browser in a private window" to R.string.app_missing,
                "启动应用地图搜一下公园" to R.string.app_missing,
                "Open Notebooks timer five minutes" to R.string.no_match,
                "打开笔记本同时设一个两分钟的计时器" to R.string.no_match,
                "Open Notebooks as well as Photos" to R.string.no_match,
                "打开笔记本还有相机" to R.string.no_match,
                "Open Notebooks plus Camera" to R.string.no_match,
                "启动应用笔记本还有相机" to R.string.app_missing,
                "Launch app Notebooks plus Camera" to R.string.app_missing,
                "Launch app Notebooks timer for five minutes" to R.string.app_missing,
                "启动应用笔记本同时设一个两分钟的计时器" to R.string.app_missing
            )) {
                command.setText(text)
                tap(R.id.preview)
                assertFalse(text, lookup.isShown)
                assertFalse(text, confirm.isEnabled)
                assertEquals(text, activity.getString(reason), status.text.toString())
            }
        }
    }

    @Test fun ordinaryNamesOfferLookupWithoutAuthorizingAnApp() {
        val lookup = activity.findViewById<TextView>(R.id.suggestion)
        onMain {
            for (text in listOf("Open Ti", "Open Notebooks then camera", "打开笔记本和相机",
                    "Open Notebooks\n", "Where is Notebooks?", "Open Freedive Tools")) {
                command.setText(text)
                tap(R.id.preview)
                assertFalse(text, lookup.isShown)
                assertFalse(text, confirm.isEnabled)
            }
            command.setText("Open Field Notes")
            tap(R.id.preview)
            assertTrue(lookup.isShown)
            assertFalse(confirm.isEnabled)
        }
        assertFalse(device.hasObject(By.pkg(fixture)))
    }

    @Test fun onlyConfirmationOpensTheSelectedApp() {
        val entries = AppDirectory(context).entries()
        val target = entries.single { it.packageName == fixture }
        assertEquals(target, resolveApp(target.label, entries))
        val request = activity.getString(R.string.launch_app, target.label)
        val question = activity.getString(R.string.app_question, target.label, fixture)

        fun checkPreview() {
            visible(By.res(app, "confirm").enabled(true))
            onMain {
                assertEquals(request, command.text.toString())
                assertEquals(question, activity.findViewById<TextView>(R.id.status).text.toString())
                assertTrue(confirm.isEnabled)
            }
            assertFalse(device.hasObject(By.pkg(fixture)))
        }

        onMain { tap(R.id.apps) }
        visible(query).text = "missing fixture app"
        visible(By.pkg(app).text(activity.getString(R.string.app_empty)))
        visible(query).text = target.label.lowercase()
        visible(By.res(app, "app_row").textContains(fixture)).click()
        assertTrue(device.wait(Until.gone(query), 5000))
        checkPreview()
        onMain {
            command.append(" edited")
            assertFalse(confirm.isEnabled)
            command.setText(request)
            tap(R.id.preview)
        }
        checkPreview()
        onMain {
            tap(R.id.stop)
            assertFalse(confirm.isEnabled)
            command.setText(request)
            tap(R.id.preview)
        }
        checkPreview()
        onMain { tap(R.id.confirm) }
        visible(By.pkg(fixture))
        assertEquals(fixture, device.currentPackageName)
        onMain { assertFalse(confirm.isEnabled) }
    }
}
