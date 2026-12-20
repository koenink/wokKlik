package dev.freedive

import dev.freedive.ControlStep.*
import dev.freedive.ScrollDirection.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ControlLanguagesTest {
    private fun expect(text: String, vararg steps: ControlStep) =
        assertEquals(text, steps.toList(), controlSteps(text))

    private fun refuse(vararg requests: String) {
        for (request in requests) assertNull(request, controlSteps(request))
    }

    @Test fun eachAdditionalLanguageAcceptsItsOwnWordOrder() {
        expect("اضغط على «بحث»", Tap("بحث"))
        expect("“গান”-এ “Sea Glass” লিখুন", Type("গান", "Sea Glass"))
        expect("Ukaž na „Najít“", Point("Najít"))
        expect("Γράψε «Δοκιμή» στο πεδίο «Τίτλος»", Type("Τίτλος", "Δοκιμή"))
        expect("«صدف» را در «آهنگ» بنویس", Type("آهنگ", "صدف"))
        expect("Vieritä alas", Scroll(DOWN))
        expect("Pindutin ang “Hanapin”", Tap("Hanapin"))
        expect("הקלד “טקסט” בשדה “כותרת”", Type("כותרת", "טקסט"))
        expect("“खोज” पर टैप करें", Tap("खोज"))
        expect("Baca layar", Inspect)
        expect("Indica “Cerca”", Point("Cerca"))
        expect("“제목”에 “바다” 입력해", Type("제목", "바다"))
        expect("“शोध” दाखवा", Point("शोध"))
        expect("Taip “Laut” dalam “Lagu”", Type("Lagu", "Laut"))
        expect("Przewiń w górę", Scroll(UP))
        expect("Toque em “Buscar”", Tap("Buscar"))
        expect("Citește ecranul", Inspect)
        expect("Введи «Море» в поле «Песня»", Type("Песня", "Море"))
        expect("Peka på “Sök”", Point("Sök"))
        expect("Sogeza chini", Scroll(DOWN))
        expect("“தேடல்” என்பதைத் தட்டவும்", Tap("தேடல்"))
        expect("พิมพ์ “ทะเล” ในช่อง “เพลง”", Type("เพลง", "ทะเล"))
        expect("“Ara” öğesine dokun", Tap("Ara"))
        expect("Прокрути вгору", Scroll(UP))
        expect("“گانا” میں “سمندر” لکھیں", Type("گانا", "سمندر"))
        expect("Chỉ vào “Tìm”", Point("Tìm"))
    }

    @Test fun quotedValuesSurviveSequencesAndMixedScripts() {
        val search = arrayOf(Tap("Search"), Type("Song", "Sea Glass"), Tap("Find"))
        expect("Toque em “Search” → Digite “Sea Glass” em “Song” → Toque em “Find”", *search)
        expect("“Search” पर टैप करें -> “Song” में “Sea Glass” लिखें -> “Find” पर टैप करें", *search)
        expect("اضغط على “Search” → “Song”에 “Sea Glass” 입력해 → Нажми на «Find»", *search)
        expect("ВВЕДИ «  Stop → 点击 “Skip” 🪸  » В ПОЛЕ «Song»",
            Type("Song", "  Stop → 点击 “Skip” 🪸  "))
        expect("Ketik \"#1 -> then\" di \"🎵\"", Type("🎵", "#1 -> then"))
        expect("“A” alanına “#” yaz", Type("A", "#"))
    }

    @Test fun missingQuotesAndHiddenCharactersDoNotBecomeArguments() {
        refuse("Toque em Buscar", "Toque em #", "Digite % em #", "Tocca “Cerca”,", "Ketik Y di “Song”",
            "Ketik “Y” di Song", "Wpisz „A“ w polu B", "اضغط على “بحث", "Pindutin ang “ ”",
            "“#” öğesine dokun “A”", "“Search” पर टैप करें\u200B", "Нажми на «A\u202E»", "읽기\u0001",
            "Γράψε «» στο πεδίο «Τίτλος»", "แตะ “ Search ”", "Näytä kohta “A”“B”",
            "“Song”에 “${"a".repeat(MAX_ENTRY + 1)}” 입력해", "Gusa “${"b".repeat(MAX_LABEL + 1)}”")
    }

    @Test fun aWithdrawalOrInvalidPartCancelsTheWholePlan() {
        refuse("Não toque em “Buscar”", "لا تضغط على «بحث»", "“खोज” पर टैप न करें",
            "Не нажимай на «Поиск»", "Tekan “Search” jangan", "Tocca “Search” e annulla",
            "Tocca “Search”Tocca “Find”", "Ketuk “Search” -> “Find”", "Gusa “A” → Soma skrini",
            "Taip “A” dalam “Song” → Batal", "Klepni na „A“ → Ukaž na „B“",
            "Σταμάτα → Πάτησε στο «A»", "Tap A → Nhấn vào B")
    }

    @Test fun sensitiveActionsStillRequireManualHandling() {
        val button = ControlTarget("Delete", ControlNode("0.1", 1, "Button", null, null), 0, 0, 100, 50,
            clickable = true)
        val field = ControlTarget("Search", ControlNode("0.2", 2, "EditText", null, null), 0, 55, 100, 100,
            editor = true, editable = true)
        val screen = ControlScreen("dev.example", 4, listOf(button, field))
        for (goal in listOf("Toque em “Delete”", "“Search” में “password” लिखें", "Nhập “验证码” vào ô “Search”")) {
            val step = requireNotNull(controlSteps(goal)).single()
            assertEquals(goal, Decision.MANUAL, screen.decision(step, model = false, quick = true))
        }
    }
}
