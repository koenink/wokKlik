package dev.freedive

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DemoDetailTest {
    private val tide = Item(1, "Tide")
    private val expected = "Tide · High water at noon"
    private val english = mapOf(
        R.string.tide_detail to expected,
        R.string.reef_detail to "Reef · Sheltered lagoon"
    )

    private fun Item.matches(text: String, visible: Boolean) =
        verifiesDetail(text, visible, english::getValue)

    @Test fun detailMustMatchTheActiveLanguage() {
        val translated = "Tide · 正午涨潮"
        assertTrue(tide.verifiesDetail(translated, true) { translated })
        assertFalse(tide.verifiesDetail(expected, true) { translated })
    }

    @Test fun onlyTheCompleteVisibleDetailVerifies() {
        assertTrue(tide.matches(expected, visible = true))
        assertTrue(Item(2, "Reef").matches("Reef · Sheltered lagoon", visible = true))
        assertFalse(tide.matches(expected, visible = false))
        assertFalse(tide.matches("Tide · Sheltered lagoon", visible = true))
        assertFalse(tide.matches("Tide · ", visible = true))
        assertFalse(tide.copy(id = 3).matches(expected, visible = true))
        assertFalse(tide.copy(enabled = false).matches(expected, visible = true))
    }
}
