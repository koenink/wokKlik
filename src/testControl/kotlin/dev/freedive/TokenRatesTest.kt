package dev.freedive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TokenRatesTest {
    @Test fun useBothRatesAndActualTokenCounts() {
        val rates = requireNotNull(TokenRates.parse("0,5", "2"))
        assertEquals("USD 0.001", rates.price(PlannerUsage(1000, 250)))
        assertEquals("USD 0.000002", rates.price(PlannerUsage(0, 1)))
        assertEquals("< USD 0.000001", rates.price(PlannerUsage(1, 0)))
        assertEquals("USD 0", requireNotNull(TokenRates.parse("0", "0")).price(PlannerUsage(5000, 300)))
    }

    @Test fun neverTreatMissingPricesAsFree() {
        for (rate in listOf("", "-1", "1e5", "NaN", "Infinity", "0.0000001", "1.1.1")) {
            assertNull(TokenRates.parse(rate, "1"))
            assertNull(TokenRates.parse("1", rate))
        }
    }
}
