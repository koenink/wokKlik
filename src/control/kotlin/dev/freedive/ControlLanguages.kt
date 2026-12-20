package dev.freedive

import dev.freedive.ControlStep.*

private enum class Phrase { TAP, POINT, FIELD_FIRST, TEXT_FIRST, INSPECT, UP, DOWN }

private val phrases = buildMap<String, Phrase> {
    // # is the quoted label. % is the exact text to enter.
    fun language(tap: String, point: String, type: String, inspect: String, up: String, down: String) {
        fun add(text: String, phrase: Phrase) {
            val key = text.lowercase().replace('#', '\u0001').replace('%', '\u0001')
            val previous = put(key, phrase)
            check(previous == null || previous == phrase)
        }
        add(tap, Phrase.TAP)
        add(point, Phrase.POINT)
        add(type, if (type.indexOf('#') < type.indexOf('%')) Phrase.FIELD_FIRST else Phrase.TEXT_FIRST)
        add(inspect, Phrase.INSPECT)
        add(up, Phrase.UP)
        add(down, Phrase.DOWN)
    }

    // Arabic
    language("اضغط على #", "أشر إلى #", "اكتب % في #",
        "اقرأ الشاشة", "مرر لأعلى", "مرر لأسفل")
    // Bengali
    language("#-এ ট্যাপ করুন", "# দেখান", "#-এ % লিখুন",
        "স্ক্রিন পড়ুন", "উপরে স্ক্রল করুন", "নিচে স্ক্রল করুন")
    // Czech
    language("Klepni na #", "Ukaž na #", "Napiš % do pole #",
        "Přečti obrazovku", "Posuň nahoru", "Posuň dolů")
    // Greek
    language("Πάτησε στο #", "Δείξε το #", "Γράψε % στο πεδίο #",
        "Διάβασε την οθόνη", "Κύλιση προς τα πάνω", "Κύλιση προς τα κάτω")
    // Persian
    language("روی # بزن", "# را نشان بده", "% را در # بنویس",
        "صفحه را بخوان", "به بالا اسکرول کن", "به پایین اسکرول کن")
    // Finnish
    language("Napauta kohtaa #", "Näytä kohta #", "Kirjoita % kenttään #",
        "Lue näyttö", "Vieritä ylös", "Vieritä alas")
    // Filipino
    language("Pindutin ang #", "Ituro ang #", "I-type ang % sa #",
        "Basahin ang screen", "Mag-scroll pataas", "Mag-scroll pababa")
    // Hebrew
    language("לחץ על #", "הצבע על #", "הקלד % בשדה #",
        "קרא את המסך", "גלול למעלה", "גלול למטה")
    // Hindi
    language("# पर टैप करें", "# दिखाएँ", "# में % लिखें",
        "स्क्रीन पढ़ें", "ऊपर स्क्रॉल करें", "नीचे स्क्रॉल करें")
    // Indonesian
    language("Ketuk #", "Tunjukkan #", "Ketik % di #",
        "Baca layar", "Gulir ke atas", "Gulir ke bawah")
    // Italian
    language("Tocca #", "Indica #", "Scrivi % nel campo #",
        "Leggi lo schermo", "Scorri in su", "Scorri in giù")
    // Korean
    language("# 항목을 탭해", "# 위치를 표시해", "#에 % 입력해",
        "화면 읽기", "위로 스크롤", "아래로 스크롤")
    // Marathi
    language("# वर टॅप करा", "# दाखवा", "# मध्ये % लिहा",
        "स्क्रीन वाचा", "वर स्क्रोल करा", "खाली स्क्रोल करा")
    // Malay
    language("Ketik pada #", "Tunjukkan #", "Taip % dalam #",
        "Baca skrin", "Tatal ke atas", "Tatal ke bawah")
    // Polish
    language("Dotknij #", "Wskaż #", "Wpisz % w polu #",
        "Odczytaj ekran", "Przewiń w górę", "Przewiń w dół")
    // Portuguese
    language("Toque em #", "Aponte para #", "Digite % em #",
        "Leia a tela", "Role para cima", "Role para baixo")
    // Romanian
    language("Atinge #", "Arată-mi #", "Scrie % în câmpul #",
        "Citește ecranul", "Derulează în sus", "Derulează în jos")
    // Russian
    language("Нажми на #", "Покажи #", "Введи % в поле #",
        "Прочитай экран", "Прокрути вверх", "Прокрути вниз")
    // Swedish
    language("Tryck på #", "Peka på #", "Skriv % i fältet #",
        "Läs skärmen", "Rulla uppåt", "Rulla nedåt")
    // Swahili
    language("Gusa #", "Onyesha #", "Andika % kwenye #",
        "Soma skrini", "Sogeza juu", "Sogeza chini")
    // Tamil
    language("# என்பதைத் தட்டவும்", "# என்பதைக் காட்டவும்", "# புலத்தில் % எனத் தட்டச்சு செய்யவும்",
        "திரையைப் படிக்கவும்", "மேலே உருட்டவும்", "கீழே உருட்டவும்")
    // Thai
    language("แตะ #", "ชี้ไปที่ #", "พิมพ์ % ในช่อง #",
        "อ่านหน้าจอ", "เลื่อนขึ้น", "เลื่อนลง")
    // Turkish
    language("# öğesine dokun", "# öğesini işaret et", "# alanına % yaz",
        "Ekranı oku", "Yukarı kaydır", "Aşağı kaydır")
    // Ukrainian
    language("Натисни на #", "Покажи #", "Введи % у поле #",
        "Прочитай екран", "Прокрути вгору", "Прокрути вниз")
    // Urdu
    language("# پر ٹیپ کریں", "# دکھائیں", "# میں % لکھیں",
        "اسکرین پڑھیں", "اوپر اسکرول کریں", "نیچے اسکرول کریں")
    // Vietnamese
    language("Nhấn vào #", "Chỉ vào #", "Nhập % vào ô #",
        "Đọc màn hình", "Cuộn lên", "Cuộn xuống")
}

internal fun localizedScreenStep(
    body: String,
    slot: Regex,
    label: (String) -> String?,
    type: (String, String) -> Type?
): ControlStep? {
    // Only the parser can supply a slot. Never match unquoted text as an argument.
    val args = ArrayList<String>(2)
    val key = slot.replace(body) {
        args.add(it.value)
        "\u0001"
    }.lowercase()
    return when (phrases[key]) {
        Phrase.TAP -> Tap(label(args.single()) ?: return null)
        Phrase.POINT -> Point(label(args.single()) ?: return null)
        Phrase.FIELD_FIRST -> type(args[0], args[1])
        Phrase.TEXT_FIRST -> type(args[1], args[0])
        Phrase.INSPECT -> Inspect
        Phrase.UP -> Scroll(ScrollDirection.UP)
        Phrase.DOWN -> Scroll(ScrollDirection.DOWN)
        null -> null
    }
}
