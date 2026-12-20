package dev.freedive

import org.junit.Assert.*
import org.junit.Test

class ProviderSignInTest {
    @Test fun mismatchedOrAmbiguousCallbacksNeverYieldACode() {
        fun callback(query: String) = loginCallback("GET /auth/callback?$query HTTP/1.1", "pending")
        assertNull(callback("state=pending&error=access_denied&code=ignored"))
        assertEquals("a+b", callback("state=pending&code=a%2Bb")?.code)
        for (query in listOf("state=pending", "code=missing", "state=old&code=x", "state=pending&code=",
            "state=old&state=pending&code=x", "state=pending&code=a&%63ode=b", "state=pending&code=x%0A",
            "state=pending&code=x&client_id=one&client_id=two")) {
            assertThrows(IllegalArgumentException::class.java) { callback(query) }
        }
        assertThrows(IllegalArgumentException::class.java) {
            loginCallback("GET /wrong?state=pending&code=x HTTP/1.1", "pending")
        }
    }

    @Test fun onlyTheRequestedProviderMayUseTheBrowserCredential() {
        val account = ProviderAccount.openRouter("fake-test")
        for (provider in ModelProvider.entries) {
            val config = PlannerConfig(provider.url, "model", provider = provider, account = account)
            assertEquals(provider == ModelProvider.OPENROUTER, config.isValid)
        }
        assertFalse(PlannerConfig(ModelProvider.OPENROUTER.url, "model", "other",
            provider = ModelProvider.OPENROUTER, account = account).isValid)
        assertNull(PlannerConfig("https://wrong.example/v1", "model", provider = ModelProvider.OPENROUTER,
            account = account).modelsEndpoint)
    }

    @Test fun searchProposalsMustCopyTheGoalAndCannotUseScreenData() {
        val goal = "Where can I watch glass frogs climbing trees?"
        assertNull(controlSteps(goal))
        assertTrue(validPlannerInput(goal, emptyList()))
        fun propose(text: String, topic: String, site: SearchSite = SearchSite.YOUTUBE, labels: List<String> = emptyList()) =
            PlannerResult(listOf(ControlStep.Open(WebSearch(site, topic)))).checkedFor(text, labels).error
        assertNull(propose(goal, "glass frogs climbing trees"))
        assertNull(propose("search for tulips", "tulips", SearchSite.GOOGLE))
        assertEquals(PlannerError.INVALID_REPLY, propose(goal, "frogs climbing", labels = listOf("frogs climbing")))
        assertEquals(PlannerError.INVALID_REPLY, propose(goal, "frog"))
        assertEquals(PlannerError.INVALID_REPLY, propose(goal, "other query"))
        assertEquals(PlannerError.INVALID_REPLY, propose("search for tulips", "tulips"))
        assertEquals(PlannerError.INVALID_REPLY, propose("open clock", "clock"))
        assertEquals(PlannerError.INVALID_REPLY, propose("don't search for tulips", "tulips"))
    }
}
