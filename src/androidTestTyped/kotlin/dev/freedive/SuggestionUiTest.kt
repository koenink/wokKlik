package dev.freedive

import android.content.Intent
import android.view.View
import android.widget.EditText
import android.widget.TextView
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SuggestionUiTest {
    @Test fun suggestionNeedsPreviewAndEditsRevokeApproval() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val intent = Intent(instrumentation.targetContext, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        val activity = instrumentation.startActivitySync(intent)
        try {
            instrumentation.waitForIdleSync()
            instrumentation.runOnMainSync {
                with(activity) {
                    val command = findViewById<EditText>(R.id.command)
                    val preview = findViewById<View>(R.id.preview)
                    val confirm = findViewById<View>(R.id.confirm)
                    val suggestion = findViewById<TextView>(R.id.suggestion)
                    val status = findViewById<TextView>(R.id.status)
                    val chinese = resources.configuration.locales[0].language == "zh"
                    val example = if (chinese) "打开相机" else "Open Camera"
                    command.setText("Take me to the camera")
                    preview.performClick()
                    assertEquals(getString(R.string.suggestion_help), status.text.toString())
                    assertTrue(suggestion.isShown)
                    assertEquals(getString(R.string.suggestion, example), suggestion.text.toString())
                    assertFalse(confirm.isEnabled)
                    findViewById<View>(R.id.stop).performClick()
                    assertFalse(suggestion.isShown)
                    assertFalse(confirm.isEnabled)
                    command.setText("带我去相机")
                    preview.performClick()
                    assertFalse(confirm.isEnabled)
                    suggestion.performClick()
                    assertFalse(suggestion.isShown)
                    assertEquals(example, command.text.toString())
                    assertEquals(getString(R.string.handoff_question, if (chinese) "相机" else "Camera"),
                        status.text.toString())
                    assertTrue(confirm.isEnabled)
                    command.setText("Open Tide")
                    command.setText(example)
                    assertFalse(confirm.isEnabled)
                    command.setText("Take me to camera and settings")
                    preview.performClick()
                    assertFalse(suggestion.isShown)
                    assertFalse(confirm.isEnabled)
                    for ((request, target) in listOf(
                        "Open the sound settings for me." to Destination.SOUND,
                        "Open up Calendar" to Destination.CALENDAR,
                        "打开手机相册。" to Destination.GALLERY,
                        "Open my calendar for me" to Destination.CALENDAR,
                        "Go to date and time settings" to Destination.DATE_TIME,
                        "Get me into my Bluetooth preferences" to Destination.BLUETOOTH,
                        "Go to sound options" to Destination.SOUND,
                        "Can you pull up the WiFi menu for me?" to Destination.WIFI,
                        "Let's bring up my music player" to Destination.MUSIC,
                        "Can I get the calculator up on my screen?" to Destination.CALCULATOR,
                        "Hey, could you please open my Wi-Fi settings for me?" to Destination.WIFI,
                        "I’d like to get to my calendar, please." to Destination.CALENDAR,
                        "Would you mind opening up the display menu on here?" to Destination.DISPLAY,
                        "Could we go over to my calendar for a second?" to Destination.CALENDAR,
                        "带我进入无线网络页面" to Destination.WIFI,
                        "能不能帮我把“声音设置”调出来？" to Destination.SOUND,
                        "帮我把那个计算器调出来吧" to Destination.CALCULATOR,
                        "带我去选手机显示语言的地方吧" to Destination.LANGUAGE,
                        "麻烦你带我去看看蓝牙设置那一页，好吗？" to Destination.BLUETOOTH,
                        "能帮我把手机里的计算器开一下吗？" to Destination.CALCULATOR,
                        "那个，能帮我进一下蓝牙的设置页吗？" to Destination.BLUETOOTH,
                        "带我去设置里那个叫“网络和互联网”的页面" to Destination.NETWORK,
                        "能带我进网络设置页面吗？" to Destination.NETWORK,
                        "我想看看日历" to Destination.CALENDAR,
                        "能带我去辅助功能设置吗？" to Destination.ACCESSIBILITY
                    )) {
                        command.setText(request)
                        preview.performClick()
                        assertTrue(request, suggestion.isShown)
                        assertFalse(confirm.isEnabled)
                        suggestion.performClick()
                        assertEquals(target.example(this), command.text.toString())
                        assertEquals(getString(R.string.handoff_question, target.displayName(this)),
                            status.text.toString())
                        assertTrue(confirm.isEnabled)
                        findViewById<View>(R.id.stop).performClick()
                        assertFalse(confirm.isEnabled)
                    }
                    for (invalid in listOf(
                        "Could we go over to my calendar then open contacts?",
                        "Would you mind turning on Bluetooth for a second?",
                        "去日期和时间设置，把时间调快五分钟", "请帮我把蓝牙打开一下",
                        "那个，帮我把蓝牙打开一下", "带我去设置里那个叫“打开相机”的页面",
                        "Hey, please don’t open Wi-Fi settings", "I’d like to see my calendar or Maps, thanks"
                    )) {
                        command.setText(invalid)
                        preview.performClick()
                        assertFalse(invalid, suggestion.isShown)
                        assertFalse(invalid, confirm.isEnabled)
                    }
                }
            }
        } finally {
            instrumentation.runOnMainSync { activity.finish() }
        }
    }
}
