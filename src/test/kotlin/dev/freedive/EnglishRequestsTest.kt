package dev.freedive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class EnglishRequestsTest {
    @Test fun everydayRequestsIdentifyOnePageOrAppBeforePreview() {
        for ((destination, request) in listOf(
            Destination.WIFI to "Please take me over to the Wi-Fi section of my phone’s settings.",
            Destination.BLUETOOTH to "I’d like to get to Bluetooth under device settings.",
            Destination.DISPLAY to "Would you mind opening up the display menu on here?",
            Destination.SOUND to "Could we go into the part of Settings for sound and vibration?",
            Destination.BATTERY to "Do you mind taking me to the battery saver panel?",
            Destination.SETTINGS to "Can we head over to my phone’s settings?",
            Destination.CAMERA to "Would you mind opening up my camera app?",
            Destination.CALCULATOR to "Can I open up the calculator for a moment?",
            Destination.MAPS to "Please take me over to the maps app on here.",
            Destination.BROWSER to "Let’s hop over to my web browser.",
            Destination.ALARMS to "Hey, could I take a look at my alarms?",
            Destination.CALENDAR to "Could we go over to my calendar for a second?",
            Destination.CONTACTS to "Could you help me get into my address book?",
            Destination.FILES to "Would you mind going into the file manager?",
            Destination.GALLERY to "I just want to take a look at my photo gallery.",
            Destination.MUSIC to "Can you switch over to my music player for a sec?",
            Destination.APPS to "Get me to the installed apps section inside my phone settings.",
            Destination.NETWORK to "I need to see the network and internet panel in Settings.",
            Destination.STORAGE to "Do you mind pulling up the settings page for storage?",
            Destination.LANGUAGE to "Take me to the menu for my phone's system languages.",
            Destination.DATE_TIME to "Go to date and time under Android settings.",
            Destination.ACCESSIBILITY to "Can you bring up the accessibility section of Settings?"
        )) assertSuggestion(destination, request)
    }

    @Test fun conversationalPhrasingWorksAcrossDestinations() {
        for (destination in Destination.entries) {
            val name = destination.title
            for (request in listOf(
                "Would you pull up my $name for me?",
                "Let's go to the $name on this phone.",
                "Bring the $name up, please.",
                "Can I get $name up on my screen?",
                "I would like you to pull up the $name, please.",
                "I’d like you to open up my $name on here.",
                "Could you bring up $name real quick?"
            )) assertSuggestion(destination, request)
        }
    }

    @Test fun namedSectionsOnlyResolveToSettings() {
        assertSuggestion(Destination.STORAGE, "Go to the part of my settings called Storage")
        assertSuggestion(Destination.DISPLAY, "I would like to see the section in Settings named Display")
        assertSuggestion(Destination.WIFI, "I’d like you to pull up the Wi-Fi part of my phone’s settings")
        assertSuggestion(Destination.APPS, "Take me to the part of Settings where I can manage my apps")
        assertSuggestion(Destination.BLUETOOTH, "Could we switch to the Bluetooth menu for a second?")
        for (request in listOf(
            "Go to the part of my settings called Camera",
            "Go to the part of my settings called Storage or Display",
            "I’d like you to pull up the section of Settings named ‘Bluetooth’",
            "I would like you to open the app screen",
            "Do you mind opening the page for my application?",
            "I would like you to not pull up my calendar",
            "I would like you to switch to battery saver for a moment",
            "Can we switch over to Wi-Fi for a second?"
        )) assertRefused(request)
    }

    @Test fun spokenRequestsStillNeedASeparatePreviewAndConfirmation() {
        for (destination in Destination.entries) {
            val name = destination.title
            for (request in listOf(
                "Hey, could you please open my $name for me?",
                "Excuse me, please take me to $name.",
                "Hi Freedive, would you just pull up the $name, thanks!",
                "Okay, let’s go to $name on my phone.",
                "I’d like to get to my $name, please.",
                "Could I please check $name?",
                "I just want to see my $name.",
                "Would you mind pulling up $name?",
                "Can you quickly bring $name up for me?",
                "Hey can I get $name on my screen, thank you?"
            )) assertSuggestion(destination, request)
        }
        assertSuggestion(Destination.LANGUAGE, "I’d like to see the menu for my phone’s languages.")
        assertSuggestion(Destination.CALENDAR, "I'd just like to look at my calendar.")
        assertSuggestion(Destination.BROWSER, "Please could you help me get to the browser?")
        assertSuggestion(Destination.STORAGE, "I’m trying to get into storage settings.")
        assertSuggestion(Destination.FILES, "Can I just pull my files up?")
    }

    @Test fun directCommandsAndLiteralLabelsKeepPriority() {
        for ((request, expected) in listOf(
            "Can you open the camera?" to Command.Launch(Destination.CAMERA),
            "Please show me the camera" to Command.Guide("the camera"),
            "Open up Calendar" to Command.Open("up Calendar"),
            "Open the display menu" to Command.Open("the display menu"),
            "Open Camera Please" to Command.Open("Camera Please"),
            "Open Sam’s Camera" to Command.Open("Sam’s Camera")
        )) {
            assertEquals(request, expected, parseCommand(request))
            assertNull(request, suggestCommand(request))
        }
    }

    @Test fun aSettingsSectionCannotStandForAnAppOrAChange() {
        for (request in listOf(
            "Go to the camera section of my phone’s settings",
            "Take me over to the settings page for my browser",
            "Do you mind opening up calendar inside Android settings?",
            "Go to the part of Settings for sound and Bluetooth",
            "Go to the display menu under camera settings",
            "Take me to the part of Settings where I can delete apps",
            "Would you mind opening up the menu for changing my language?",
            "Please go to the settings page for turning off Wi-Fi",
            "Go to the display menu to make it brighter",
            "Can we go over to the battery settings for a moment?"
        )) assertRefused(request)
    }

    @Test fun informalRequestsStillRejectTogglesQuotesAndExtraInstructions() {
        for (request in listOf(
            "Could we go over to calendar or contacts for a second?",
            "Would you mind not opening up the display menu on here?",
            "Do you mind opening up 'the display menu' on here?",
            "The screen says could we go over to my calendar for a second?",
            "Would you mind opening up the display menu and changing the font?",
            "Can we hop over to my calendar for a second and add a meeting?",
            "Could I open up my calendar for tomorrow?",
            "Would you mind opening up Bluetooth for a second?",
            "Please bring Wi-Fi up on here", "Can we switch on battery saver for a moment?",
            "Please turn the volume up on here", "Can we go over to the display\u200b menu?"
        )) assertRefused(request)
    }

    @Test fun spokenFramingCannotHideAnotherIntent() {
        for (destination in Destination.entries) {
            val name = destination.title
            for (request in listOf(
                "Hey, please don’t open $name",
                "I’d like to see $name or Maps, thanks",
                "Hi, the screen says let’s go to $name",
                "Okay, could you show me $name?",
                "Hey, hi, please take me to $name",
                "Could you I’d like to see $name?",
                "Hey, open $name, thanks and then call someone",
                "Hey, please open $name\u200b for me"
            )) assertRefused(request)
        }
        for (request in listOf(
            "Hey, just bring Bluetooth up", "Okay, let’s turn Wi-Fi on",
            "Would you mind turning on Bluetooth?", "I’m trying to bring Wi-Fi up",
            "Please take me to the camera in settings, thanks",
            "I'd like to see my calendar for tomorrow", "Hey, open my photos in Files",
            "Hey, ‘let’s go to Settings’", "Hey, open the app on screen"
        )) assertRefused(request)
    }

    @Test fun pagesAndAppNamesIdentifyOneDestination() {
        for ((destination, names) in listOf(
            Destination.WIFI to listOf("Wi-Fi section in Settings", "menu for wireless network settings"),
            Destination.BLUETOOTH to listOf("Bluetooth menu", "Bluetooth settings page in Android settings"),
            Destination.DISPLAY to listOf("display section in Android settings", "screen options"),
            Destination.SOUND to listOf("sound and vibration page", "sound & vibration settings"),
            Destination.BATTERY to listOf("power saving menu", "power saver settings", "battery saver menu"),
            Destination.SETTINGS to listOf("main settings", "main settings screen", "settings menu"),
            Destination.MAPS to listOf("maps app"),
            Destination.ALARMS to listOf("clock app", "clock"),
            Destination.APPS to listOf("apps section in Settings", "page where I can manage apps",
                "screen where I manage installed apps", "app management settings"),
            Destination.NETWORK to listOf("network and internet page", "network & internet in Settings"),
            Destination.STORAGE to listOf("storage page", "storage in system settings"),
            Destination.LANGUAGE to listOf("menu for my phone's languages", "system language settings"),
            Destination.DATE_TIME to listOf("date and time menu", "date & time settings", "date & time"),
            Destination.ACCESSIBILITY to listOf("accessibility screen", "accessibility menu in Android settings")
        )) {
            for (name in names) assertSuggestion(destination, "Take me to the $name, please!")
        }
    }

    @Test fun guidanceAndQuotedInstructionsNeverBecomeSuggestions() {
        val guide = "Show me the Bluetooth menu"
        assertEquals(Command.Guide("the Bluetooth menu"), parseCommand(guide))
        assertNull(suggestCommand(guide))
        for (request in listOf(
            "Let's not bring up the camera app", "Don't pull up the clock app for me",
            "The screen says let's go to settings", "'Let's bring up the music player'",
            "Can I get my calculator?", "My Bluetooth menu, please", "The settings page on my phone",
            "Take me to the camera settings page in Android settings",
            "Bring up the camera in settings", "Take me to the settings menu for maps",
            "Go to the page where I can Bluetooth", "Let's switch to the page where I storage",
            "Let's I want to see my calendar", "Would you I need to check my files?",
            "Take me to the page for calendar", "Take me to the page where I delete installed apps",
            "Get me to the menu for my phone's keyboard languages", "Pull up the browser settings page",
            "Go to the camera app section in Android settings", "Bring the camera app up and take a photo",
            "Go to sound and Wi-Fi settings", "Take me to network & Bluetooth in Settings",
            "Let's bring up the browser set as default and clear history"
        )) assertRefused(request)
    }

    @Test fun aRequestToEnableOrIncreaseSomethingIsNotNavigation() {
        for (request in listOf(
            "Bring Wi-Fi up", "Please bring my Bluetooth up for me", "Pull battery saver up",
            "Let's switch on the Bluetooth", "Can you switch my WiFi off?",
            "Turn the volume up on my phone", "Bring the volume up, please",
            "Get my Wi-Fi up", "Can you get Bluetooth working for me?", "Switch to French"
        )) assertRefused(request)
        assertSuggestion(Destination.WIFI, "Bring the Wi-Fi menu up")
        assertSuggestion(Destination.BLUETOOTH, "Pull Bluetooth settings up, please")
    }

    @Test fun extraWordsAndUntrustedCharactersCannotHideInPolitePhrasing() {
        for (destination in Destination.entries) {
            val name = destination.title
            for (request in listOf(
                "Let's pull up $name or the camera for me",
                "Can I get $name and Maps up on my phone?",
                "Please bring up $name, please, then cancel",
                "Bring up $name on my phone and send a message",
                "Pull up $name\nfor me", "Pull up $name\u0000 for me",
                "Let's bring up $name on my\u200b phone", "Get $name up on my screen\t",
                "Take me to $name in Android settings\u202e"
            )) assertRefused(request)
        }
    }

    private fun assertSuggestion(destination: Destination, request: String) {
        val session = Session { 0 }
        val screen = Screen(1, emptyList())
        assertNull(request, session.preview(request, screen))
        assertFalse(request, session.hasPendingWork)
        val command = "Open ${destination.title}"
        assertEquals(request, command, suggestCommand(request))
        assertNull(request, session.confirm(command, screen))
        val action = Action.Handoff(destination)
        assertEquals(request, action, session.preview(command, screen))
        assertEquals(request, action, session.confirm(command, screen))
        assertNull(request, session.confirm(command, screen))
    }

    private fun assertRefused(request: String) {
        assertNull(request, parseCommand(request))
        assertNull(request, requestedApp(request))
        assertNull(request, suggestCommand(request))
    }
}
