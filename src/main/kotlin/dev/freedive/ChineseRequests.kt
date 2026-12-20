package dev.freedive

private const val POLITE = "(?:请问|我想请|我想麻烦)?[你您]?(?:能不能|可不可以|能否|能|可以|方便)?" +
    "(?:(?:请|麻烦|劳驾)[你您]?)?(?:帮忙|帮我|给我|替我)?"
private const val OPEN = "(?:打开|点开|调出来?|启动|开)"
private const val GO = "(?:带我)?(?:进[入到去]?|点进去?|回到|前往|跳到|转到|去|到)"
private const val SWITCH = "(?:切到|切换到|切换至)"
private const val VIEW = "(?:看看|看一看|看一?眼|查看|看|瞧瞧|瞅瞅|瞅一?眼|翻翻)"
private const val AFTER = "(?:(?:给我|让我|去)?(?:看看|看一看|看一眼|看一?下))?"
private const val LABEL = """[\u4e00-\u9fff“”]+?"""
private const val APP = " *[Aa][Pp][Pp]"
private const val TARGET = "($LABEL(?:$APP)?)"
private const val NAMED = "(?:叫[作做]?|名[叫为])"
private const val PHONE = "(?:我?手机(?:上|里面?)?的?)"
private const val IN_SETTINGS = "(?:$PHONE|系统的?)?设置(?:里面?|中|下面?)"
private val location = Regex("""^${POLITE}在$IN_SETTINGS(?: *[，,] *)?""")
private val verbFirst = Regex(
    """$POLITE(?:我?想要?|我要|让我)?($OPEN|$GO$VIEW?|$SWITCH|$VIEW|显示|用)(?:一?下)?$TARGET$AFTER"""
)
private val objectFirst = Regex(
    """$POLITE(?:我?想要?)?把$TARGET(?:给我?|帮我)?($OPEN)(?:一?下)?$AFTER"""
)
private val topicFirst = Regex(
    """(?:我?想要?(?:$VIEW|用)(?:一?下)?)?$TARGET(?: *[，,] *)?$POLITE(?:我?想要?)?""" +
        """($OPEN|(?:带我)?点?进去|带我过去)(?:一?下)?$AFTER"""
)
private val preface = Regex("""^(?:(?:嗯嗯?|呃|那个) *[，,]? *|(?:请问|劳驾|麻烦(?:[你您]|一下)?) *[，,] *){1,2}""")
private val ending = Regex(
    """(?:[，,]?(?:吧|呗|呀|啊|好吗|好不好|行吗|行不行|可以吗|吗))?(?:[，,]?谢谢[你您]?)?[。！？.!?]?$"""
)
private val wifi = Regex(" *[Ww][Ii]-?[Ff][Ii] *")
private val shortEnding = Regex("""(?:就好|就行|[，,]麻烦了)$""")
private val findPage = Regex("""(?:请问)?(?:从|在)?哪(?:里|儿)(?:能|可以)?(?:找到|看到|进入|打开)($LABEL)""")
private val pageLocation = Regex("""(?:请问)?($LABEL)在哪(?:里|儿)""")
private val go = Regex(GO)
private val reason = Regex("""我(?:只是|就)?想(?:自己)?$VIEW(?:一?下)?$TARGET""")
private val restatement = Regex("""(?:也?就是|我说的是)$TARGET""")
private val bareToggle = Regex(
    """(?:一?下 *)?$PHONE? *(?:蓝牙|bluetooth|wi[- ]?fi|无线网络|无线局域网|[省节]电模式|battery saver)"""
)

internal fun isBareChineseToggle(name: String) = bareToggle.matches(name.replace(ending, "").trimEnd(' '))

internal fun chineseDestination(request: String): Destination? {
    if (isAppRequest(request)) return null
    val normalized = if ('W' in request || 'w' in request) wifi.replace(request, "无线网络") else request
    val phrase = normalized.replaceFirst(preface, "").replace(ending, "").replace(shortEnding, "")
    if ("哪" in phrase && "设置" in phrase) {
        val question = findPage.matchEntire(phrase) ?: pageLocation.matchEntire(phrase)
        if (question != null) return settings(question.groupValues[1], "", false)
    }
    navigation(phrase)?.let { return it }
    if ('，' !in phrase && ',' !in phrase) return null
    val clauses = phrase.split('，', ',').map { it.trim(' ') }
    if (clauses.size != 2) return null
    val (first, last) = clauses
    if (last == "我自己看看" || last == "我自己看一下") return navigation(first)

    // A reason can appear on either side, but both names must resolve independently.
    val repeat = reason.matchEntire(last) ?: restatement.matchEntire(last)
    if (repeat != null) return navigation(first)?.takeIf { destination(repeat.groupValues[1], "") == it }
    val purpose = reason.matchEntire(first) ?: return null
    return navigation(last)?.takeIf { destination(purpose.groupValues[1], "") == it }
}

private fun navigation(phrase: String): Destination? {
    val request = if ("设置" in phrase) phrase.replaceFirst(location, "") else phrase
    val inSettings = phrase != request
    verbFirst.matchEntire(request)?.let {
        val (verb, target) = it.destructured
        destination(target, verb, inSettings)?.let { result -> return result }
    }
    val match = objectFirst.matchEntire(request) ?: topicFirst.matchEntire(request) ?: return null
    val (target, verb) = match.destructured
    return destination(target, verb, inSettings)
}

private fun destination(target: String, verb: String, inSettings: Boolean = false): Destination? {
    val name = target.removeSurrounding("“", "”")
    // Polite wording must not redirect 启动应用 to App settings.
    if (verb == "启动" && name.startsWith("应用")) return null
    if (!inSettings) app(name, verb)?.let { return it }
    val page = if (go.matches(verb)) name.removeSuffix("去").removeSuffix("里") else name
    return settings(page, verb, inSettings)
}

private const val WHICH = "(?:[这那]一?[个款])"
private val appName = Regex(
    """(?:$PHONE|系统)?(?:自带的|默认的)?(?:我?(?:平时|平常|经常|常)(?:用的)?)?""" +
        """(?:$WHICH?(?:用来)?(听歌|听音乐|看照片|看图|拍照)(?:用)?的)?$WHICH?$NAMED?($LABEL)""" +
        """(?:的?$WHICH?(应用(?:程序)?|软件|$APP))?"""
)

private fun app(name: String, verb: String): Destination? {
    val (purpose, label, suffix) = appName.matchEntire(name)?.destructured ?: return null
    val key = label.removeSurrounding("“", "”")
    if ((verb == "打开" || verb == "开") && suffix.isEmpty() && (key == "闹钟" || key == "音乐")) return null
    val target = when (key) {
        "相机", "照相机" -> Destination.CAMERA
        "计算器" -> Destination.CALCULATOR
        "地图" -> Destination.MAPS
        "浏览器", "网页浏览器" -> Destination.BROWSER
        "时钟", "闹钟", "闹钟列表", "闹铃列表" -> Destination.ALARMS
        "日历" -> Destination.CALENDAR
        "联系人", "联系人列表", "通讯录" -> Destination.CONTACTS
        "文件", "文件管理", "文件管理器" -> Destination.FILES
        "相册", "图库", "照片" -> Destination.GALLERY
        "音乐", "音乐播放器" -> Destination.MUSIC
        "播放器" -> if (purpose.isEmpty()) null else Destination.MUSIC
        else -> if (clockAlarms.matches(key)) Destination.ALARMS else null
    }
    return when (purpose) {
        "听歌", "听音乐" -> target.takeIf { it == Destination.MUSIC }
        "看图", "看照片" -> target.takeIf { it == Destination.GALLERY }
        "拍照" -> target.takeIf { it == Destination.CAMERA }
        else -> target
    }
}

private val settingsHome = Regex("""$PHONE?(?:系统的?)?设置(?:的?(?:首页|主页|页|主?页面|主?界面|主?菜单))?""")
private const val PAGE = "(?:[这那]一?[页栏项行]|页|(?:[这那]个)?(?:页面|界面|地方|菜单|选项|入口))"
private val clockAlarms = Regex("""时钟(?:应用)?(?:里面?|中)的?(?:闹[钟铃](?:列表|页面?)|(?:查看|看)闹[钟铃]的$PAGE)""")
private val pageName = Regex(
    """($IN_SETTINGS(?:的|去?$VIEW(?:一?下)?)?)?$PHONE?(?:[这那有]一?[个栏项行])?$NAMED?($LABEL)""" +
        """(?:的?(偏好设置|设置|选项))?(?:的?($PAGE))?"""
)
private val pageDescription = Regex(
    """(?:$IN_SETTINGS|手机上|手机里面?)?(?:[这那]个)?(?:能|可以|用来)?""" +
        """(?:选择?|管理?|设置|修改|更改|改|调[整节]?|查看|看到?)""" +
        """($LABEL)的$PAGE"""
)
private val toggle = Regex("""(?:打开|开|启动|用|$SWITCH)""")

private fun settings(name: String, verb: String, inSettings: Boolean): Destination? {
    if (settingsHome.matches(name)) return Destination.SETTINGS
    // 设置 can start a path (设置里的…) or describe a page (设置语言的…).
    pageDescription.matchEntire(name)?.let { topic(it.groupValues[1]) }?.let { return it }

    val (context, label, suffix, page) = pageName.matchEntire(name)?.destructured ?: return null
    val title = label.removeSurrounding("“", "”")
    val key = title.removeSuffix("设置")
    val explicitSettings = key != title || suffix.endsWith("设置")
    val namedPage = explicitSettings || suffix.isNotEmpty() || page.isNotEmpty()
    val row = page.isEmpty() || page.endsWith("项") || page.endsWith("行")
    val mayToggle = !explicitSettings && row && toggle.matches(verb)
    return topic(key, namedPage || context.isNotEmpty() || inSettings, mayToggle)
}

private fun topic(name: String, page: Boolean = true, mayToggle: Boolean = false): Destination? {
    // These are menu titles even without a separate word for settings.
    when (name) {
        "显示与亮度", "显示和亮度" -> return Destination.DISPLAY
        "声音和振动", "声音与振动" -> return Destination.SOUND
        "应用管理" -> return Destination.APPS
        "网络和互联网", "网络与互联网" -> return Destination.NETWORK
    }

    // 打开蓝牙 can mean enabling Bluetooth, even with a path through Settings.
    if (mayToggle) return null
    return when (name) {
        "无线网络", "无线局域网" -> Destination.WIFI
        "蓝牙" -> Destination.BLUETOOTH
        "省电模式", "节电模式" -> Destination.BATTERY
        "存储", "存储空间" -> Destination.STORAGE
        "语言" -> Destination.LANGUAGE
        "日期和时间", "日期与时间" -> Destination.DATE_TIME
        "无障碍", "无障碍功能", "辅助功能" -> Destination.ACCESSIBILITY
        else -> if (page) pageTopic(name) else null
    }
}

private fun pageTopic(name: String): Destination? = when (name) {
    "蓝牙设备" -> Destination.BLUETOOTH
    "显示", "屏幕", "屏幕显示" -> Destination.DISPLAY
    "声音", "音量" -> Destination.SOUND
    "应用", "应用程序", "所有应用", "全部应用", "已安装应用", "已安装的应用", "所有已安装应用", "所有已安装的应用" -> Destination.APPS
    "网络" -> Destination.NETWORK
    "存储占用" -> Destination.STORAGE
    "系统语言", "显示语言", "手机语言", "手机显示语言" -> Destination.LANGUAGE
    else -> null
}
