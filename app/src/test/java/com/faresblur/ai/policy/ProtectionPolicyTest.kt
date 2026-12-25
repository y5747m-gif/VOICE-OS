package com.faresblur.ai.policy

import com.faresblur.core.config.ProtectionSettings
import com.faresblur.core.config.Sensitivity
import com.faresblur.core.config.UncertainBehavior
import com.faresblur.core.model.ClassificationResult
import com.faresblur.core.model.ContentCategory
import com.faresblur.core.model.DetectionRegion
import com.faresblur.core.model.EngineKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProtectionPolicyTest {

    private val settings = ProtectionSettings(
        sensitivity = Sensitivity.BALANCED,
        suggestiveThreshold = 0.80f,
        explicitThreshold = 0.80f,
    )

    private fun result(
        category: ContentCategory,
        confidence: Float,
        engine: EngineKind = EngineKind.TFLITE_MODEL,
        region: DetectionRegion? = null,
        uncertain: Boolean = false,
    ) = ClassificationResult(
        category = category,
        confidence = confidence,
        engine = engine,
        inferenceMillis = 12,
        region = region,
        uncertain = uncertain,
    )

    @Test
    fun `safe frame is not protected`() {
        val decision = ProtectionPolicy(settings, EngineKind.TFLITE_MODEL)
            .decide(result(ContentCategory.SAFE, 0.97f))
        assertEquals(ProtectAction.NONE, decision.action)
        assertFalse(decision.shouldProtect)
    }

    @Test
    fun `model engine uses the user threshold unchanged`() {
        val policy = ProtectionPolicy(settings, EngineKind.TFLITE_MODEL)
        assertEquals(0.80f, policy.effectiveThreshold(ContentCategory.EXPLICIT_NUDITY), 0.0001f)
        assertEquals(
            ProtectAction.NONE,
            policy.decide(result(ContentCategory.EXPLICIT_NUDITY, 0.75f)).action,
        )
        assertEquals(
            ProtectAction.BLOCK,
            policy.decide(result(ContentCategory.EXPLICIT_NUDITY, 0.85f)).action,
        )
    }

    @Test
    fun `baseline engine scales thresholds so capped confidence can still protect`() {
        val policy = ProtectionPolicy(settings, EngineKind.HEURISTIC_BASELINE)
        val threshold = policy.effectiveThreshold(ContentCategory.PARTIAL_NUDITY)
        assertEquals(0.80f * ProtectionPolicy.HEURISTIC_THRESHOLD_SCALE, threshold, 0.0001f)

        val decision = policy.decide(
            result(ContentCategory.PARTIAL_NUDITY, 0.60f, EngineKind.HEURISTIC_BASELINE),
        )
        assertTrue(decision.shouldProtect)
        assertTrue(decision.engineScaled)
    }

    @Test
    fun `explicit categories block and suggestive categories cover`() {
        val policy = ProtectionPolicy(settings, EngineKind.TFLITE_MODEL)
        val region = DetectionRegion(0.2f, 0.2f, 0.7f, 0.8f)

        assertEquals(
            ProtectAction.BLOCK,
            policy.decide(result(ContentCategory.EXPLICIT_NUDITY, 0.95f, region = region)).action,
        )
        assertEquals(
            ProtectAction.COVER_REGION,
            policy.decide(result(ContentCategory.SUGGESTIVE, 0.90f, region = region)).action,
        )
    }

    @Test
    fun `suggestive detection without a usable region falls back to a full cover`() {
        val policy = ProtectionPolicy(settings, EngineKind.TFLITE_MODEL)
        val decision = policy.decide(result(ContentCategory.SUGGESTIVE, 0.90f))
        assertEquals(ProtectAction.COVER_FULL, decision.action)
    }

    @Test
    fun `uncertain behaviour is honoured`() {
        val blur = ProtectionPolicy(
            settings.copy(uncertainBehavior = UncertainBehavior.PROTECTIVE_BLUR),
            EngineKind.TFLITE_MODEL,
        ).decide(result(ContentCategory.SAFE, 0.5f, uncertain = true))
        assertEquals(ProtectAction.COVER_FULL, blur.action)

        val allow = ProtectionPolicy(
            settings.copy(uncertainBehavior = UncertainBehavior.ALLOW),
            EngineKind.TFLITE_MODEL,
        ).decide(result(ContentCategory.SAFE, 0.5f, uncertain = true))
        assertEquals(ProtectAction.NONE, allow.action)

        val block = ProtectionPolicy(
            settings.copy(uncertainBehavior = UncertainBehavior.BLOCK),
            EngineKind.TFLITE_MODEL,
        ).decide(result(ContentCategory.SAFE, 0.5f, uncertain = true))
        assertEquals(ProtectAction.BLOCK, block.action)
    }
}
