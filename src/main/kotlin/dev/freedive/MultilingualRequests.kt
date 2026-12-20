package dev.freedive

import dev.freedive.Destination.*
import java.text.Normalizer
import java.util.Locale

private val spaces by lazy { Regex("[ \u00a0\u202f]+") }

private val turkishWifi by lazy { Regex("""(?<!\p{L})[wW][iIİ][-‑‐]?[fF][iIİ](?=[ \u00a0\u202f])""") }
private val turkishLocale by lazy { Locale.forLanguageTag("tr") }

internal val translatedStops: Set<String> get() = commands.stops

internal fun multilingualCommand(text: String): Command? {
    if (text.length !in 2..96) return null
    val request = text.trim(' ', '\u00a0', '\u202f')
    if (request.isEmpty()) return null
    val phrase = if (request.last() in ".!。！।۔") {
        request.dropLast(1).trimEnd(' ', '\u00a0', '\u202f')
    } else request
    val key = phrase.lowercase()
    commands[key]?.let { return it }

    val normalized = normalizeSpacingAndMarks(key)
    if (normalized != key) commands[normalized]?.let { return it }

    // Turkish capital I and İ have different lowercase forms.
    if ('I' in phrase || 'İ' in phrase) {
        val local = turkishWifi.replace(phrase, "wi-fi")
        val turkish = normalizeSpacingAndMarks(local.lowercase(turkishLocale))
        if (turkish.endsWith(" aç") || turkish.endsWith(" başlat") ||
            turkish == "iptal" || turkish == "iptal et") return commands[turkish]
    }
    return null
}

private fun normalizeSpacingAndMarks(key: String): String {
    if (key.all { it.code < 128 } && "  " !in key) return key
    val plain = Normalizer.normalize(key, Normalizer.Form.NFC)
        .replace('’', '\'').replace('‑', '-').replace('‐', '-')
    return if ("  " in plain || '\u00a0' in plain || '\u202f' in plain) {
        spaces.replace(plain, " ")
    } else plain
}

private typealias Names = Lazy<Map<String, Command.Launch>>

private class Form(pattern: String, private val names: Names) {
    val prefix = pattern.substringBefore('#')
    val suffix = pattern.substringAfter('#')

    fun matches(key: String) = key.length > prefix.length + suffix.length &&
        key.startsWith(prefix) && key.endsWith(suffix)

    fun match(key: String): Command.Launch? {
        if (!matches(key)) return null
        return names.value[key.substring(prefix.length, key.length - suffix.length)]
    }
}

private class Forms {
    private val prefixes = mutableMapOf<Char, MutableList<Form>>()
    private val suffixes = mutableMapOf<Char, MutableList<Form>>()

    fun add(patterns: String, names: Names) {
        for (pattern in patterns.split('|')) {
            val form = Form(pattern, names)
            if (form.prefix.isNotEmpty()) prefixes.getOrPut(form.prefix.first()) { mutableListOf() }.add(form)
            else suffixes.getOrPut(form.suffix.last()) { mutableListOf() }.add(form)
        }
    }

    fun hasVerb(key: String): Boolean {
        if (key.isEmpty()) return false
        return prefixes[key.first()]?.any { it.matches(key) } == true ||
            suffixes[key.last()]?.any { it.matches(key) } == true
    }

    operator fun get(key: String): Command.Launch? {
        if (key.isEmpty()) return null
        return prefixes[key.first()]?.firstNotNullOfOrNull { it.match(key) }
            ?: suffixes[key.last()]?.firstNotNullOfOrNull { it.match(key) }
    }
}

private class Vocabulary {
    val stops = mutableSetOf<String>()
    val questions = Forms()
    private val direct = Forms()
    private val languages = mutableListOf<Pair<String, Names>>()
    val examples by lazy {
        val result = mutableMapOf<Destination, MutableList<String>>()
        for ((pattern, names) in languages) {
            for ((name, action) in names.value) {
                val destination = action.destination as Destination
                result.getOrPut(destination) { mutableListOf() }.add(pattern.replace("#", name))
            }
        }
        result
    }

    // A language's forms share one name lookup, built only after a verb matches.
    fun language(open: String, stop: String, vararg targets: Pair<Destination, String>, ask: String? = null) {
        stops.addAll(stop.split('|'))
        val names = lazy {
            buildMap {
                for ((destination, aliases) in targets) {
                    val command = Command.Launch(destination)
                    for (name in aliases.split('|')) {
                        val previous = put(name, command)
                        check(previous == null || previous == command) { "Conflicting commands for '$name'" }
                    }
                }
            }
        }
        languages.add(open.substringBefore('|') to names)
        direct.add(open, names)
        if (ask != null) questions.add(ask, names)
    }

    fun hasVerb(key: String) = direct.hasVerb(key) || questions.hasVerb(key)

    operator fun get(key: String): Command? = if (key in stops) Command.Stop else direct[key]
}

private val trailingMarks by lazy { Regex("""[ \p{So}\uFE0F?!。！？؟।.۔]+$""") }

// This only recognizes the request form. It cannot choose a target.
internal fun asksForDestination(text: String): Boolean {
    val key = trailingMarks.replace(normalizeSpacingAndMarks(text.lowercase()), "")
    return commands.hasVerb(key)
}

internal fun translatedExample(destination: Destination, query: String): String? {
    if (query.length !in 2..96) return null
    val key = normalizeSpacingAndMarks(query.lowercase())
    return commands.examples[destination]?.firstOrNull { key in it }
}

// A question can suggest a destination but can never dispatch it.
internal fun multilingualSuggestion(text: String): Destination? {
    if (text.length !in 2..80) return null
    val phrase = if (text.last() in "?!。！？؟।.۔") text.dropLast(1).trimEnd(' ') else text
    val key = normalizeSpacingAndMarks(phrase.lowercase())
    return commands.questions[key]?.destination as? Destination
}

// Use lowercase NFC literals. Each # stands for one of the listed names.
private val commands = Vocabulary().apply {
    // Arabic
    language("افتح #|افتح لي #|شغّل تطبيق #|شغّل تطبيق # من فضلك", "توقف|إلغاء|الغاء|ألغ",
        WIFI to "إعدادات الواي فاي|اعدادات الواي فاي|إعدادات wi-fi|اعدادات wifi",
        BLUETOOTH to "إعدادات البلوتوث|اعدادات البلوتوث", DISPLAY to "إعدادات الشاشة",
        SOUND to "إعدادات الصوت", BATTERY to "إعدادات توفير البطارية|صفحة البطارية",
        SETTINGS to "الإعدادات|الاعدادات|إعدادات الهاتف", CAMERA to "الكاميرا",
        CALCULATOR to "الآلة الحاسبة|الحاسبة", MAPS to "الخرائط", BROWSER to "المتصفح",
        ALARMS to "المنبهات|المنبه", CALENDAR to "التقويم", CONTACTS to "جهات الاتصال",
        FILES to "الملفات|مدير الملفات", GALLERY to "المعرض|الصور", MUSIC to "مشغل الموسيقى",
        APPS to "إعدادات التطبيقات|قائمة التطبيقات", NETWORK to "إعدادات الشبكة", STORAGE to "إعدادات التخزين",
        LANGUAGE to "إعدادات اللغة|قائمة لغات النظام", DATE_TIME to "إعدادات التاريخ والوقت",
        ACCESSIBILITY to "إعدادات إمكانية الوصول",
        ask = "هل يمكنك فتح #|هل يمكنك نقلي إلى #|هل يمكنك نقلي إلى صفحة #|أريد فتح #|أريد أن أرى #|" +
            "أين #|أين أجد #|أين أجد # في إعدادات الهاتف|اعرض لي #|اعرض #|أود الوصول إلى #"
    )

    // Bengali
    language("# খোলো|# খুলুন", "থামো|থামুন|বাতিল করো",
        WIFI to "ওয়াইফাই সেটিংস|ওয়াই-ফাই সেটিংস|wi-fi সেটিংস", BLUETOOTH to "ব্লুটুথ সেটিংস",
        DISPLAY to "ডিসপ্লে সেটিংস", SOUND to "সাউন্ড সেটিংস", BATTERY to "ব্যাটারি সেভার সেটিংস",
        SETTINGS to "সেটিংস|ফোনের সেটিংস", CAMERA to "ক্যামেরা", CALCULATOR to "ক্যালকুলেটর",
        MAPS to "ম্যাপস|মানচিত্র", BROWSER to "ব্রাউজার", ALARMS to "অ্যালার্ম",
        CALENDAR to "ক্যালেন্ডার", CONTACTS to "পরিচিতি|কন্টাক্টস", FILES to "ফাইল ম্যানেজার|ফাইলস",
        GALLERY to "গ্যালারি", MUSIC to "মিউজিক প্লেয়ার", APPS to "অ্যাপ সেটিংস",
        NETWORK to "নেটওয়ার্ক সেটিংস", STORAGE to "স্টোরেজ সেটিংস", LANGUAGE to "ভাষার সেটিংস",
        DATE_TIME to "তারিখ ও সময়ের সেটিংস", ACCESSIBILITY to "অ্যাক্সেসিবিলিটি সেটিংস"
    )

    // Czech
    language("otevři #|otevřít #", "zastav|zrušit",
        WIFI to "nastavení wi-fi|nastavení wifi", BLUETOOTH to "nastavení bluetooth",
        DISPLAY to "nastavení displeje", SOUND to "nastavení zvuku", BATTERY to "nastavení spořiče baterie",
        SETTINGS to "nastavení|nastavení telefonu", CAMERA to "fotoaparát", CALCULATOR to "kalkulačku",
        MAPS to "mapy", BROWSER to "prohlížeč", ALARMS to "budíky|budík", CALENDAR to "kalendář",
        CONTACTS to "kontakty", FILES to "soubory|správce souborů", GALLERY to "galerii|fotky",
        MUSIC to "hudební přehrávač", APPS to "nastavení aplikací", NETWORK to "nastavení sítě",
        STORAGE to "nastavení úložiště", LANGUAGE to "nastavení jazyka",
        DATE_TIME to "nastavení data a času", ACCESSIBILITY to "nastavení přístupnosti"
    )

    // German
    language("öffne #|bitte öffne #|öffne bitte #|# öffnen|starte #", "stopp|abbrechen|abbrechen bitte",
        WIFI to "die wlan-einstellungen|wlan-einstellungen|die wi-fi-einstellungen|wi-fi-einstellungen",
        BLUETOOTH to "die bluetooth-einstellungen|bluetooth-einstellungen",
        DISPLAY to "die anzeigeeinstellungen|die displayeinstellungen|anzeigeeinstellungen",
        SOUND to "die toneinstellungen|toneinstellungen", BATTERY to "die energiespareinstellungen|die akkueinstellungen",
        SETTINGS to "die einstellungen|einstellungen|die systemeinstellungen|systemeinstellungen",
        CAMERA to "die kamera|kamera", CALCULATOR to "den taschenrechner|taschenrechner",
        MAPS to "karten|die karten-app", BROWSER to "den browser|browser",
        ALARMS to "den wecker|wecker", CALENDAR to "den kalender|kalender",
        CONTACTS to "die kontakte|kontakte", FILES to "den dateimanager|dateien",
        GALLERY to "die galerie|galerie|fotos|die fotogalerie", MUSIC to "den musikplayer|musikplayer",
        APPS to "die app-einstellungen|app-einstellungen|die liste aller installierten apps", NETWORK to "die netzwerkeinstellungen",
        STORAGE to "die speichereinstellungen|speichereinstellungen", LANGUAGE to "die spracheinstellungen|spracheinstellungen",
        DATE_TIME to "die einstellungen für datum und uhrzeit|das menü für datum und uhrzeit",
        ACCESSIBILITY to "die bedienungshilfen|bedienungshilfen",
        ask = "kannst du # öffnen|kannst du mich zu den # bringen|wo finde ich #|wo sind #|" +
            "ich möchte # öffnen|ich möchte mir # ansehen|ich würde gern # sehen|" +
            "mach bitte # auf|mach # auf|zeig mir #|zeig mir bitte #"
    )

    // Greek
    language("άνοιξε #|άνοιξε μου #", "σταμάτα|ακύρωση",
        WIFI to "τις ρυθμίσεις wi-fi|τις ρυθμίσεις wifi", BLUETOOTH to "τις ρυθμίσεις bluetooth",
        DISPLAY to "τις ρυθμίσεις οθόνης", SOUND to "τις ρυθμίσεις ήχου",
        BATTERY to "τις ρυθμίσεις εξοικονόμησης μπαταρίας", SETTINGS to "τις ρυθμίσεις",
        CAMERA to "την κάμερα", CALCULATOR to "την αριθμομηχανή", MAPS to "τους χάρτες",
        BROWSER to "το πρόγραμμα περιήγησης", ALARMS to "το ξυπνητήρι", CALENDAR to "το ημερολόγιο",
        CONTACTS to "τις επαφές", FILES to "τα αρχεία", GALLERY to "τη συλλογή|τις φωτογραφίες",
        MUSIC to "τη συσκευή αναπαραγωγής μουσικής", APPS to "τις ρυθμίσεις εφαρμογών",
        NETWORK to "τις ρυθμίσεις δικτύου", STORAGE to "τις ρυθμίσεις αποθήκευσης",
        LANGUAGE to "τις ρυθμίσεις γλώσσας", DATE_TIME to "τις ρυθμίσεις ημερομηνίας και ώρας",
        ACCESSIBILITY to "τις ρυθμίσεις προσβασιμότητας"
    )

    // Spanish
    language("abre #|abrir #|por favor abre #|abre # por favor|abre #, por favor|inicia #|abre la app de #", "detente|cancelar|cancela|para",
        WIFI to "los ajustes de wi-fi|los ajustes de wifi|la configuración de wifi|la configuración de wi-fi",
        BLUETOOTH to "los ajustes de bluetooth|la configuración de bluetooth",
        DISPLAY to "los ajustes de pantalla|la configuración de pantalla",
        SOUND to "los ajustes de sonido|la configuración de sonido",
        BATTERY to "los ajustes de ahorro de batería", SETTINGS to "los ajustes|ajustes|la configuración|configuración",
        CAMERA to "la cámara|cámara|la camara", CALCULATOR to "la calculadora|calculadora",
        MAPS to "los mapas|mapas", BROWSER to "el navegador|navegador",
        ALARMS to "las alarmas|el reloj|la lista de alarmas|la lista de alarmas del reloj", CALENDAR to "el calendario|calendario",
        CONTACTS to "los contactos|mis contactos|contactos", FILES to "los archivos|el gestor de archivos",
        GALLERY to "la galería|las fotos|mis fotos", MUSIC to "el reproductor de música|la música|la app de música",
        APPS to "los ajustes de aplicaciones", NETWORK to "los ajustes de red",
        STORAGE to "los ajustes de almacenamiento", LANGUAGE to "los ajustes de idioma|el menú de idiomas|el menú de idiomas del sistema",
        DATE_TIME to "los ajustes de fecha y hora", ACCESSIBILITY to "los ajustes de accesibilidad|las opciones de accesibilidad",
        ask = "¿puedes abrir #|puedes abrir #|quiero abrir #|quiero ver #|¿dónde están #|" +
            "dónde están #|¿dónde está #|dónde está #|¿me llevas a #|me llevas a #|" +
            "ponme # en pantalla|ve a #|me gustaría llegar al #|me gustaría llegar a #|¿por dónde se entra en #"
    )

    // Persian
    language("# را باز کن|# رو باز کن", "توقف|لغو|متوقف کن",
        WIFI to "تنظیمات وای فای|تنظیمات وایفای|تنظیمات wi-fi", BLUETOOTH to "تنظیمات بلوتوث",
        DISPLAY to "تنظیمات نمایشگر", SOUND to "تنظیمات صدا", BATTERY to "تنظیمات ذخیره باتری",
        SETTINGS to "تنظیمات|تنظیمات گوشی", CAMERA to "دوربین", CALCULATOR to "ماشین حساب",
        MAPS to "نقشه|نقشه ها", BROWSER to "مرورگر", ALARMS to "زنگ هشدار", CALENDAR to "تقویم",
        CONTACTS to "مخاطبین", FILES to "مدیریت فایل", GALLERY to "گالری", MUSIC to "پخش کننده موسیقی",
        APPS to "تنظیمات برنامه ها", NETWORK to "تنظیمات شبکه", STORAGE to "تنظیمات حافظه",
        LANGUAGE to "تنظیمات زبان", DATE_TIME to "تنظیمات تاریخ و ساعت", ACCESSIBILITY to "تنظیمات دسترس پذیری"
    )

    // Finnish
    language("avaa #", "peruuta|pysäytä",
        WIFI to "wi-fi-asetukset|wifi-asetukset|wlan-asetukset", BLUETOOTH to "bluetooth-asetukset",
        DISPLAY to "näytön asetukset", SOUND to "ääniasetukset", BATTERY to "virransäästön asetukset",
        SETTINGS to "asetukset|puhelimen asetukset", CAMERA to "kamera", CALCULATOR to "laskin",
        MAPS to "kartat", BROWSER to "selain", ALARMS to "herätykset", CALENDAR to "kalenteri",
        CONTACTS to "yhteystiedot", FILES to "tiedostot", GALLERY to "galleria|kuvat",
        MUSIC to "musiikkisoitin", APPS to "sovellusten asetukset", NETWORK to "verkkoasetukset",
        STORAGE to "tallennustilan asetukset", LANGUAGE to "kieliasetukset",
        DATE_TIME to "päivämäärän ja ajan asetukset", ACCESSIBILITY to "esteettömyysasetukset"
    )

    // Filipino
    language("buksan ang #|buksan mo ang #", "itigil|kanselahin",
        WIFI to "mga setting ng wi-fi|mga setting ng wifi|wi-fi settings", BLUETOOTH to "mga setting ng bluetooth",
        DISPLAY to "mga setting ng display", SOUND to "mga setting ng tunog", BATTERY to "mga setting ng battery saver",
        SETTINGS to "mga setting|settings", CAMERA to "camera|kamera", CALCULATOR to "calculator",
        MAPS to "mga mapa|maps", BROWSER to "browser", ALARMS to "mga alarm", CALENDAR to "kalendaryo",
        CONTACTS to "mga contact", FILES to "mga file", GALLERY to "gallery|mga larawan", MUSIC to "music player",
        APPS to "mga setting ng app", NETWORK to "mga setting ng network", STORAGE to "mga setting ng storage",
        LANGUAGE to "mga setting ng wika", DATE_TIME to "mga setting ng petsa at oras",
        ACCESSIBILITY to "mga setting ng accessibility"
    )

    // French
    language("ouvre #|ouvrir #|ouvre # s'il te plaît|ouvre #, s'il te plaît|lance #", "arrête|annule|annuler",
        WIFI to "les paramètres wi-fi|les paramètres wifi|les réglages wi-fi|les paramètres du wi-fi",
        BLUETOOTH to "les paramètres bluetooth|les réglages bluetooth",
        DISPLAY to "les paramètres d'affichage|les paramètres de l'écran",
        SOUND to "les paramètres de son|les paramètres audio|les réglages du son|réglages du son", BATTERY to "les paramètres de l'économiseur de batterie",
        SETTINGS to "les paramètres|les réglages|les paramètres du téléphone",
        CAMERA to "l'appareil photo|la caméra", CALCULATOR to "la calculatrice", MAPS to "les cartes|maps",
        BROWSER to "le navigateur", ALARMS to "les alarmes|le réveil", CALENDAR to "le calendrier|l'agenda",
        CONTACTS to "les contacts|mes contacts", FILES to "les fichiers|le gestionnaire de fichiers",
        GALLERY to "la galerie|les photos|mes photos", MUSIC to "le lecteur de musique",
        APPS to "les paramètres des applications", NETWORK to "les paramètres réseau",
        STORAGE to "les paramètres de stockage", LANGUAGE to "les paramètres de langue",
        DATE_TIME to "les paramètres de date et d'heure", ACCESSIBILITY to "les paramètres d'accessibilité|les options d'accessibilité|options d'accessibilité",
        ask = "affiche #|va dans #|tu peux ouvrir #|peux-tu ouvrir #|je voudrais ouvrir #|" +
            "tu saurais me montrer #|montre-moi #|je voudrais voir #|j'aimerais accéder aux #|" +
            "où sont #|où est #|tu peux m'emmener sur la page des #|j'aimerais retrouver #"
    )

    // Hebrew
    language("פתח את #|פתחי את #", "עצור|עצרי|ביטול|בטל",
        WIFI to "הגדרות ה-wi-fi|הגדרות wi-fi|הגדרות הוויי פיי",
        BLUETOOTH to "הגדרות ה-bluetooth|הגדרות הבלוטות'", DISPLAY to "הגדרות התצוגה",
        SOUND to "הגדרות הצליל", BATTERY to "הגדרות החיסכון בסוללה", SETTINGS to "ההגדרות|הגדרות הטלפון",
        CAMERA to "המצלמה", CALCULATOR to "המחשבון", MAPS to "המפות", BROWSER to "הדפדפן",
        ALARMS to "השעון המעורר", CALENDAR to "היומן|לוח השנה", CONTACTS to "אנשי הקשר",
        FILES to "הקבצים|מנהל הקבצים", GALLERY to "הגלריה|התמונות", MUSIC to "נגן המוזיקה",
        APPS to "הגדרות האפליקציות", NETWORK to "הגדרות הרשת", STORAGE to "הגדרות האחסון",
        LANGUAGE to "הגדרות השפה", DATE_TIME to "הגדרות התאריך והשעה", ACCESSIBILITY to "הגדרות הנגישות"
    )

    // Hindi
    language("# खोलो|# खोलें|# खोल दीजिए|# खोल दो|# ऐप चालू करो", "रुको|रुकें|रद्द करो|रद्द करें",
        WIFI to "वाई-फ़ाई सेटिंग्स|वाई-फाई सेटिंग्स|वाईफाई सेटिंग्स|wi-fi सेटिंग्स",
        BLUETOOTH to "ब्लूटूथ सेटिंग्स", DISPLAY to "डिस्प्ले सेटिंग्स", SOUND to "साउंड सेटिंग्स|ध्वनि सेटिंग्स",
        BATTERY to "बैटरी सेवर सेटिंग्स|बैटरी की सेटिंग्स", SETTINGS to "सेटिंग्स|फ़ोन की सेटिंग्स|फोन की सेटिंग्स",
        CAMERA to "कैमरा", CALCULATOR to "कैलकुलेटर|कैल्कुलेटर", MAPS to "मैप्स|नक्शा", BROWSER to "ब्राउज़र|ब्राउजर|फ़ोन का ब्राउज़र",
        ALARMS to "अलार्म", CALENDAR to "कैलेंडर", CONTACTS to "संपर्क|कॉन्टैक्ट्स", FILES to "फ़ाइलें|फाइलें|फ़ाइल मैनेजर",
        GALLERY to "गैलरी|फ़ोटो", MUSIC to "म्यूज़िक प्लेयर|म्यूजिक प्लेयर", APPS to "ऐप सेटिंग्स",
        NETWORK to "नेटवर्क सेटिंग्स|नेटवर्क और इंटरनेट की सेटिंग्स", STORAGE to "स्टोरेज सेटिंग्स", LANGUAGE to "भाषा की सेटिंग्स",
        DATE_TIME to "तारीख और समय की सेटिंग्स|तारीख और समय की सेटिंग", ACCESSIBILITY to "सुलभता सेटिंग्स|एक्सेसिबिलिटी सेटिंग्स",
        ask = "क्या तुम # खोल सकते हो|क्या आप # खोल सकते हैं|मुझे # देखनी हैं|मुझे # दिखाओ|" +
            "क्या तुम मुझे # पर ले जा सकते हो|# कहाँ मिलेगी|# कहाँ मिलेगा|मुझे # दिखा सकते हो"
    )

    // Indonesian
    language("buka #|tolong buka #|jalankan #|buka aplikasi #|jalankan aplikasi #", "batalkan|berhenti",
        WIFI to "pengaturan wi-fi|pengaturan wifi|setelan wi-fi", BLUETOOTH to "pengaturan bluetooth|setelan bluetooth",
        DISPLAY to "pengaturan tampilan", SOUND to "pengaturan suara", BATTERY to "pengaturan penghemat baterai",
        SETTINGS to "pengaturan|setelan|pengaturan ponsel", CAMERA to "kamera", CALCULATOR to "kalkulator",
        MAPS to "peta|maps", BROWSER to "peramban|browser", ALARMS to "alarm", CALENDAR to "kalender",
        CONTACTS to "kontak", FILES to "file|pengelola file", GALLERY to "galeri|foto", MUSIC to "pemutar musik",
        APPS to "pengaturan aplikasi", NETWORK to "pengaturan jaringan", STORAGE to "pengaturan penyimpanan|penyimpanan|penyimpanan ponsel",
        LANGUAGE to "pengaturan bahasa|menu bahasa sistem", DATE_TIME to "pengaturan tanggal dan waktu",
        ACCESSIBILITY to "pengaturan aksesibilitas|aksesibilitas",
        ask = "bisa buka #|bisa tolong buka #|saya ingin membuka #|saya ingin melihat #|" +
            "saya ingin melihat halaman #|bisa bantu saya masuk ke menu #|di mana #|" +
            "di mana saya bisa menemukan #|tampilkan #|tampilkan aplikasi #|buka # di ponsel ini|" +
            "tolong arahkan saya ke bagian # di pengaturan ponsel"
    )

    // Italian
    language("apri #|apri # per favore|apri #, per favore|avvia #", "annulla|fermati",
        WIFI to "le impostazioni wi-fi|le impostazioni wifi|le impostazioni del wi-fi",
        BLUETOOTH to "le impostazioni bluetooth", DISPLAY to "le impostazioni dello schermo",
        SOUND to "le impostazioni audio", BATTERY to "le impostazioni di risparmio energetico",
        SETTINGS to "le impostazioni|impostazioni|le impostazioni del telefono",
        CAMERA to "la fotocamera|fotocamera", CALCULATOR to "la calcolatrice", MAPS to "le mappe|maps",
        BROWSER to "il browser", ALARMS to "le sveglie|la sveglia", CALENDAR to "il calendario",
        CONTACTS to "i contatti|la rubrica|rubrica", FILES to "i file|il gestore di file", GALLERY to "la galleria|le foto",
        MUSIC to "il lettore musicale", APPS to "le impostazioni delle app", NETWORK to "le impostazioni di rete",
        STORAGE to "le impostazioni di archiviazione|spazio di archiviazione", LANGUAGE to "le impostazioni della lingua|impostazioni della lingua",
        DATE_TIME to "le impostazioni di data e ora", ACCESSIBILITY to "le impostazioni di accessibilità",
        ask = "puoi aprire #|mi puoi aprire #|vorrei aprire #|mi porti alla schermata dello #|" +
            "vorrei accedere alle #|dove trovo #|fammi vedere #|" +
            "vai alla #|vai alla # del telefono|mi fai vedere #|mi fai vedere la pagina del#"
    )

    // Japanese
    language("#を開いて|#を開いてください|#を開く|#を起動して|#アプリを開いて|#アプリを起動して", "停止|停止して|止めて|キャンセル|中止",
        WIFI to "wi-fi設定|wi-fiの設定|wifi設定|wifiの設定|ワイファイの設定",
        BLUETOOTH to "bluetooth設定|bluetoothの設定|ブルートゥースの設定",
        DISPLAY to "ディスプレイ設定|画面設定", SOUND to "音の設定|サウンド設定",
        BATTERY to "バッテリーセーバーの設定", SETTINGS to "設定|端末の設定|システム設定",
        CAMERA to "カメラ", CALCULATOR to "電卓|計算機", MAPS to "地図|マップ", BROWSER to "ブラウザ|ブラウザー|標準のブラウザ",
        ALARMS to "アラーム|時計", CALENDAR to "カレンダー", CONTACTS to "連絡先|電話帳",
        FILES to "ファイル|ファイルマネージャー", GALLERY to "ギャラリー|写真|フォト",
        MUSIC to "音楽プレーヤー|音楽プレイヤー", APPS to "アプリの設定|アプリ設定|アプリの一覧",
        NETWORK to "ネットワーク設定|ネットワークの設定", STORAGE to "ストレージ設定|ストレージの設定",
        LANGUAGE to "言語設定|言語の設定", DATE_TIME to "日付と時刻の設定",
        ACCESSIBILITY to "ユーザー補助|ユーザー補助の設定",
        ask = "#はどこ|#を開いてくれる|#を開いてもらえる|#を見たい|#を見たいな|#を表示して|#画面を出してもらえる|" +
            "#を出して|#アプリを起動してくれる|#って、どの画面にあるの|#を開いてほしい|#を開いてほしいんだけど"
    )

    // Korean
    language("# 열어|# 열어 줘|# 열어줘|# 열어 주세요|# 열어주세요|# 실행해 줘|# 실행해줘|# 실행해 주세요", "멈춰|멈춰 줘|중지|취소|취소해",
        WIFI to "wi-fi 설정을|wi-fi 설정|와이파이 설정을|와이파이 설정",
        BLUETOOTH to "블루투스 설정을|블루투스 설정", DISPLAY to "디스플레이 설정을|디스플레이 설정",
        SOUND to "소리 설정을|소리 설정", BATTERY to "배터리 절약 설정을|배터리 절약 설정",
        SETTINGS to "설정을|설정|휴대전화 설정을|휴대폰 설정|휴대폰 설정 앱을", CAMERA to "카메라를|카메라|카메라 앱을|카메라 앱", CALCULATOR to "계산기를|계산기",
        MAPS to "지도를|지도|지도 앱을|지도 앱", BROWSER to "브라우저를|브라우저", ALARMS to "알람을|알람|알람 목록을",
        CALENDAR to "달력을|달력|캘린더를|캘린더", CONTACTS to "연락처를|연락처", FILES to "파일 관리자를|파일 관리자",
        GALLERY to "갤러리를|갤러리", MUSIC to "음악 플레이어를|음악 플레이어|음악 앱을|음악 앱", APPS to "앱 설정을|앱 설정",
        NETWORK to "네트워크 설정을|네트워크 설정", STORAGE to "저장공간 설정을|저장공간 설정",
        LANGUAGE to "언어 설정을|언어 설정", DATE_TIME to "날짜 및 시간 설정을|날짜 및 시간 설정",
        ACCESSIBILITY to "접근성 설정을|접근성 설정",
        ask = "# 열어 줄래|# 보여 줄래|# 보여 줘|# 보고 싶어|# 화면으로 가고 싶어|# 어디 있어|" +
            "#으로 들어가 줘|# 띄워 줘|# 메뉴가 어디에 있어|# 화면을 보고 싶은데 보여 줄 수 있어"
    )

    // Marathi
    language("# उघड|# उघडा", "थांब|थांबा|रद्द करा",
        WIFI to "वायफाय सेटिंग्ज|वाय-फाय सेटिंग्ज|wi-fi सेटिंग्ज", BLUETOOTH to "ब्लूटूथ सेटिंग्ज",
        DISPLAY to "डिस्प्ले सेटिंग्ज", SOUND to "आवाजाची सेटिंग्ज", BATTERY to "बॅटरी सेव्हर सेटिंग्ज",
        SETTINGS to "सेटिंग्ज|फोनची सेटिंग्ज", CAMERA to "कॅमेरा", CALCULATOR to "कॅल्क्युलेटर",
        MAPS to "नकाशे|मॅप्स", BROWSER to "ब्राउझर", ALARMS to "अलार्म", CALENDAR to "कॅलेंडर|दिनदर्शिका",
        CONTACTS to "संपर्क", FILES to "फाइल मॅनेजर|फाइल्स", GALLERY to "गॅलरी", MUSIC to "म्युझिक प्लेअर",
        APPS to "अॅप सेटिंग्ज", NETWORK to "नेटवर्क सेटिंग्ज", STORAGE to "स्टोरेज सेटिंग्ज",
        LANGUAGE to "भाषेची सेटिंग्ज", DATE_TIME to "तारीख आणि वेळेची सेटिंग्ज", ACCESSIBILITY to "सुलभता सेटिंग्ज"
    )

    // Malay
    language("buka #|tolong buka #", "batal|berhenti",
        WIFI to "tetapan wi-fi|tetapan wifi", BLUETOOTH to "tetapan bluetooth", DISPLAY to "tetapan paparan",
        SOUND to "tetapan bunyi", BATTERY to "tetapan penjimat bateri", SETTINGS to "tetapan|tetapan telefon",
        CAMERA to "kamera", CALCULATOR to "kalkulator", MAPS to "peta", BROWSER to "pelayar|pelayar web",
        ALARMS to "penggera", CALENDAR to "kalendar", CONTACTS to "kenalan", FILES to "fail|pengurus fail",
        GALLERY to "galeri|foto", MUSIC to "pemain muzik", APPS to "tetapan aplikasi",
        NETWORK to "tetapan rangkaian", STORAGE to "tetapan storan", LANGUAGE to "tetapan bahasa",
        DATE_TIME to "tetapan tarikh dan masa", ACCESSIBILITY to "tetapan kebolehaksesan"
    )

    // Polish
    language("otwórz #|otwórz proszę #", "anuluj|zatrzymaj|przerwij",
        WIFI to "ustawienia wi-fi|ustawienia wifi", BLUETOOTH to "ustawienia bluetooth",
        DISPLAY to "ustawienia wyświetlacza|ustawienia ekranu", SOUND to "ustawienia dźwięku",
        BATTERY to "ustawienia oszczędzania baterii", SETTINGS to "ustawienia|ustawienia telefonu",
        CAMERA to "aparat", CALCULATOR to "kalkulator", MAPS to "mapy", BROWSER to "przeglądarkę",
        ALARMS to "budzik|alarmy", CALENDAR to "kalendarz", CONTACTS to "kontakty", FILES to "pliki|menedżer plików",
        GALLERY to "galerię|zdjęcia", MUSIC to "odtwarzacz muzyki", APPS to "ustawienia aplikacji",
        NETWORK to "ustawienia sieci", STORAGE to "ustawienia pamięci", LANGUAGE to "ustawienia języka",
        DATE_TIME to "ustawienia daty i godziny", ACCESSIBILITY to "ustawienia ułatwień dostępu"
    )

    // Portuguese
    language("abra #|abre #|abrir #|abra #, por favor|abra o aplicativo de #|inicie #|entre no #", "cancelar|cancele|cancela|pare",
        WIFI to "as configurações de wi-fi|as configurações de wifi|as definições de wi-fi",
        BLUETOOTH to "as configurações de bluetooth|as definições de bluetooth|configurações do bluetooth",
        DISPLAY to "as configurações de tela|as definições do ecrã",
        SOUND to "as configurações de som|as definições de som", BATTERY to "as configurações de economia de bateria|o menu da bateria",
        SETTINGS to "as configurações|configurações|as definições|definições|as configurações do telefone",
        CAMERA to "a câmera|a câmara|câmera|câmara", CALCULATOR to "a calculadora|calculadora",
        MAPS to "os mapas|mapas", BROWSER to "o navegador", ALARMS to "os alarmes|o despertador|aba de alarmes",
        CALENDAR to "o calendário|a agenda", CONTACTS to "os contatos|os contactos",
        FILES to "os arquivos|os ficheiros|gerenciador de arquivos", GALLERY to "a galeria|as fotos|a galeria de fotos", MUSIC to "o reprodutor de música",
        APPS to "as configurações de aplicativos", NETWORK to "as configurações de rede|as configurações de rede e internet",
        STORAGE to "as configurações de armazenamento", LANGUAGE to "as configurações de idioma",
        DATE_TIME to "as configurações de data e hora", ACCESSIBILITY to "as configurações de acessibilidade",
        ask = "pode abrir #|pode me levar à #|quero abrir #|quero acessar #|onde estão #|onde fica #|" +
            "onde encontro #|mostre #|mostre # do celular|você pode abrir #|você pode ir pra tela de #"
    )

    // Romanian
    language("deschide #|te rog deschide #", "oprește|anulează|anulare",
        WIFI to "setările wi-fi|setările wifi", BLUETOOTH to "setările bluetooth", DISPLAY to "setările de afișare",
        SOUND to "setările de sunet", BATTERY to "setările de economisire a bateriei",
        SETTINGS to "setările|setările telefonului", CAMERA to "camera|camera foto", CALCULATOR to "calculatorul",
        MAPS to "hărțile", BROWSER to "browserul", ALARMS to "alarmele", CALENDAR to "calendarul",
        CONTACTS to "contactele", FILES to "fișierele", GALLERY to "galeria|fotografiile",
        MUSIC to "playerul de muzică", APPS to "setările pentru aplicații", NETWORK to "setările de rețea",
        STORAGE to "setările de stocare", LANGUAGE to "setările de limbă", DATE_TIME to "setările de dată și oră",
        ACCESSIBILITY to "setările de accesibilitate"
    )

    // Russian
    language("открой #|открыть #|откройте #|запусти #|запустите #", "отмена|отмени|стоп|остановись",
        WIFI to "настройки wi-fi|настройки wifi|настройки вай-фай", BLUETOOTH to "настройки bluetooth|настройки блютуз",
        DISPLAY to "настройки экрана|настройки дисплея|настройкам экрана", SOUND to "настройки звука",
        BATTERY to "настройки энергосбережения", SETTINGS to "настройки|настройки телефона|системные настройки",
        CAMERA to "камеру", CALCULATOR to "калькулятор", MAPS to "карты", BROWSER to "браузер",
        ALARMS to "будильник|будильники", CALENDAR to "календарь", CONTACTS to "контакты",
        FILES to "файлы|файловый менеджер", GALLERY to "галерею|фотографии", MUSIC to "музыкальный плеер|музыкальный проигрыватель",
        APPS to "настройки приложений", NETWORK to "настройки сети", STORAGE to "настройки хранилища",
        LANGUAGE to "настройки языка", DATE_TIME to "настройки даты и времени",
        ACCESSIBILITY to "настройки специальных возможностей|специальные возможности",
        ask = "можешь открыть #|покажи, где находятся #|где находятся #|где найти #|можно перейти к #|" +
            "хочу открыть #|перейди в #|запусти приложение «#»|хочу посмотреть #|как попасть в #"
    )

    // Swedish
    language("öppna #", "avbryt|stopp|stoppa",
        WIFI to "wi-fi-inställningar|wifi-inställningar|wi-fi-inställningarna",
        BLUETOOTH to "bluetooth-inställningar|bluetooth-inställningarna", DISPLAY to "skärminställningarna",
        SOUND to "ljudinställningarna", BATTERY to "inställningarna för batterisparläge",
        SETTINGS to "inställningar|inställningarna|telefonens inställningar", CAMERA to "kameran",
        CALCULATOR to "miniräknaren|kalkylatorn", MAPS to "kartor", BROWSER to "webbläsaren",
        ALARMS to "väckarklockan|alarm", CALENDAR to "kalendern", CONTACTS to "kontakter|mina kontakter",
        FILES to "filer|filhanteraren", GALLERY to "galleriet|foton", MUSIC to "musikspelaren",
        APPS to "appinställningarna", NETWORK to "nätverksinställningarna", STORAGE to "lagringsinställningarna",
        LANGUAGE to "språkinställningarna", DATE_TIME to "inställningarna för datum och tid",
        ACCESSIBILITY to "tillgänglighetsinställningarna"
    )

    // Swahili
    language("fungua #|tafadhali fungua #", "acha|ghairi|simama",
        WIFI to "mipangilio ya wi-fi|mipangilio ya wifi", BLUETOOTH to "mipangilio ya bluetooth",
        DISPLAY to "mipangilio ya skrini", SOUND to "mipangilio ya sauti",
        BATTERY to "mipangilio ya kiokoa betri", SETTINGS to "mipangilio|mipangilio ya simu",
        CAMERA to "kamera", CALCULATOR to "kikokotoo", MAPS to "ramani", BROWSER to "kivinjari",
        ALARMS to "kengele", CALENDAR to "kalenda", CONTACTS to "anwani|anwani zangu", FILES to "faili",
        GALLERY to "picha|matunzio", MUSIC to "kicheza muziki", APPS to "mipangilio ya programu",
        NETWORK to "mipangilio ya mtandao", STORAGE to "mipangilio ya hifadhi", LANGUAGE to "mipangilio ya lugha",
        DATE_TIME to "mipangilio ya tarehe na saa", ACCESSIBILITY to "mipangilio ya ufikivu"
    )

    // Tamil
    language("# திற|# திறக்கவும்", "நிறுத்து|நிறுத்தவும்|ரத்து செய்",
        WIFI to "வைஃபை அமைப்புகளைத்|வைஃபை அமைப்புகளை|wi-fi அமைப்புகளைத்",
        BLUETOOTH to "புளூடூத் அமைப்புகளைத்", DISPLAY to "திரை அமைப்புகளைத்", SOUND to "ஒலி அமைப்புகளைத்",
        BATTERY to "பேட்டரி சேமிப்பு அமைப்புகளைத்", SETTINGS to "அமைப்புகளைத்|அமைப்புகளை|செட்டிங்ஸ்",
        CAMERA to "கேமராவைத்|கேமராவை", CALCULATOR to "கணிப்பானைத்|கால்குலேட்டரைத்", MAPS to "வரைபடத்தைத்",
        BROWSER to "உலாவியைத்", ALARMS to "அலாரத்தைத்", CALENDAR to "நாட்காட்டியைத்|காலெண்டரைத்",
        CONTACTS to "தொடர்புகளைத்", FILES to "கோப்புகளைத்", GALLERY to "கேலரியைத்|புகைப்படங்களைத்",
        MUSIC to "மியூசிக் பிளேயரைத்", APPS to "ஆப்ஸ் அமைப்புகளைத்", NETWORK to "நெட்வொர்க் அமைப்புகளைத்",
        STORAGE to "சேமிப்பக அமைப்புகளைத்", LANGUAGE to "மொழி அமைப்புகளைத்",
        DATE_TIME to "தேதி மற்றும் நேர அமைப்புகளைத்", ACCESSIBILITY to "அணுகல்தன்மை அமைப்புகளைத்"
    )

    // Thai
    language("เปิด#|ช่วยเปิด#|เปิด#ให้หน่อย", "หยุด|ยกเลิก",
        WIFI to "การตั้งค่า wi-fi|การตั้งค่า wifi|การตั้งค่าไวไฟ",
        BLUETOOTH to "การตั้งค่าบลูทูธ|การตั้งค่า bluetooth", DISPLAY to "การตั้งค่าหน้าจอ",
        SOUND to "การตั้งค่าเสียง", BATTERY to "การตั้งค่าโหมดประหยัดแบตเตอรี่",
        SETTINGS to "การตั้งค่า|การตั้งค่าโทรศัพท์", CAMERA to "กล้อง|กล้องถ่ายรูป", CALCULATOR to "เครื่องคิดเลข",
        MAPS to "แผนที่", BROWSER to "เบราว์เซอร์", ALARMS to "นาฬิกาปลุก", CALENDAR to "ปฏิทิน",
        CONTACTS to "รายชื่อติดต่อ|รายชื่อ", FILES to "ไฟล์|ตัวจัดการไฟล์", GALLERY to "แกลเลอรี|รูปภาพ",
        MUSIC to "เครื่องเล่นเพลง", APPS to "การตั้งค่าแอป", NETWORK to "การตั้งค่าเครือข่าย",
        STORAGE to "การตั้งค่าพื้นที่เก็บข้อมูล", LANGUAGE to "การตั้งค่าภาษา",
        DATE_TIME to "การตั้งค่าวันที่และเวลา", ACCESSIBILITY to "การตั้งค่าการช่วยเหลือพิเศษ"
    )

    // Turkish
    language("# aç|lütfen # aç|# başlat|lütfen # başlat", "dur|iptal|iptal et",
        WIFI to "wi-fi ayarlarını|wifi ayarlarını|kablosuz ağ ayarlarını|wi-fi ayarlarına|wifi ayarlarına", BLUETOOTH to "bluetooth ayarlarını|bluetooth ayarlarına",
        DISPLAY to "ekran ayarlarını", SOUND to "ses ayarlarını", BATTERY to "pil tasarrufu ayarlarını",
        SETTINGS to "ayarları|telefon ayarlarını", CAMERA to "kamerayı|kamera uygulamasını", CALCULATOR to "hesap makinesini",
        MAPS to "haritaları|haritalar'ı", BROWSER to "tarayıcıyı", ALARMS to "alarmları",
        CALENDAR to "takvimi|takvim uygulamasını", CONTACTS to "kişileri|rehberi", FILES to "dosyaları|dosya yöneticisini|dosya yöneticisine",
        GALLERY to "galeriyi|fotoğrafları|fotoğraf galerisini", MUSIC to "müzik çaları", APPS to "uygulama ayarlarını|yüklü uygulamaların listesini",
        NETWORK to "ağ ayarlarını", STORAGE to "depolama ayarlarını", LANGUAGE to "dil ayarlarını",
        DATE_TIME to "tarih ve saat ayarlarını", ACCESSIBILITY to "erişilebilirlik ayarlarını",
        ask = "# açar mısın|# görmek istiyorum|beni # götürür müsün|# nasıl açarım|" +
            "# göster|# gir|telefonda # görmek istiyorum"
    )

    // Ukrainian
    language("відкрий #|відкрийте #|відкрити #", "зупинись|зупинися|скасувати|скасуй",
        WIFI to "налаштування wi-fi|налаштування wifi|налаштування вай-фай",
        BLUETOOTH to "налаштування bluetooth", DISPLAY to "налаштування екрана|налаштування дисплея",
        SOUND to "налаштування звуку", BATTERY to "налаштування енергозбереження",
        SETTINGS to "налаштування|налаштування телефону", CAMERA to "камеру", CALCULATOR to "калькулятор",
        MAPS to "карти|мапи", BROWSER to "браузер", ALARMS to "будильник", CALENDAR to "календар",
        CONTACTS to "контакти", FILES to "файли|файловий менеджер", GALLERY to "галерею|фотографії",
        MUSIC to "музичний плеєр", APPS to "налаштування додатків|налаштування застосунків",
        NETWORK to "налаштування мережі", STORAGE to "налаштування сховища", LANGUAGE to "налаштування мови",
        DATE_TIME to "налаштування дати й часу|налаштування дати і часу",
        ACCESSIBILITY to "налаштування спеціальних можливостей"
    )

    // Urdu
    language("# کھولو|# کھولیں", "رکو|رکیں|منسوخ کرو|منسوخ کریں",
        WIFI to "وائی فائی کی ترتیبات|وائی فائی سیٹنگز|wi-fi سیٹنگز", BLUETOOTH to "بلوٹوتھ کی ترتیبات",
        DISPLAY to "ڈسپلے کی ترتیبات", SOUND to "آواز کی ترتیبات", BATTERY to "بیٹری سیور کی ترتیبات",
        SETTINGS to "ترتیبات|سیٹنگز|فون کی ترتیبات", CAMERA to "کیمرہ|کیمرے کی ایپ", CALCULATOR to "کیلکولیٹر",
        MAPS to "نقشے|میپس", BROWSER to "براؤزر", ALARMS to "الارم", CALENDAR to "کیلنڈر",
        CONTACTS to "رابطے", FILES to "فائل مینیجر|فائلیں", GALLERY to "گیلری|تصاویر", MUSIC to "میوزک پلیئر",
        APPS to "ایپس کی ترتیبات", NETWORK to "نیٹ ورک کی ترتیبات", STORAGE to "اسٹوریج کی ترتیبات",
        LANGUAGE to "زبان کی ترتیبات", DATE_TIME to "تاریخ اور وقت کی ترتیبات",
        ACCESSIBILITY to "رسائی کی ترتیبات"
    )

    // Vietnamese
    language("mở #|hãy mở #", "dừng|dừng lại|hủy|hủy bỏ",
        WIFI to "cài đặt wi-fi|cài đặt wifi", BLUETOOTH to "cài đặt bluetooth", DISPLAY to "cài đặt màn hình",
        SOUND to "cài đặt âm thanh", BATTERY to "cài đặt tiết kiệm pin",
        SETTINGS to "cài đặt|phần cài đặt|cài đặt điện thoại", CAMERA to "máy ảnh|camera",
        CALCULATOR to "máy tính", MAPS to "bản đồ", BROWSER to "trình duyệt", ALARMS to "báo thức",
        CALENDAR to "lịch", CONTACTS to "danh bạ", FILES to "tệp|trình quản lý tệp",
        GALLERY to "thư viện ảnh|bộ sưu tập", MUSIC to "trình phát nhạc", APPS to "cài đặt ứng dụng",
        NETWORK to "cài đặt mạng", STORAGE to "cài đặt bộ nhớ", LANGUAGE to "cài đặt ngôn ngữ",
        DATE_TIME to "cài đặt ngày và giờ", ACCESSIBILITY to "cài đặt hỗ trợ tiếp cận"
    )
}
