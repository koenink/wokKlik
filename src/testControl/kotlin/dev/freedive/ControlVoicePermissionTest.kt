package dev.freedive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ControlVoicePermissionTest {
    private fun assertPermissionOffMessage(expected: Int, hasEngine: () -> Boolean) {
        var checks = 0
        val voice = LocalVoice({ error("The panel resolves the localized resource") }, {
            checks++
            hasEngine()
        }) { error("Choosing a warning must never open a microphone") }
        assertEquals(expected, pipMicrophoneOffMessage(voice))
        assertEquals(1, checks)
        assertFalse(voice.isListening)
    }

    @Test fun permissionOffWithNoEngineOffersTypingInsteadOfUnusableSetup() =
        assertPermissionOffMessage(R.string.voice_error_engine) { false }

    @Test fun permissionOffWithAnEngineKeepsTheExistingSpeakGuidance() =
        assertPermissionOffMessage(R.string.voice_disabled) { true }

    @Test fun failingAvailabilityProbeDoesNotSuggestEnablingSpeak() =
        assertPermissionOffMessage(R.string.voice_error_engine) { throw IllegalStateException() }
}
