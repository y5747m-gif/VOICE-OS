package com.faresblur.blur

import com.faresblur.ai.policy.PolicyDecision
import com.faresblur.ai.policy.ProtectAction
import com.faresblur.core.model.ContentCategory
import com.faresblur.core.model.DetectionRegion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShieldStateMachineTest {

    private fun protecting(reason: String = "threshold_met"): PolicyDecision = PolicyDecision(
        action = ProtectAction.BLOCK,
        category = ContentCategory.EXPLICIT_NUDITY,
        confidencePercent = 92,
        effectiveThreshold = 0.56f,
        engineScaled = true,
        reason = reason,
        region = DetectionRegion(0.1f, 0.1f, 0.9f, 0.9f),
    )

    private fun safe(): PolicyDecision = PolicyDecision(
        action = ProtectAction.NONE,
        category = ContentCategory.SAFE,
        confidencePercent = 90,
        effectiveThreshold = 0.56f,
        engineScaled = true,
        reason = "below_threshold",
        region = null,
    )

    @Test
    fun `unsafe frame shows the shield immediately`() {
        val machine = ShieldStateMachine()
        val state = machine.update(protecting(), now = 1_000L)
        assertEquals(ShieldMode.ACTIVE, state.mode)
        assertTrue(state.isVisible)
        assertEquals(ContentCategory.EXPLICIT_NUDITY, state.category)
    }

    @Test
    fun `shield is held briefly after content becomes safe`() {
        val machine = ShieldStateMachine(holdMillis = 1_000, safeClearMillis = 500)
        machine.update(protecting(), now = 1_000L)
        assertTrue(machine.update(safe(), now = 1_400L).isVisible)
        assertTrue(machine.update(safe(), now = 2_400L).isVisible)
        assertFalse(machine.update(safe(), now = 3_100L).isVisible)
    }

    @Test
    fun `uncertain cover is temporary`() {
        val machine = ShieldStateMachine()
        val state = machine.update(protecting(reason = "uncertain_temporary_cover"), now = 500L)
        assertEquals(ShieldMode.TEMPORARY, state.mode)
        assertTrue(state.isVisible)
    }

    @Test
    fun `reveal suppresses protection for the requested window only`() {
        val machine = ShieldStateMachine()
        machine.update(protecting(), now = 1_000L)
        val suppressed = machine.dismiss(now = 2_000L, durationMillis = 10_000L)
        assertEquals(ShieldMode.SUPPRESSED, suppressed.mode)
        assertFalse(suppressed.isVisible)

        // Still inside the reveal window: detection must not draw anything.
        assertEquals(ShieldMode.SUPPRESSED, machine.update(protecting(), now = 5_000L).mode)

        // After the window, protection resumes automatically.
        val resumed = machine.update(protecting(), now = 12_500L)
        assertEquals(ShieldMode.ACTIVE, resumed.mode)
    }

    @Test
    fun `idle machine stays hidden`() {
        val machine = ShieldStateMachine()
        assertEquals(ShieldMode.HIDDEN, machine.update(safe(), now = 10L).mode)
    }
}
