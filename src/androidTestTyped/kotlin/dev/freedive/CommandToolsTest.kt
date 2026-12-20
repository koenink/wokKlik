package dev.freedive

import android.content.Intent
import android.view.View
import android.view.inspector.WindowInspector
import android.widget.CheckBox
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class CommandToolsTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(instrumentation)
    private val app = instrumentation.targetContext.packageName
    private val argument = By.res(app, "argument")
    private lateinit var activity: MainActivity
    private val chinese get() = activity.resources.configuration.locales[0].language == "zh"
    private val command get() = activity.findViewById<EditText>(R.id.command)
    private val confirm get() = label(R.id.confirm)

    @Before fun launch() {
        val intent = Intent(instrumentation.targetContext, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        activity = instrumentation.startActivitySync(intent) as MainActivity
        instrumentation.waitForIdleSync()
    }

    @After fun close() {
        instrumentation.runOnMainSync { activity.finish() }
    }

    private fun onMain(block: () -> Unit) {
        instrumentation.runOnMainSync { block() }
        instrumentation.waitForIdleSync()
    }

    private fun label(id: Int) = activity.findViewById<TextView>(id)

    private fun tap(id: Int) {
        val button = label(id)
        assertTrue(button.isEnabled && button.isShown)
        assertTrue(button.performClick())
    }

    private fun status(id: Int, vararg args: String) {
        assertEquals(activity.getString(id, *args), label(R.id.status).text.toString())
    }

    @Test fun commonDestinationNamesPreviewTheFixedPageAndStopRevokesIt() = onMain {
        for ((request, target) in listOf(
            "Open my alarms" to Destination.ALARMS,
            "Open the Contacts app" to Destination.CONTACTS,
            "Open my web browser" to Destination.BROWSER,
            "Open the battery saver settings" to Destination.BATTERY,
            "打开 Wi-Fi 设置。" to Destination.WIFI,
            "打开手机设置" to Destination.SETTINGS,
            "打开系统设置里的应用管理" to Destination.APPS,
            "打开系统语言设置" to Destination.LANGUAGE,
            "启动计算器" to Destination.CALCULATOR
        )) {
            command.setText(request)
            tap(R.id.preview)
            status(R.string.handoff_question, target.displayName(activity))
            assertTrue(confirm.isEnabled)
            assertFalse(label(R.id.suggestion).isShown)
            tap(R.id.stop)
            assertFalse(confirm.isEnabled)
        }
    }

    @Test fun bareChineseTogglesCannotPreviewOrOfferAnApp() = onMain {
        for ((request, target) in listOf(
            "打开蓝牙设置" to Destination.BLUETOOTH,
            "请打开 Wi-Fi 设置" to Destination.WIFI,
            "Open Bluetooth" to Destination.BLUETOOTH,
            "Open Wi-Fi" to Destination.WIFI
        )) {
            command.setText(request)
            tap(R.id.preview)
            status(R.string.handoff_question, target.displayName(activity))
            assertTrue(request, confirm.isEnabled)
        }
        for (request in listOf("打开蓝牙", "请打开 Wi-Fi", "打开无线网络", "打开省电模式")) {
            command.setText(request)
            tap(R.id.preview)
            assertFalse(request, confirm.isEnabled)
            assertFalse(request, label(R.id.suggestion).isShown)
            status(R.string.no_match)
        }
    }

    private fun visible(selector: BySelector) =
        checkNotNull(device.wait(Until.findObject(selector), 5000)) { "Missing $selector" }

    private fun enterArgument(value: String, error: Int? = null) {
        val message = By.res(app, "argument_error")
        visible(argument).text = value
        assertTrue(device.wait(Until.gone(message), 3000))
        visible(By.res("android", "button1")).click()
        if (error == null) {
            assertTrue(device.wait(Until.gone(argument), 5000))
        } else {
            val expected = activity.getString(error)
            val bounds = visible(message.text(expected)).visibleBounds
            for (id in listOf("button1", "button2")) {
                val button = visible(By.res("android", id))
                assertTrue(button.isEnabled && bounds.bottom <= button.visibleBounds.top)
            }
            val rejected = Condition<UiDevice, Boolean> {
                val node = it.findObject(argument)?.accessibilityNodeInfo
                node?.isContentInvalid == true && node.error?.toString() == expected
            }
            assertTrue("Expected input error $expected", device.wait(rejected, 5000))
            onMain { assertFalse(confirm.isEnabled) }
        }
    }

    @Test fun aPersonalPhraseOnlyPreviewsItsDestinationAndCanBeForgotten() {
        val phrase = "Ireki pantailaren ezarpenak"
        val target = Destination.DISPLAY.displayName(activity)
        val editor = By.res(app, "phrase_text")
        val save = By.res("android", "button1")
        val remove = By.res(app, "phrase_remove").descContains(phrase)
        fun openPhrases() {
            onMain { tap(R.id.catalog) }
            visible(By.res(app, "catalog_query"))
            visible(By.res("android", "button1")).click()
            visible(editor)
        }
        fun closePhrases() {
            visible(By.res("android", "button2")).click()
            assertTrue(device.wait(Until.gone(editor), 5000))
            activity.awaitCommandFocus()
        }
        openPhrases()
        visible(editor).text = phrase
        visible(By.res(app, "phrase_destination")).click()
        visible(By.text(target)).click()
        visible(save).click()
        visible(remove)
        closePhrases()
        try {
            onMain {
                activity.findViewById<CheckBox>(R.id.quick_run).isChecked = true
                command.setText(phrase)
                tap(R.id.preview)
                status(R.string.handoff_question, target)
                assertTrue(confirm.isEnabled)
                command.append("!")
                assertFalse(confirm.isEnabled)
                tap(R.id.preview)
                assertFalse(confirm.isEnabled)
            }
        } finally {
            openPhrases()
            visible(remove).click()
            assertTrue(device.wait(Until.gone(remove), 5000))
            closePhrases()
        }
        onMain {
            command.setText(phrase)
            tap(R.id.preview)
            assertFalse(confirm.isEnabled)
        }
    }

    @Test fun catalogFiltersEnglishAndChinese() {
        onMain { tap(R.id.catalog) }
        val query = By.res(app, "catalog_query")
        val calculator = By.pkg(app).text(if (chinese) "打开计算器" else "Open Calculator")
        val camera = if (chinese) "打开相机" else "Open Camera"
        visible(query).text = "no matching entry"
        visible(By.pkg(app).text(activity.getString(R.string.catalog_empty)))
        visible(query).text = "calculator"
        visible(calculator)
        visible(query).text = "相机"
        val choice = visible(By.pkg(app).text(camera))
        assertFalse(device.hasObject(calculator))
        onMain { assertFalse(confirm.isEnabled) }
        choice.click()
        assertTrue(device.wait(Until.gone(query), 5000))
        onMain {
            assertEquals(camera, command.text.toString())
            status(R.string.handoff_question, if (chinese) "相机" else "Camera")
            assertTrue(confirm.isEnabled)
            tap(R.id.stop)
            assertFalse(confirm.isEnabled)
        }
    }

    @Test fun catalogShowsTheTranslatedCommandAndKeepsItInReview() {
        onMain { tap(R.id.catalog) }
        val query = By.res(app, "catalog_query")
        val spanish = By.pkg(app).text("abre la cámara")
        visible(query).text = "cámara"
        visible(spanish)
        visible(query).text = "電卓"
        visible(By.pkg(app).text("電卓を開いて"))
        assertFalse(device.hasObject(spanish))
        visible(query).text = "لا تفتح الكاميرا"
        visible(By.pkg(app).text(activity.getString(R.string.catalog_empty)))
        visible(query).text = "КАЛЬКУЛЯТОР"
        val choice = visible(By.pkg(app).text("открой калькулятор"))
        onMain { assertFalse(confirm.isEnabled) }
        choice.click()
        assertTrue(device.wait(Until.gone(query), 5000))
        onMain {
            assertEquals("открой калькулятор", command.text.toString())
            status(R.string.handoff_question, Destination.CALCULATOR.displayName(activity))
            assertTrue(confirm.isEnabled)
            tap(R.id.stop)
            assertFalse(confirm.isEnabled)
        }
    }

    private fun assertCountdown(state: Int, control: Int) {
        val timer = label(R.id.timer_status)
        assertTrue(timer.isShown)
        assertEquals(state == R.string.timer_left, timer.keepScreenOn)
        val value = requireNotNull(Regex("""\d\d:\d\d""").find(timer.text)).value
        assertEquals(activity.getString(state, value), timer.text.toString())
        assertEquals(activity.getString(control), label(R.id.timer_control).text.toString())
        assertFalse(confirm.isEnabled)
    }

    @Test fun timerRequiresApprovalAndSupportsPauseResumeAndStop() {
        onMain { tap(R.id.timer) }
        enterArgument("0", R.string.duration_error)
        enterArgument("1441", R.string.duration_error)
        enterArgument("2")
        onMain {
            status(R.string.timer_question, "02:00")
            assertFalse(label(R.id.timer_status).isShown)
            assertFalse(label(R.id.timer_status).keepScreenOn)
            tap(R.id.confirm)
            status(R.string.timer_started)
            assertCountdown(R.string.timer_left, R.string.pause)
            tap(R.id.timer_control)
            assertCountdown(R.string.timer_paused, R.string.resume)
            tap(R.id.timer_control)
            assertCountdown(R.string.timer_left, R.string.pause)
            tap(R.id.stop)
            assertFalse(label(R.id.timer_status).isShown)
            assertFalse(label(R.id.timer_status).keepScreenOn)
            assertFalse(label(R.id.timer_control).isShown)
            status(R.string.stopped)
        }
    }

    @Test fun spokenTimersStillNeedAnUnchangedApproval() {
        onMain {
            command.setText("Start a twenty-five minute timer")
            tap(R.id.preview)
            status(R.string.timer_question, "25:00")
            assertTrue(confirm.isEnabled)
            assertFalse(label(R.id.timer_status).isShown)

            command.setText("倒计时五分钟然后打开相机")
            assertFalse(confirm.isEnabled)
            tap(R.id.preview)
            status(R.string.no_match)
            assertFalse(confirm.isEnabled)
            assertFalse(label(R.id.timer_status).isShown)

            command.setText("设一个两分钟的计时器")
            tap(R.id.preview)
            status(R.string.timer_question, "02:00")
            assertFalse(label(R.id.timer_status).isShown)
            tap(R.id.confirm)
            assertCountdown(R.string.timer_left, R.string.pause)
            tap(R.id.stop)
            assertFalse(label(R.id.timer_status).isShown)
            status(R.string.stopped)
        }
    }

    @Test fun leavingCancelsRunningTimer() {
        onMain {
            command.setText("倒计时2分钟")
            tap(R.id.preview)
            tap(R.id.confirm)
            assertCountdown(R.string.timer_left, R.string.pause)
        }
        device.executeShellCommand("input keyevent KEYCODE_HOME")
        assertTrue(device.wait(Until.gone(By.res(app, "command")), 5000))
        onMain {
            status(R.string.paused)
            // A background window alone can hide a still-running timer.
            assertEquals(View.GONE, (label(R.id.timer_status).parent as View).visibility)
            assertFalse(label(R.id.timer_status).keepScreenOn)
            assertFalse(confirm.isEnabled)
        }
    }

    @Test fun pauseRevokesReplacementAndReportsTheCurrentState() {
        onMain {
            command.setText("Timer 2 minutes")
            tap(R.id.preview)
            tap(R.id.confirm)
            tap(R.id.timer_control)
            assertFalse(label(R.id.status).text == activity.getString(R.string.timer_started))
            tap(R.id.timer_control)
            status(R.string.timer_started)
            command.setText("Timer 10 minutes")
            tap(R.id.preview)
            status(R.string.timer_replace, "10:00")
            assertTrue(label(R.id.timer_status).keepScreenOn)
            tap(R.id.timer_control)
            assertFalse(confirm.isEnabled)
            assertCountdown(R.string.timer_paused, R.string.resume)
            tap(R.id.preview)
            assertFalse(label(R.id.timer_status).keepScreenOn)
            tap(R.id.confirm)
            assertCountdown(R.string.timer_left, R.string.pause)
        }
    }

    @Test fun aCompletedTimerInvalidatesItsReplacement() {
        onMain {
            command.setText("Timer 2 seconds")
            tap(R.id.preview)
            tap(R.id.confirm)
            command.setText("Timer 10 minutes")
            tap(R.id.preview)
            assertTrue(confirm.isEnabled)
        }
        visible(By.res(app, "timer_status").text(activity.getString(R.string.timer_done)))
        onMain {
            assertFalse(confirm.isEnabled)
            assertFalse(label(R.id.timer_status).keepScreenOn)
        }
    }

    @SdkSuppress(minSdkVersion = 29)
    @Test fun aLateDialogClickCannotReplaceAnotherTool() {
        onMain { tap(R.id.timer) }
        onMain {
            val first = WindowInspector.getGlobalWindowViews()
                .single { it.findViewById<View>(R.id.argument) != null }
            first.findViewById<EditText>(R.id.argument).setText("5")
            val oldButton = first.findViewById<View>(android.R.id.button1)
            tap(R.id.map)
            oldButton.performClick()
            assertFalse(confirm.isEnabled)
        }
        visible(argument.hint(activity.getString(R.string.place)))
    }

    @Test fun addingCityOrEntranceToANameKeepsTheExactPlace() {
        onMain {
            for (name in listOf("颐和园", "北京颐和园东门", "呼和浩特", "内蒙古呼和浩特", "和平公园", "平安公园")) {
                command.setText("在地图上搜索$name")
                tap(R.id.preview)
                status(R.string.map_question, name)
                assertTrue(name, confirm.isEnabled)
            }
            command.setText("在地图上搜索颐和园和雍和宫")
            tap(R.id.preview)
            assertFalse(confirm.isEnabled)
        }
    }

    @Test fun aMultiplePlaceRequestRevokesThePreviousApproval() {
        onMain {
            for (text in listOf(
                "在地图上搜索潮汐公园和珊瑚公园",
                "在地图上搜索潮汐公园和平安公园",
                "在地图上搜索潮汐公园and珊瑚礁公园",
                "在地图上搜索颐和园还有雍和宫",
                "在地图上搜索颐和园另外设一个两分钟的计时器",
                "在地图上搜索潮汐公园之后发消息",
                "在地图上搜索潮汐公园同时启动应用笔记本",
                "Search maps for Tide Park as well as Reef Park",
                "Search maps for Tide Park forget it thank you",
                "Search for Tide Park scratch that thank you on maps",
                "在地图上搜索潮汐公园算了吧谢谢你",
                "在地图上搜索潮汐公园 请停",
                "在地图上搜索潮汐公园停",
                "Search for Tide Park timer five minutes on maps",
                "Search maps for Tide Park while launching app Notebooks",
                "Search maps for Tide Park instead of Reef Park"
            )) {
                command.setText("在地图上搜索和平公园")
                tap(R.id.preview)
                status(R.string.map_question, "和平公园")
                assertTrue(confirm.isEnabled)
                command.setText(text)
                tap(R.id.preview)
                assertFalse(text, confirm.isEnabled)
                status(R.string.place_error)
            }
        }
    }

    @Test fun batterySaverPreviewNamesThePageThatWillOpen() {
        onMain {
            for (text in listOf("打开省电模式设置", "打开电池设置", "Open battery settings")) {
                command.setText(text)
                tap(R.id.preview)
                status(R.string.handoff_question, if (chinese) "省电模式设置" else "Battery saver settings")
                assertTrue(confirm.isEnabled)
                tap(R.id.stop)
            }
        }
    }

    @Test fun placeRejectsUnsafeInputAndOnlyPreviews() {
        onMain { tap(R.id.map) }
        enterArgument("Tide&q=Reef", R.string.place_error)
        enterArgument("Tide then open camera", R.string.place_error)
        enterArgument("Tide Park as well as Reef Park", R.string.place_error)
        enterArgument("颐和园另外设一个两分钟的计时器", R.string.place_error)
        enterArgument("Tide Park actually forget it", R.string.place_error)
        enterArgument("潮汐公园算了吧", R.string.place_error)
        enterArgument("Tide Park")
        onMain {
            status(R.string.map_question, "Tide Park")
            assertTrue(confirm.isEnabled)
            command.append(" West")
            assertFalse(confirm.isEnabled)
            status(R.string.preview_first)
        }
    }
}
