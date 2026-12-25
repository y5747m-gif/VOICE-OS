package ai.faresblur.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShieldRulesTest {
    @Test fun domainTokensSparePlaceNames() {
        assertFalse(DomainRules.isBlocked("essex.gov.uk", emptySet(), emptySet()))
        assertTrue(DomainRules.isBlocked("sex.com", emptySet(), emptySet()))
        assertTrue(DomainRules.isBlocked("m.pornhub.com", emptySet(), setOf("example.com")))
        assertFalse(DomainRules.isBlocked("m.pornhub.com", emptySet(), setOf("pornhub.com")))
    }

    @Test fun userListsWinInOrder() {
        // Allow list first, then the user block list, then the shipped suffixes.
        assertFalse(DomainRules.isBlocked("example.com", setOf("example.com"), setOf("example.com")))
        assertTrue(DomainRules.isBlocked("news.example.com", setOf("example.com"), emptySet()))
        assertFalse(DomainRules.isBlocked("example.com", emptySet(), emptySet()))
        assertTrue(DomainRules.isBlocked("xnxx.com", setOf("xnxx.com"), emptySet()))
    }

    @Test fun keywordDecisionsNeverCarryPageText() {
        val decision = ShieldDecider.keywordInText("hello secretword world", setOf("secretword"))
        assertEquals(ShieldDecision.Block(BlockCategory.TEXT, ""), decision)
        assertEquals(BlockCategory.TEXT, (decision as ShieldDecision.Block).category)
        assertEquals("", decision.label)
    }

    @Test fun arabicKeywordsSurviveNormalisation() {
        val decision = ShieldDecider.keywordInText("افــلام إباحية", emptySet())
        assertEquals(BlockCategory.TEXT, (decision as ShieldDecision.Block).category)
    }

    @Test fun blockedAppsMatchByPackageOnly() {
        assertEquals(
            ShieldDecision.Block(BlockCategory.APP, "com.example.app"),
            ShieldDecider.foregroundApp("com.example.app", setOf("com.example.app")),
        )
        assertEquals(ShieldDecision.Allow, ShieldDecider.foregroundApp("com.example.other", setOf("com.example.app")))
        assertEquals(ShieldDecision.Allow, ShieldDecider.foregroundApp(null, setOf("com.example.app")))
    }

    @Test fun blurLevelsGetStrongerAndFallBackToMedium() {
        assertTrue(BlurLevel.LIGHT.tileDivisor < BlurLevel.MEDIUM.tileDivisor)
        assertTrue(BlurLevel.MEDIUM.tileDivisor < BlurLevel.STRONG.tileDivisor)
        assertEquals(BlurLevel.MEDIUM, BlurLevel.fromKey("missing"))
        assertEquals(BlurLevel.STRONG, BlurLevel.fromKey("strong"))
    }
}
