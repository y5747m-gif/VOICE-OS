package com.faresblur.core.registry

import com.faresblur.core.model.AppCapability
import com.faresblur.core.model.AppGroup
import com.faresblur.core.model.AppLimitation
import com.faresblur.core.model.ProtectedApp
import com.faresblur.core.model.SupportLevel

/**
 * FARES BLUR application compatibility registry.
 *
 * Every entry states what is *technically* achievable on stock Android for that app.
 * Nothing here is a marketing claim:
 *
 *  - No third-party app can read another app's UI hierarchy without accessibility
 *    permissions, and accessibility cannot access most modern app surfaces (Compose /
 *    Flutter / WebView content is often invisible). We therefore advertise pixel-level
 *    analysis only, plus DNS-level blocking where a domain is involved.
 *  - Capturable pixels are not guaranteed: an app may set FLAG_SECURE and cause black
 *    frames. That is exactly why every entry that offers frame analysis also requires a
 *    runtime capture probe before the UI shows a verified level.
 *  - [SupportLevel.FULL] is never returned from this file. Only the probe can upgrade an
 *    entry, and the UI derives the effective level via `resolveSupportLevel`.
 */
object ProtectedAppRegistry {

    val apps: List<ProtectedApp> = listOf(
        // ------------------------------------------------------------ social
        ProtectedApp(
            id = "facebook",
            packageNames = listOf("com.facebook.katana", "com.facebook.lite"),
            group = AppGroup.SOCIAL,
            baseSupportLevel = SupportLevel.PARTIAL,
            capabilities = setOf(
                AppCapability.SCREEN_FRAME_ANALYSIS,
                AppCapability.VIDEO_FRAME_ANALYSIS,
                AppCapability.FULL_SCREEN_COVER,
                AppCapability.REGION_COVER,
                AppCapability.DOMAIN_BLOCK,
            ),
            limitations = listOf(
                AppLimitation.NO_DOM_ACCESS,
                AppLimitation.IN_APP_BROWSER,
                AppLimitation.REQUIRES_CAPTURE_PROBE,
            ),
        ),
        ProtectedApp(
            id = "instagram",
            packageNames = listOf("com.instagram.android"),
            group = AppGroup.SOCIAL,
            baseSupportLevel = SupportLevel.PARTIAL,
            capabilities = setOf(
                AppCapability.SCREEN_FRAME_ANALYSIS,
                AppCapability.VIDEO_FRAME_ANALYSIS,
                AppCapability.FULL_SCREEN_COVER,
                AppCapability.REGION_COVER,
                AppCapability.DOMAIN_BLOCK,
            ),
            limitations = listOf(
                AppLimitation.NO_DOM_ACCESS,
                AppLimitation.IN_APP_BROWSER,
                AppLimitation.REQUIRES_CAPTURE_PROBE,
            ),
        ),
        ProtectedApp(
            id = "tiktok",
            packageNames = listOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill"),
            group = AppGroup.SOCIAL,
            baseSupportLevel = SupportLevel.PARTIAL,
            capabilities = setOf(
                AppCapability.SCREEN_FRAME_ANALYSIS,
                AppCapability.VIDEO_FRAME_ANALYSIS,
                AppCapability.FULL_SCREEN_COVER,
                AppCapability.REGION_COVER,
            ),
            limitations = listOf(
                AppLimitation.NO_DOM_ACCESS,
                AppLimitation.IN_APP_BROWSER,
                AppLimitation.REQUIRES_CAPTURE_PROBE,
            ),
        ),
        ProtectedApp(
            id = "snapchat",
            packageNames = listOf("com.snapchat.android"),
            group = AppGroup.SOCIAL,
            baseSupportLevel = SupportLevel.PARTIAL,
            capabilities = setOf(
                AppCapability.SCREEN_FRAME_ANALYSIS,
                AppCapability.VIDEO_FRAME_ANALYSIS,
                AppCapability.FULL_SCREEN_COVER,
            ),
            limitations = listOf(
                AppLimitation.FLAG_SECURE_POSSIBLE,
                AppLimitation.NO_DOM_ACCESS,
                AppLimitation.REQUIRES_CAPTURE_PROBE,
            ),
        ),
        ProtectedApp(
            id = "x",
            packageNames = listOf("com.twitter.android"),
            group = AppGroup.SOCIAL,
            baseSupportLevel = SupportLevel.PARTIAL,
            capabilities = setOf(
                AppCapability.SCREEN_FRAME_ANALYSIS,
                AppCapability.VIDEO_FRAME_ANALYSIS,
                AppCapability.FULL_SCREEN_COVER,
                AppCapability.REGION_COVER,
                AppCapability.DOMAIN_BLOCK,
            ),
            limitations = listOf(
                AppLimitation.NO_DOM_ACCESS,
                AppLimitation.IN_APP_BROWSER,
                AppLimitation.REQUIRES_CAPTURE_PROBE,
            ),
        ),
        ProtectedApp(
            id = "reddit",
            packageNames = listOf("com.reddit.frontpage"),
            group = AppGroup.SOCIAL,
            baseSupportLevel = SupportLevel.PARTIAL,
            capabilities = setOf(
                AppCapability.SCREEN_FRAME_ANALYSIS,
                AppCapability.VIDEO_FRAME_ANALYSIS,
                AppCapability.FULL_SCREEN_COVER,
                AppCapability.REGION_COVER,
                AppCapability.DOMAIN_BLOCK,
            ),
            limitations = listOf(
                AppLimitation.NO_DOM_ACCESS,
                AppLimitation.IN_APP_BROWSER,
                AppLimitation.REQUIRES_CAPTURE_PROBE,
            ),
        ),
        ProtectedApp(
            id = "pinterest",
            packageNames = listOf("com.pinterest", "com.pinterest.twa"),
            group = AppGroup.SOCIAL,
            baseSupportLevel = SupportLevel.PARTIAL,
            capabilities = setOf(
                AppCapability.SCREEN_FRAME_ANALYSIS,
                AppCapability.VIDEO_FRAME_ANALYSIS,
                AppCapability.FULL_SCREEN_COVER,
                AppCapability.REGION_COVER,
                AppCapability.DOMAIN_BLOCK,
            ),
            limitations = listOf(
                AppLimitation.NO_DOM_ACCESS,
                AppLimitation.REQUIRES_CAPTURE_PROBE,
            ),
        ),
        ProtectedApp(
            id = "threads",
            packageNames = listOf("com.instagram.barcelona"),
            group = AppGroup.SOCIAL,
            baseSupportLevel = SupportLevel.PARTIAL,
            capabilities = setOf(
                AppCapability.SCREEN_FRAME_ANALYSIS,
                AppCapability.VIDEO_FRAME_ANALYSIS,
                AppCapability.FULL_SCREEN_COVER,
                AppCapability.REGION_COVER,
            ),
            limitations = listOf(
                AppLimitation.NO_DOM_ACCESS,
                AppLimitation.IN_APP_BROWSER,
                AppLimitation.REQUIRES_CAPTURE_PROBE,
            ),
        ),

        // --------------------------------------------------------- messaging
        ProtectedApp(
            id = "telegram",
            packageNames = listOf("org.telegram.messenger", "org.telegram.messenger.web"),
            group = AppGroup.MESSAGING,
            baseSupportLevel = SupportLevel.PARTIAL,
            capabilities = setOf(
                AppCapability.SCREEN_FRAME_ANALYSIS,
                AppCapability.VIDEO_FRAME_ANALYSIS,
                AppCapability.FULL_SCREEN_COVER,
                AppCapability.REGION_COVER,
            ),
            limitations = listOf(
                AppLimitation.FLAG_SECURE_POSSIBLE,
                AppLimitation.NO_DOM_ACCESS,
                AppLimitation.PIXELS_ONLY,
                AppLimitation.REQUIRES_CAPTURE_PROBE,
            ),
        ),
        ProtectedApp(
            id = "whatsapp",
            packageNames = listOf("com.whatsapp", "com.whatsapp.w4b"),
            group = AppGroup.MESSAGING,
            baseSupportLevel = SupportLevel.PARTIAL,
            capabilities = setOf(
                AppCapability.SCREEN_FRAME_ANALYSIS,
                AppCapability.VIDEO_FRAME_ANALYSIS,
                AppCapability.FULL_SCREEN_COVER,
            ),
            limitations = listOf(
                AppLimitation.FLAG_SECURE_POSSIBLE,
                AppLimitation.NO_DOM_ACCESS,
                AppLimitation.PIXELS_ONLY,
                AppLimitation.REQUIRES_CAPTURE_PROBE,
            ),
        ),
        ProtectedApp(
            id = "messenger",
            packageNames = listOf("com.facebook.orca"),
            group = AppGroup.MESSAGING,
            baseSupportLevel = SupportLevel.PARTIAL,
            capabilities = setOf(
                AppCapability.SCREEN_FRAME_ANALYSIS,
                AppCapability.VIDEO_FRAME_ANALYSIS,
                AppCapability.FULL_SCREEN_COVER,
            ),
            limitations = listOf(
                AppLimitation.NO_DOM_ACCESS,
                AppLimitation.PIXELS_ONLY,
                AppLimitation.REQUIRES_CAPTURE_PROBE,
            ),
        ),
        ProtectedApp(
            id = "discord",
            packageNames = listOf("com.discord"),
            group = AppGroup.MESSAGING,
            baseSupportLevel = SupportLevel.PARTIAL,
            capabilities = setOf(
                AppCapability.SCREEN_FRAME_ANALYSIS,
                AppCapability.VIDEO_FRAME_ANALYSIS,
                AppCapability.FULL_SCREEN_COVER,
                AppCapability.DOMAIN_BLOCK,
            ),
            limitations = listOf(
                AppLimitation.NO_DOM_ACCESS,
                AppLimitation.PIXELS_ONLY,
                AppLimitation.REQUIRES_CAPTURE_PROBE,
            ),
        ),

        // ------------------------------------------------------------- video
        ProtectedApp(
            id = "youtube",
            packageNames = listOf("com.google.android.youtube"),
            group = AppGroup.VIDEO,
            baseSupportLevel = SupportLevel.PARTIAL,
            capabilities = setOf(
                AppCapability.SCREEN_FRAME_ANALYSIS,
                AppCapability.VIDEO_FRAME_ANALYSIS,
                AppCapability.FULL_SCREEN_COVER,
                AppCapability.REGION_COVER,
                AppCapability.DOMAIN_BLOCK,
            ),
            limitations = listOf(
                AppLimitation.DRM_PROTECTED_VIDEO,
                AppLimitation.NO_DOM_ACCESS,
                AppLimitation.REQUIRES_CAPTURE_PROBE,
            ),
        ),

        // ---------------------------------------------------------- browsers
        browser("chrome", "com.android.chrome"),
        browser("firefox", "org.mozilla.firefox"),
        browser("edge", "com.microsoft.emmx"),
        browser("opera", "com.opera.browser", "com.opera.mini.native"),
        browser("brave", "com.brave.browser"),
        browser("samsung_internet", "com.sec.android.app.sbrowser"),
        browser("vivaldi", "com.vivaldi.browser"),
    )

    private fun browser(id: String, vararg packages: String) = ProtectedApp(
        id = id,
        packageNames = packages.toList(),
        group = AppGroup.BROWSERS,
        baseSupportLevel = SupportLevel.PARTIAL,
        capabilities = setOf(
            AppCapability.SCREEN_FRAME_ANALYSIS,
            AppCapability.VIDEO_FRAME_ANALYSIS,
            AppCapability.FULL_SCREEN_COVER,
            AppCapability.REGION_COVER,
            AppCapability.SEARCH_FIELD_INSPECTION,
            AppCapability.DOMAIN_BLOCK,
        ),
        limitations = listOf(
            AppLimitation.NO_DOM_ACCESS,
            AppLimitation.REQUIRES_CAPTURE_PROBE,
        ),
    )

    private val byPackage: Map<String, ProtectedApp> =
        apps.flatMap { app -> app.packageNames.map { it to app } }.toMap()

    private val byId: Map<String, ProtectedApp> = apps.associateBy { it.id }

    fun appForPackage(packageName: String): ProtectedApp? = byPackage[packageName]

    fun appById(id: String): ProtectedApp? = byId[id]

    fun inGroup(group: AppGroup): List<ProtectedApp> = apps.filter { it.group == group }

    /** Packages whose visible content we attempt to analyse. */
    val analysedPackages: Set<String> =
        apps.filter { AppCapability.SCREEN_FRAME_ANALYSIS in it.capabilities }
            .flatMap { it.packageNames }
            .toSet()

    /** Browser packages where search-field inspection is attempted. */
    val browserPackages: Set<String> =
        apps.filter { AppCapability.SEARCH_FIELD_INSPECTION in it.capabilities }
            .flatMap { it.packageNames }
            .toSet()

    /** Packages that resolve a blocked domain (used to scope DNS log attribution). */
    val domainScopedApps: List<ProtectedApp> =
        apps.filter { AppCapability.DOMAIN_BLOCK in it.capabilities }
}
