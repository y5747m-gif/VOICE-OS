package com.faresblur.features

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.faresblur.R
import com.faresblur.core.model.AppCapability
import com.faresblur.core.model.AppLimitation
import com.faresblur.core.model.ContentCategory
import com.faresblur.core.model.ProtectionModule
import com.faresblur.core.model.ServiceState
import com.faresblur.core.model.SupportLevel
import com.faresblur.features.components.Tone

/**
 * Single place that translates domain enums into localised labels and semantic tones,
 * so English/Arabic stay in sync and no screen invents its own wording.
 */

@StringRes
fun serviceStateRes(state: ServiceState): Int = when (state) {
    ServiceState.HEALTHY -> R.string.health_healthy
    ServiceState.DEGRADED -> R.string.health_degraded
    ServiceState.STOPPED -> R.string.health_stopped
    ServiceState.PERMISSION_MISSING -> R.string.health_permission_missing
    ServiceState.ERROR -> R.string.health_error
}

fun serviceStateTone(state: ServiceState): Tone = when (state) {
    ServiceState.HEALTHY -> Tone.POSITIVE
    ServiceState.DEGRADED -> Tone.WARNING
    ServiceState.PERMISSION_MISSING -> Tone.WARNING
    ServiceState.ERROR -> Tone.DANGER
    ServiceState.STOPPED -> Tone.NEUTRAL
}

@Composable
fun serviceStateLabel(state: ServiceState): String = stringResource(serviceStateRes(state))

@StringRes
fun moduleRes(module: ProtectionModule): Int = when (module) {
    ProtectionModule.IMAGE_DETECTION -> R.string.module_image
    ProtectionModule.VIDEO_DETECTION -> R.string.module_video
    ProtectionModule.SCREEN_MONITORING -> R.string.module_screen
    ProtectionModule.WEBSITE_FILTERING -> R.string.module_web
    ProtectionModule.SEARCH_PROTECTION -> R.string.module_search
    ProtectionModule.BLUR_OVERLAY -> R.string.module_blur
    ProtectionModule.AI_CLASSIFICATION -> R.string.module_ai
}

@Composable
fun moduleLabel(module: ProtectionModule): String = stringResource(moduleRes(module))

@StringRes
fun supportLevelRes(level: SupportLevel): Int = when (level) {
    SupportLevel.FULL -> R.string.support_full
    SupportLevel.PARTIAL -> R.string.support_partial
    SupportLevel.NONE -> R.string.support_none
    SupportLevel.UNVERIFIED -> R.string.support_unverified
}

fun supportLevelTone(level: SupportLevel): Tone = when (level) {
    SupportLevel.FULL -> Tone.POSITIVE
    SupportLevel.PARTIAL -> Tone.WARNING
    SupportLevel.NONE -> Tone.DANGER
    SupportLevel.UNVERIFIED -> Tone.NEUTRAL
}

@Composable
fun supportLevelLabel(level: SupportLevel): String = stringResource(supportLevelRes(level))

@StringRes
fun contentCategoryRes(category: ContentCategory): Int = when (category) {
    ContentCategory.SAFE -> R.string.category_safe
    ContentCategory.SUGGESTIVE -> R.string.category_suggestive
    ContentCategory.PARTIAL_NUDITY -> R.string.category_partial_nudity
    ContentCategory.EXPLICIT_NUDITY -> R.string.category_explicit_nudity
    ContentCategory.SEXUAL_CONTENT -> R.string.category_sexual_content
}

fun contentCategoryTone(category: ContentCategory): Tone = when (category) {
    ContentCategory.SAFE -> Tone.POSITIVE
    ContentCategory.SUGGESTIVE -> Tone.WARNING
    ContentCategory.PARTIAL_NUDITY -> Tone.WARNING
    ContentCategory.EXPLICIT_NUDITY -> Tone.DANGER
    ContentCategory.SEXUAL_CONTENT -> Tone.DANGER
}

@Composable
fun contentCategoryLabel(category: ContentCategory): String =
    stringResource(contentCategoryRes(category))

@StringRes
fun capabilityRes(capability: AppCapability): Int = when (capability) {
    AppCapability.SCREEN_FRAME_ANALYSIS -> R.string.cap_screen_frames
    AppCapability.VIDEO_FRAME_ANALYSIS -> R.string.cap_video_frames
    AppCapability.FULL_SCREEN_COVER -> R.string.cap_full_cover
    AppCapability.REGION_COVER -> R.string.cap_region_cover
    AppCapability.SEARCH_FIELD_INSPECTION -> R.string.cap_search_fields
    AppCapability.DOMAIN_BLOCK -> R.string.cap_domain_block
}

@StringRes
fun limitationRes(limitation: AppLimitation): Int = when (limitation) {
    AppLimitation.FLAG_SECURE_POSSIBLE -> R.string.limit_flag_secure
    AppLimitation.NO_DOM_ACCESS -> R.string.limit_no_dom
    AppLimitation.DRM_PROTECTED_VIDEO -> R.string.limit_drm
    AppLimitation.IN_APP_BROWSER -> R.string.limit_in_app_browser
    AppLimitation.PIXELS_ONLY -> R.string.limit_pixels_only
    AppLimitation.REQUIRES_CAPTURE_PROBE -> R.string.limit_probe
}
