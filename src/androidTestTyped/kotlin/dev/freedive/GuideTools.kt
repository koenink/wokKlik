package dev.freedive

import android.view.KeyEvent
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until

internal fun UiDevice.openGuideTools() {
    pressKeyCode(KeyEvent.KEYCODE_ASSIST)
    val mic = By.res("dev.freedive.assistant", "screen_voice")
    checkNotNull(wait(Until.findObject(mic), 6000)) { "Missing the assistant prompt" }.longClick()
    check(wait(Until.gone(mic), 3000)) { "Assistant tools did not open" }
}
