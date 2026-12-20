package dev.freedive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WebSearchTest {
    private fun google(query: String) = WebSearch(SearchSite.GOOGLE, query)
    private fun youtube(query: String) = WebSearch(SearchSite.YOUTUBE, query)

    @Test fun theSiteComesOnlyFromTheUsersWords() {
        assertEquals(google("tide pools"), webSearch("Search Google for tide pools"))
        assertEquals(youtube("otters"), webSearch("Open YouTube and search for otters"))
        assertEquals(youtube("puffins"), webSearch("Look up puffins on YouTube"))
        assertEquals(google("sea glass"), webSearch("Google “sea glass”"))
        assertEquals(google("kelp forests"), webSearch("look up kelp forests"))
        assertEquals(youtube("熊猫"), webSearch("请在YouTube上搜索 熊猫"))
        assertEquals(google("熊猫"), webSearch("在谷歌上搜索熊猫"))
    }

    @Test fun aRequiredSiteCannotBeAssumed() {
        assertNull(webSearch("Search for puffins", requireSite = true))
        assertNull(webSearch("搜索熊猫", requireSite = true))
        assertEquals(google("puffins"), webSearch("google puffins", requireSite = true))
        assertEquals(youtube("puffins"), webSearch("Search YouTube for puffins", requireSite = true))
    }

    @Test fun localScopesSecondStepsAndSecretsNeverReachTheWeb() {
        for (phrase in listOf(
            "Search for my photos", "Search for puffins here", "Look up otters in this app",
            "Search Google for puffins instead", "Search for puffins then tap Send", "Search for puffins and delete",
            "Search Google for password reset", "Search Google for 123456", "Search Google for 1234 5678",
            "Search the web for", "Search Google for puffins, actually never mind", "搜索验证码", "搜索熊猫然后点击",
            "Search Google for “unclosed", "Search for puffins don't"
        )) assertNull(phrase, webSearch(phrase))
    }

    @Test fun aQueryMustBeOneShortLabel() {
        assertEquals("Camera", requestedLabel("Camera"))
        assertEquals("Été 2030", requestedLabel("Été 2030"))
        for (target in listOf("", " Camera", "Camera and Clock", "Camera, Clock", "停止", "请停", "Don’t open",
            "Open Camera", "Camera?", "a".repeat(81), "Cam\u200bera")) {
            assertNull(target, requestedLabel(target))
        }
    }
}
