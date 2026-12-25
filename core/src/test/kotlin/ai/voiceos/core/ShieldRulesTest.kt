package ai.voiceos.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShieldRulesTest {
    @Test fun shieldRulesHonorContracts() = verifyShieldContracts()

    @Test fun domainTokensSparePlaceNames() {
        assertFalse(DomainRules.isBlocked("essex.gov.uk", emptySet(), emptySet()))
        assertTrue(DomainRules.isBlocked("sex.com", emptySet(), emptySet()))
        assertTrue(DomainRules.isBlocked("m.pornhub.com", emptySet(), setOf("example.com")))
        assertFalse(DomainRules.isBlocked("m.pornhub.com", emptySet(), setOf("pornhub.com")))
    }

    @Test fun keywordDecisionsNeverCarryPageText() {
        val decision = ShieldDecider.keywordInText("hello secretword world", setOf("secretword"))
        assertEquals(ShieldDecision.Block(BlockCategory.TEXT, ""), decision)
        assertEquals(BlockCategory.TEXT, (decision as ShieldDecision.Block).category)
        assertEquals("", decision.label)
    }
}
