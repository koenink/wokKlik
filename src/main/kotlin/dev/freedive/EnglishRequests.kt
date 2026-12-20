package dev.freedive

private const val GREETING = """(?:(?:(?:hey|hi|hello|ok|okay|alright|all right)(?: freedive)?|excuse me),? )?"""
private const val MODAL = """(?:(?:can|could|would|will) (?:you|we) |let['’]s |let us )"""
private const val WANT = """(?:i (?:just )?(?:want|need)|i(?:['’]d| would) (?:just )?like)"""
private const val POLITE = """(?:(?:$MODAL|$WANT you to )(?:please,? )?|please,? $MODAL?)?(?:just |quickly )?"""
private const val PERSONAL = """(?:(?:can|could|may) i (?:please |just )?|$WANT to |i['’]m trying to )"""
private const val REQUEST = """$GREETING(?:$POLITE|$PERSONAL)"""
private const val TARGET = """(?:the |my )?([a-z][a-z '’&-]*?)"""
private const val ENDING = """(?: for me)?(?: (?:real quick|now|for a (?:sec|second|moment|minute)|""" +
    """so i can (?:have|take) a look))?(?:,? (?:please|thanks|thank you|if you can))?[.!?]?"""
private const val ON_PHONE = """(?: on (?:here|(?:my|this) (?:phone|device|screen)))?"""
private const val TO = """(?:(?:straight |directly |back )?(?:to|into)|over to)"""
private const val LOOK = """(?:take|have) a look at"""
private const val NAVIGATE = """(?:(?:go|jump|head|hop) $TO|bring up|pull up|navigate to|$LOOK)"""
private const val VIEW = """(?:use|see|open|check|view|look at|$LOOK)"""
private const val MIND = """(?:would|do) you mind """

private val navigation = Regex(
    """$GREETING(?:$POLITE(?:$NAVIGATE|open|(?:take|bring|get) me $TO|help me (?:find|open|get $TO)|let me $VIEW)|""" +
        """$PERSONAL(?:$NAVIGATE|$VIEW|get $TO)|""" +
        """$MIND(?:opening|pulling up|bringing up|taking me $TO|(?:going|heading) $TO)) $TARGET$ON_PHONE$ENDING"""
)
private val openOrSwitch = Regex(
    """(?:$REQUEST(?:open up|switch (?:over )?to)|""" +
        """$GREETING$MIND(?:opening up|switching (?:over )?to)) $TARGET$ON_PHONE$ENDING"""
)
private val bringUp = Regex("""$REQUEST(?:bring|pull|open) $TARGET up$ON_PHONE$ENDING""")
private val getOnScreen = Regex("""${REQUEST}get $TARGET (?:up )?on (?:my|the) screen$ENDING""")
private val startApp = Regex("""$REQUEST(?:start|launch|fire up|pop open) $TARGET$ON_PHONE$ENDING""")
private val getApp = Regex("""(?:${REQUEST}get|$GREETING$WANT) $TARGET (?:up|open)$ON_PHONE$ENDING""")
private val indefinite = Regex("""^an? """)
private val show = Regex("""$GREETING${POLITE}show(?: me)? $TARGET$ON_PHONE$ENDING""")
private val clarification = Regex("""$TARGET$ENDING""")

private const val PAGE = """(?:page|section|menu|screen|panel)"""
private const val OWNER = """(?:phone|device)['’]s """
private const val SETTINGS = """(?:(?:main|android|system|phone|device) |$OWNER)?settings"""
private const val SETTINGS_PATH = """(?:in|inside|under|of) (?:(?:the|my|this) )?$SETTINGS"""
private const val PAGE_DESCRIPTION = """(?:$PAGE|$SETTINGS(?: $PAGE)?|(?:$PAGE|part) $SETTINGS_PATH)"""
private val mainSettings = Regex(SETTINGS)
private val inSettings = Regex("""(.+?)(?: part)? $SETTINGS_PATH""")
private val namedPage = Regex("""(.+) $PAGE""")
private val pageFor = Regex("""$PAGE_DESCRIPTION (?:for|called|named|that says) (?:the |my )?(?:$OWNER)?(.+)""")
private val managementPage = Regex("""$PAGE_DESCRIPTION (?:where i (?:can )?|to )manage (?:my )?((?:installed )?apps)""")
private val settingsPage = Regex("""(?:$OWNER)?(.+) (?:settings|options|preferences)""")
private val pageQuestion = Regex(
    """$GREETING(?:where (?:are|(?:can|could|do) i (?:find|access))|how (?:do|can) i (?:find|get $TO|open)|""" +
        """which $SETTINGS $PAGE (?:shows|contains|has)) $TARGET$ON_PHONE$ENDING"""
)
private val alarmList = Regex(
    """(?:alarms? (?:tab|list|page)|list of (?:my )?alarms)""" +
        """(?: in (?:the )?clock(?: app)?| i(?:['’]ve| have)(?: got)? set)?"""
)
private val browser = Regex(
    """(?:(?:default|usual) (?:web )?browser|(?:whatever )?browser i(?:['’]ve| have)? (?:set|use) as (?:my|the) default)"""
)

private fun Regex.capture(text: String) = matchEntire(text)?.groupValues?.get(1)

internal fun englishDestination(request: String): Destination? {
    val first = navigationTarget(request.substringBefore(", i mean ")) ?: return null
    if (", i mean " !in request) return first
    val repeated = clarification.capture(request.substringAfter(", i mean ")) ?: return null
    return first.takeIf { resolveName(repeated) == it }
}

private fun navigationTarget(request: String): Destination? {
    if (" screen" in request) getOnScreen.capture(request)?.let { return resolveName(it) }
    // Conversational "show me" needs an explicit page. Literal guide requests already took priority.
    if ("show" in request) show.capture(request)?.let { name ->
        if (request.startsWith("show ") || namedPage.matches(name)) return resolvePage(name) ?: appDestination(name)
        return null
    }
    if ("where " in request || "how " in request || "which " in request) {
        pageQuestion.capture(request)?.let { return resolvePage(it) }
    }
    // Starting music or an alarm can mean playback or an edit.
    val app = when {
        "start " in request || "launch " in request || "fire up " in request || "pop open " in request ->
            startApp.capture(request)
        " up" in request || " open" in request -> getApp.capture(request)
        else -> null
    }
    if (app != null) return appDestination(app, starting = true)
    // "Switch to Wi-Fi" and "bring Wi-Fi up" can mean enabling it.
    if (" up" in request || "switch" in request) {
        val ambiguous = openOrSwitch.capture(request) ?: bringUp.capture(request)
        if (ambiguous != null) return when (ambiguous) {
            "wi-fi", "wifi", "bluetooth", "battery saver" -> null
            else -> resolveName(ambiguous)
        }
    }
    return navigation.capture(request)?.let(::resolveName)
}

private fun resolvePage(name: String): Destination? {
    val path = inSettings.capture(name)
    val target = path ?: name
    val topic = pageFor.capture(target) ?: managementPage.capture(target) ?: namedPage.capture(target)

    // A page like "camera in settings" must never fall through to an app.
    val section = topic ?: target
    if (mainSettings.matches(section)) return Destination.SETTINGS
    val setting = settingsPage.capture(section)
    if (setting == "app" || setting == "application") return Destination.APPS
    if (setting != null) return settingsDestination(setting)
    return if (topic != null || path != null) settingsDestination(section) else null
}

private fun resolveName(name: String): Destination? {
    return when (name) {
        "wi-fi", "wifi" -> Destination.WIFI
        "bluetooth" -> Destination.BLUETOOTH
        "battery saver" -> Destination.BATTERY
        "app management", "manage apps" -> Destination.APPS
        "storage" -> Destination.STORAGE
        "languages" -> Destination.LANGUAGE
        "date and time", "date & time" -> Destination.DATE_TIME
        "accessibility" -> Destination.ACCESSIBILITY
        else -> appDestination(name) ?: resolvePage(name)
    }
}

private fun appDestination(target: String, starting: Boolean = false): Destination? {
    val name = target.replaceFirst(indefinite, "")
    if (starting && (name == "music" || name == "alarms" || name == "clock" || name == "alarm clock")) return null
    return when (name) {
        "camera", "camera app" -> Destination.CAMERA
        "calculator", "calculator app" -> Destination.CALCULATOR
        "maps", "map app", "maps app" -> Destination.MAPS
        "browser", "web browser", "browser app" -> Destination.BROWSER
        "alarms", "clock", "clock app", "alarm clock", "alarms clock",
        "alarm app", "alarms app", "alarm clock app" -> Destination.ALARMS
        "calendar", "calendar app" -> Destination.CALENDAR
        "contacts", "contacts app", "contact list", "address book" -> Destination.CONTACTS
        "files", "files app", "file manager" -> Destination.FILES
        "gallery", "photos", "photo gallery", "gallery app", "photos app" -> Destination.GALLERY
        "music", "music app", "music player" -> Destination.MUSIC
        else -> when {
            alarmList.matches(name) -> Destination.ALARMS
            browser.matches(name) -> Destination.BROWSER
            else -> null
        }
    }
}

private fun settingsDestination(topic: String) = when (topic) {
    "wi-fi", "wifi", "wireless network" -> Destination.WIFI
    "bluetooth" -> Destination.BLUETOOTH
    "display", "screen" -> Destination.DISPLAY
    "sound", "audio", "volume", "sound and vibration", "sound & vibration" -> Destination.SOUND
    "battery saver", "power saver", "power saving" -> Destination.BATTERY
    "apps", "applications", "installed apps", "app management",
    "manage apps", "manage installed apps", "list of apps", "list of installed apps" -> Destination.APPS
    "network", "wireless", "network and internet", "network & internet" -> Destination.NETWORK
    "storage" -> Destination.STORAGE
    "language", "languages", "system language", "system languages" -> Destination.LANGUAGE
    "date and time", "date & time", "date time" -> Destination.DATE_TIME
    "accessibility" -> Destination.ACCESSIBILITY
    else -> null
}
