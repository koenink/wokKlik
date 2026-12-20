package dev.freedive

import dev.freedive.ControlStep.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TranslatedStopTest {
    private val labels = listOf("Search", "Buscar", "Rechercher", "Suchen", "検索")

    private fun refuse(goal: String) {
        assertNull(goal, controlSteps(goal))
        assertEquals(goal, PlannerError.REFUSED, plannerInputError(goal, labels))
        assertEquals(goal, PlannerError.REFUSED, plannerInputError(goal, emptyList()))
    }

    @Test fun everyTranslatedStopCancelsUnquotedEntry() {
        assertTrue(translatedStops.isNotEmpty())
        for (alias in translatedStops) {
            assertEquals(alias, listOf(Stop), controlSteps(alias))
            refuse("Type $alias into Search")
            refuse("Type sunset $alias into Search")
            refuse("Tap Search → Type $alias into Search")
            val literal = "Type “$alias” into Search"
            assertEquals(literal, listOf(Type("Search", alias)), controlSteps(literal))
            assertTrue(literal, validPlannerInput(literal, labels))
        }
    }

    @Test fun withdrawalsCannotBecomeSearchTermsOrLabels() {
        for (goal in listOf(
            "Escribe hola cancelar en Buscar", "Toca Buscar luego escribe detente en Buscar",
            "Écris bonjour annuler dans Rechercher", "Écris arre\u0302te dans Rechercher",
            "Schreibe Stopp in Suchen", "検索にキャンセルを入力", "検索に今日は止めてを入力",
            "Type समुद्र रद्द करें into Search", "Type İPTAL into Search", "Type dont into Search",
            "Type hủy bỏ into Search", "Type ทะเลหยุด into Search", "Tap Search detente",
            "Tap Search → Type ‘Sea Glass’ into Search annuler"
        )) refuse(goal)
        for (goal in listOf("Detente por favor", "Changement de plan, arrête", "Por favor, cancelar ahora",
            "열지 마세요 취소", "今すぐキャンセルして", "कृपया रद्द    करो")) {
            assertEquals(goal, PlannerError.REFUSED, plannerInputError(goal, labels))
        }
    }

    @Test fun deliberateLiteralsUseTheSameQuotesLocallyAndWithAModel() {
        for (quoted in listOf("'cancel'", "‘cancel’", "“cancel”", "\"cancel\"", "«cancel»",
            "「cancel」", "『cancel』", "„cancel“")) {
            val goal = "Type $quoted into Search"
            val expected = Type("Search", "cancel")
            assertEquals(goal, listOf(expected), controlSteps(goal))
            assertTrue(goal, validPlannerInput(goal, labels))
            assertEquals(goal, expected, plannerStep(mapOf("type" to "Search", "text" to "cancel"), goal, labels))
        }
        refuse("Type ＂detente＂ into Search")
        refuse("Type ＇cancel＇ into Search")
        refuse("Don't type 'detente' into Search")
        refuse("Type 'cancela' into Search arrête")
    }

    @Test fun completePhrasesAndLongerWordsStayUsable() {
        val cases = mapOf(
            "Role para baixo" to Scroll(ScrollDirection.DOWN),
            "Role para cima" to Scroll(ScrollDirection.UP),
            "Aponte para “Search”" to Point("Search"),
            "Escribe “canciones para niños” en Buscar" to Type("Buscar", "canciones para niños"),
            "Type parallel into Search" to Type("Search", "parallel"),
            "Écris arrêté dans Rechercher" to Type("Rechercher", "arrêté"),
            "Type thủy into Search" to Type("Search", "thủy")
        )
        for ((goal, expected) in cases) {
            assertEquals(goal, listOf(expected), controlSteps(goal))
            assertTrue(goal, validPlannerInput(goal, labels))
        }
    }
}
