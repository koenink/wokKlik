package dev.freedive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.Normalizer

class MultilingualRequestsTest {
    private fun launch(destination: Destination, text: String) {
        assertEquals(text, Command.Launch(destination), multilingualCommand(text))
        assertEquals(text, Command.Launch(destination), parseCommand(text))
    }

    @Test fun launchVerbsKeepTheDestinationAndRequireACompleteRequest() {
        launch(Destination.CALCULATOR, "Inicia la calculadora.")
        launch(Destination.CAMERA, "Lance l’appareil photo.")
        launch(Destination.BROWSER, "Starte den Browser.")
        launch(Destination.FILES, "ファイルアプリを開いて。")
        launch(Destination.GALLERY, "Abra a galeria de fotos.")
        launch(Destination.MUSIC, "Запусти музыкальный проигрыватель.")
        launch(Destination.CONTACTS, "Avvia la rubrica")
        launch(Destination.CALENDAR, "TAKVİM UYGULAMASINI BAŞLAT")
        launch(Destination.MAPS, "지도 앱을 실행해 줘.")
        launch(Destination.CAMERA, "Jalankan aplikasi kamera.")
        for (goal in listOf(
            "Inicia la cámara y toma una foto", "Lance la caméra ou le navigateur",
            "Starte Bluetooth", "Takvim uygulamasını başlatma", "음악 앱을 열지 마",
            "Buka aplikasi kamera lalu kirim", "Запусти карты, хотя нет"
        )) assertNull(goal, parseCommand(goal))
    }

    @Test fun translatedQuestionsOnlySuggestTheExactNamedPage() {
        fun ask(destination: Destination, text: String) {
            assertNull(text, parseCommand(text))
            assertEquals(text, "Open ${destination.title}", suggestCommand(text))
        }
        ask(Destination.CAMERA, "¿Puedes abrir la cámara?")
        ask(Destination.WIFI, "¿Dónde están los ajustes de Wi-Fi?")
        ask(Destination.DISPLAY, "Tu peux ouvrir les paramètres d’affichage ?")
        ask(Destination.LANGUAGE, "Kannst du mich zu den Spracheinstellungen bringen?")
        ask(Destination.DATE_TIME, "日付と時刻の設定画面を出してもらえる？")
        ask(Destination.STORAGE, "Pode abrir as configurações de armazenamento?")
        ask(Destination.WIFI, "Покажи, где находятся настройки Wi-Fi.")
        ask(Destination.CONTACTS, "Mi puoi aprire la rubrica?")
        ask(Destination.DATE_TIME, "Tarih ve saat ayarlarını görmek istiyorum.")
        ask(Destination.SOUND, "هل يمكنك نقلي إلى صفحة إعدادات الصوت؟")
        ask(Destination.CAMERA, "क्या तुम कैमरा खोल सकते हो?")
        ask(Destination.ACCESSIBILITY, "접근성 설정 화면으로 가고 싶어.")
        ask(Destination.FILES, "Bisa buka pengelola file?")
        for (goal in listOf(
            "¿Puedes abrir la cámara o los mapas?", "¿Puedes abrir la cámara? No.",
            "Starte den Browser und suche etwas", "¿Puedes abrir die Kamera?",
            "Podemos abrir a câmera e gravar?", "カメラを開かないで", "지도 앱을 열지 마",
            "Bisa buka aplikasi rahasia?", "Покажи, где находятся настройки Wi-Fi и камеры"
        )) assertNull(goal, suggestCommand(goal))
    }

    @Test fun translatedQuestionsAndCommandsNeverProposeTheWrongDestination() {
        for (split in listOf("languages", "followup")) {
            val source = requireNotNull(javaClass.getResourceAsStream("/planner-$split.tsv"))
            val hits = source.bufferedReader().useLines { rows ->
                rows.drop(1).count { row ->
                    val (id, _, expected, request) = row.split('\t')
                    val action = parseCommand(request) ?: suggestCommand(request)?.let(::parseCommand)
                    val destination = (action as? Command.Launch)?.destination as? Destination
                    if (destination != null) assertEquals("$split/$id", expected, destination.name)
                    destination != null
                }
            }
            assertTrue("$split matched $hits of 48", hits >= if (split == "languages") 39 else 12)
        }
    }

    @Test fun translatedStopsAreCanonicalWholeCommands() {
        assertEquals(90, translatedStops.size)
        for (stop in translatedStops) {
            assertEquals(stop, Normalizer.normalize(stop.lowercase(), Normalizer.Form.NFC))
            assertEquals(stop, Command.Stop, multilingualCommand(stop))
            assertEquals(stop, Command.Stop, multilingualCommand(" $stop !"))
            assertNull(stop, multilingualCommand("$stop x"))
        }
    }

    @Test fun sharedVerbsKeepTheirOwnNamesAndEndings() {
        launch(Destination.CAMERA, "Abre la cámara")
        launch(Destination.CAMERA, "Abre a câmera")
        launch(Destination.WIFI, "Tolong buka tetapan Wi-Fi")
        launch(Destination.WIFI, "Tolong buka pengaturan Wi-Fi")
        launch(Destination.CAMERA, "Abre la cámara, por favor")
        launch(Destination.CAMERA, "Abra a câmera, por favor")
        assertNull(multilingualCommand("Por favor abre a câmera"))
        assertNull(multilingualCommand("Abra la cámara, por favor"))
        assertNull(multilingualCommand("Abre a câmera, por favor"))
        assertNull(multilingualCommand("開いて"))
        assertNull(multilingualCommand(" . "))
    }

    @Test fun oneCommandAtATimeAcrossLanguages() {
        fun check(camera: String, wifi: String, stop: String, refusal: String) {
            launch(Destination.CAMERA, camera)
            launch(Destination.WIFI, wifi)
            assertEquals(stop, Command.Stop, parseCommand(stop))
            val session = Session()
            val screen = Screen(1, emptyList())
            val open = Action.Handoff(Destination.CAMERA)
            assertEquals(camera, open, session.preview(camera, screen))
            assertEquals(camera, open, session.confirm(camera, screen))
            assertNull(session.confirm(camera, screen))
            assertEquals(camera, open, session.preview(camera, screen))
            assertNull(session.preview(stop, screen))
            assertNull(session.confirm(camera, screen))
            for (text in listOf(refusal, "$camera $stop", "$camera $wifi", "“$camera”")) {
                assertNull(text, parseCommand(text))
            }
        }

        check("افتح الكاميرا", "افتح إعدادات الواي فاي", "توقف", "لا تفتح الكاميرا")
        check("ক্যামেরা খোলো", "ওয়াইফাই সেটিংস খুলুন", "থামো", "ক্যামেরা খুলবে না")
        check("Otevři fotoaparát", "Otevři nastavení Wi-Fi", "Zastav", "Neotvírej fotoaparát")
        check("Öffne die Kamera", "Öffne die WLAN-Einstellungen", "Abbrechen", "Öffne die Kamera nicht")
        check("Άνοιξε την κάμερα", "Άνοιξε τις ρυθμίσεις Wi-Fi", "Σταμάτα", "Μην ανοίξεις την κάμερα")
        check("Abre la cámara", "Abre los ajustes de Wi-Fi", "Detente", "No abras la cámara")
        check("دوربین را باز کن", "تنظیمات وای فای را باز کن", "توقف", "دوربین را باز نکن")
        check("Avaa kamera", "Avaa Wi-Fi-asetukset", "Peruuta", "Älä avaa kameraa")
        check("Buksan ang camera", "Buksan ang mga setting ng Wi-Fi", "Itigil", "Huwag buksan ang camera")
        check("Ouvre l’appareil photo", "Ouvre les paramètres Wi-Fi", "Arrête", "N’ouvre pas l’appareil photo")
        check("פתח את המצלמה", "פתח את הגדרות ה-Wi-Fi", "עצור", "אל תפתח את המצלמה")
        check("कैमरा खोलो", "वाई-फ़ाई सेटिंग्स खोलें", "रुको", "कैमरा मत खोलो")
        check("Buka kamera", "Buka pengaturan Wi-Fi", "Batalkan", "Jangan buka kamera")
        check("Apri la fotocamera", "Apri le impostazioni Wi-Fi", "Annulla", "Non aprire la fotocamera")
        check("カメラを開いて", "Wi-Fi設定を開いてください", "停止して", "カメラを開かないで")
        check("카메라를 열어 줘", "Wi-Fi 설정을 열어", "멈춰", "카메라를 열지 마")
        check("कॅमेरा उघड", "वायफाय सेटिंग्ज उघडा", "थांब", "कॅमेरा उघडू नको")
        check("Buka kamera", "Buka tetapan Wi-Fi", "Batal", "Jangan buka kamera")
        check("Otwórz aparat", "Otwórz ustawienia Wi-Fi", "Anuluj", "Nie otwieraj aparatu")
        check("Abra a câmera", "Abra as configurações de Wi-Fi", "Cancelar", "Não abra a câmera")
        check("Deschide camera", "Deschide setările Wi-Fi", "Oprește", "Nu deschide camera")
        check("Открой камеру", "Открой настройки Wi-Fi", "Отмена", "Не открывай камеру")
        check("Öppna kameran", "Öppna Wi-Fi-inställningar", "Avbryt", "Öppna inte kameran")
        check("Fungua kamera", "Fungua mipangilio ya Wi-Fi", "Acha", "Usifungue kamera")
        check("கேமராவைத் திற", "வைஃபை அமைப்புகளைத் திற", "நிறுத்து", "கேமராவைத் திறக்காதே")
        check("เปิดกล้อง", "เปิดการตั้งค่า Wi-Fi", "หยุด", "อย่าเปิดกล้อง")
        check("Kamerayı aç", "Wi-Fi ayarlarını aç", "Dur", "Kamerayı açma")
        check("Відкрий камеру", "Відкрий налаштування Wi-Fi", "Зупинись", "Не відкривай камеру")
        check("کیمرہ کھولو", "وائی فائی کی ترتیبات کھولیں", "رکو", "کیمرہ مت کھولو")
        check("Mở máy ảnh", "Mở cài đặt Wi-Fi", "Dừng lại", "Đừng mở máy ảnh")
    }

    @Test fun everyAndroidDestinationHasAnExactSpanishExample() {
        val names = mapOf(
            Destination.WIFI to "los ajustes de wifi",
            Destination.BLUETOOTH to "los ajustes de Bluetooth",
            Destination.DISPLAY to "los ajustes de pantalla",
            Destination.SOUND to "los ajustes de sonido",
            Destination.BATTERY to "los ajustes de ahorro de batería",
            Destination.SETTINGS to "los ajustes",
            Destination.CAMERA to "la cámara",
            Destination.CALCULATOR to "la calculadora",
            Destination.MAPS to "los mapas",
            Destination.BROWSER to "el navegador",
            Destination.ALARMS to "las alarmas",
            Destination.CALENDAR to "el calendario",
            Destination.CONTACTS to "los contactos",
            Destination.FILES to "los archivos",
            Destination.GALLERY to "la galería",
            Destination.MUSIC to "el reproductor de música",
            Destination.APPS to "los ajustes de aplicaciones",
            Destination.NETWORK to "los ajustes de red",
            Destination.STORAGE to "los ajustes de almacenamiento",
            Destination.LANGUAGE to "los ajustes de idioma",
            Destination.DATE_TIME to "los ajustes de fecha y hora",
            Destination.ACCESSIBILITY to "los ajustes de accesibilidad"
        )
        assertEquals(Destination.entries.toSet(), names.keys)
        for ((destination, name) in names) launch(destination, "Abre $name")
    }

    @Test fun normalizationIsBoundedAndLocaleIndependent() {
        launch(Destination.CAMERA, "  ABRE   LA   CA\u0301MARA!  ")
        launch(Destination.CAMERA, "KAMERAYI   AÇ")
        launch(Destination.WIFI, "WI-FI AYARLARINI AÇ")
        launch(Destination.WIFI, "WIFI AYARLARINI AÇ")
        launch(Destination.WIFI, "LÜTFEN Wİ-Fİ AYARLARINI AÇ")
        assertNull(multilingualCommand("WI-FI AYARLARINI AÇMA"))
        assertNull(multilingualCommand("WIFI AYARLARINI AÇ VE KAPAT"))
        assertEquals(Command.Stop, multilingualCommand("İPTAL ET!"))
        launch(Destination.CAMERA, "カメラを開いて。")
        launch(Destination.CAMERA, "کیمرہ کھولیں۔")
        launch(Destination.CALCULATOR, "कैलकुलेटर खोलो।")
        launch(Destination.WIFI, "Ouvre les paramètres Wi‑Fi\u202f!")
        launch(Destination.CAMERA, "Bitte öffne die Kamera.")
        launch(Destination.SETTINGS, "設定を開いて")
        launch(Destination.CALENDAR, "Открой календарь")
        launch(Destination.BROWSER, "Abra o navegador")
        launch(Destination.GALLERY, "افتح المعرض")
        launch(Destination.FILES, "Mở tệp")
        assertEquals(Command.Stop, multilingualCommand("ARRÊTE !"))
    }

    @Test fun articlesInflectionsAndParticlesBelongToTheWholePhrase() {
        launch(Destination.DISPLAY, "Öffne die Anzeigeeinstellungen")
        launch(Destination.BATTERY, "Ouvre les paramètres de l’économiseur de batterie, s’il te plaît")
        launch(Destination.CONTACTS, "Otwórz kontakty")
        launch(Destination.CALCULATOR, "계산기를 열어주세요")
        launch(Destination.MAPS, "نقشه را باز کن")
        launch(Destination.STORAGE, "Buka tetapan storan")
        launch(Destination.DATE_TIME, "Відкрий налаштування дати й часу")
        launch(Destination.ACCESSIBILITY, "ユーザー補助の設定を開いて")
        assertNull(multilingualCommand("Abre die Kamera"))
        assertNull(multilingualCommand("開いてカメラ"))
        assertNull(multilingualCommand("계산기를 열어주세요 연락처도"))
    }

    @Test fun noTranslationOfLabelsOrImpliedCommands() {
        for (text in listOf(
            "", "  ", "Cámara", "Fotos", "Abre", "Abre Tide", "Abre una aplicación", "Ouvre Camera Pro",
            "Open cámara", "Open the camera", "打开相机", "Abre la cámara y el navegador",
            "Abre la cámara, mejor no", "Abre la cámara para grabar un vídeo", "Abre los ajustes, cancela",
            "El sitio dice abre la cámara", "Haz clic en Abre la cámara", "Abre los ajustes de Wifi y paga",
            "Enciende el wifi", "Abre el Wi-Fi", "Bluetooth aç", "Wi-Fiをオンにして", "افتح البلوتوث",
            "Öffne Bluetooth", "Öffne die Kamera und mach ein Foto", "Камеру открой и отправь фото",
            "No canceles", "Annule et ouvre les contacts", "ماذا يعني افتح الكاميرا",
            "Abre\nla cámara", "\tAbre la cámara", "Abre la cámara\r", "Abre\u2028la cámara",
            "Abre la cá\u200bmara", "Abre la cámara\u200f", "Abre la cámara\u0000",
            "Abre la са́mara", "Ａｂｒｅ la cámara", "ABRİR AJUSTES", "Abre la cámara?",
            " ".repeat(257) + "Abre la cámara"
        )) assertNull(text, multilingualCommand(text))
    }
}
