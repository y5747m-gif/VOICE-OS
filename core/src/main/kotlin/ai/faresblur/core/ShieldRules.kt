package ai.faresblur.core

import java.text.Normalizer
import java.util.Locale

/**
 * Pure, local decision rules for the on-device shield.
 *
 * These functions only classify strings and pixels. They never store, send or
 * display the text that was inspected: callers log the [BlockCategory] (and,
 * for domains/apps, the domain or package name) only.
 */
enum class BlockCategory { APP, DOMAIN, TEXT, IMAGE }

/** How eager the optional on-screen image heuristic should be. */
enum class ImageSensitivity(val threshold: Double) {
    SENSITIVE(0.18),
    BALANCED(0.28),
    LENIENT(0.40),
}

sealed interface ShieldDecision {
    data object Allow : ShieldDecision

    /** [label] is a domain or package name when safe to show; it is never matched page text. */
    data class Block(val category: BlockCategory, val label: String = "") : ShieldDecision
}

object DomainRules {
    /** Well-known adult suffixes shipped as a starting point; users can add their own. */
    val DEFAULT_ADULT_SUFFIXES: Set<String> = setOf(
        "pornhub.com", "pornhubpremium.com", "xvideos.com", "xvideos.red", "xnxx.com", "xhamster.com",
        "xhamsterlive.com", "redtube.com", "youporn.com", "tube8.com", "spankbang.com", "eporner.com",
        "hqporner.com", "youjizz.com", "tnaflix.com", "porno.com", "brazzers.com", "bangbros.com",
        "naughtyamerica.com", "evilangel.com", "blackedraw.com", "blacked.com", "vixen.com",
        "onlyfans.com", "fansly.com", "manyvids.com", "chaturbate.com", "livejasmin.com",
        "stripchat.com", "myfreecams.com", "cam4.com", "bongacams.com", "streamate.com",
        "adultfriendfinder.com", "ashleymadison.com", "kink.com", "fetlife.com", "clips4sale.com",
        "literotica.com", "sex.com", "porn.com", "xxx.com", "hardx.com", "pawgmiss.com",
    )

    private val ADULT_TLDS = setOf("xxx", "porn", "adult", "sex")

    /** Labels that are adult on their own. Exact-label matching avoids hits like "essex" or "sussex". */
    private val EXACT_LABELS = setOf(
        "porn", "porno", "pornography", "sex", "xxx", "adult", "adults", "nude", "nudes",
        "escort", "escorts", "erotic", "fetish", "striptease", "camgirl", "camgirls",
        "onlyfans", "fansly", "sextape", "hardcore", "bondage", "bdsm",
    )

    /** Substrings that make a label adult even inside a longer brand-like label. */
    private val CONTAINS_TOKENS = listOf(
        "porn", "xxx", "xvideos", "xhamster", "xnxx", "brazzers", "bangbros", "chaturbate",
        "stripchat", "livejasmin", "myfreecams", "onlyfans", "fansly", "escort", "camgirl",
        "sexcam", "sexvideo", "sextube", "freesex", "hardsex", "webcamsex",
    )

    private val KNOWN_TLDS = setOf(
        "com", "net", "org", "io", "co", "me", "tv", "cc", "xyz", "site", "online", "top",
        "club", "info", "biz", "app", "dev", "fun", "live", "pro", "cfd", "click", "link",
        "world", "best", "now", "icu", "sbs", "hair", "beauty", "dating", "guru", "xxx",
        "porn", "adult", "sex", "video", "tube",
    )

    /**
     * Canonicalises user- or page-supplied host text to a bare registrable-looking
     * domain, or returns null when the input cannot be a domain at all.
     */
    fun normalize(raw: String): String? {
        var value = raw.trim().lowercase(Locale.ROOT)
        if (value.isEmpty() || value.length > 253) return null
        val scheme = value.indexOf("://")
        if (scheme >= 0) value = value.substring(scheme + 3)
        value = value.takeWhile { it != '/' && it != '?' && it != '#' }
        if (value.contains('@')) value = value.substringAfterLast('@')
        if (value.startsWith("[")) return null // IP literal, not a name to classify.
        value = value.substringBefore(':') // port
        value = value.trimStart('.').trimEnd('.')
        if (value.startsWith("*.")) value = value.substring(2)
        while (value.startsWith("www.")) value = value.substring(4)
        value = value.trimStart('.').trimEnd('.')
        if (!value.contains('.')) return null
        val labels = value.split('.')
        val valid = labels.all { label ->
            label.isNotEmpty() && label.length <= 63 &&
                label.first() != '-' && label.last() != '-' &&
                label.all { it in 'a'..'z' || it in '0'..'9' || it == '-' }
        }
        return if (valid) value else null
    }

    fun suffixMatches(domain: String, suffixes: Set<String>): Boolean =
        suffixes.any { domain == it || domain.endsWith(".$it") }

    fun hasAdultToken(domain: String): Boolean {
        if (domain.substringAfterLast('.') in ADULT_TLDS) return true
        return domain.split('.').any { label ->
            label in EXACT_LABELS || CONTAINS_TOKENS.any { label.contains(it) }
        }
    }

    /**
     * User allow-list wins, then user block-list, then the shipped suffix list,
     * then generic adult label/TLD tokens.
     */
    fun isBlocked(rawDomain: String, customBlocked: Set<String>, allowed: Set<String>): Boolean {
        val domain = normalize(rawDomain) ?: return false
        if (suffixMatches(domain, allowed)) return false
        if (suffixMatches(domain, customBlocked)) return true
        if (suffixMatches(domain, DEFAULT_ADULT_SUFFIXES)) return true
        return hasAdultToken(domain)
    }

    /** Finds plausible domains inside free text (for example a browser address bar). */
    fun extractDomains(text: String): List<String> {
        val found = mutableListOf<String>()
        for (match in DOMAIN_LIKE.findAll(text.lowercase(Locale.ROOT))) {
            val domain = normalize(match.value) ?: continue
            if (domain.substringAfterLast('.') in KNOWN_TLDS) found += domain
        }
        return found
    }

    private val DOMAIN_LIKE = Regex("[a-z0-9][a-z0-9\\-]{0,60}(?:\\.[a-z0-9\\-]{1,30}){1,3}")
}

object TextRules {
    internal val EN_KEYWORDS = listOf(
        "porn", "porno", "pornography", "pornographic", "xxx video", "xxx videos", "sex video",
        "sex videos", "sex tape", "sextape", "adult film", "adult entertainment", "escort service",
        "call girl", "cam girl", "camgirl", "onlyfans", "fansly", "strip club", "striptease",
        "hardcore sex", "erotic video", "nude photos", "naked photos", "free sex", "webcam sex",
        "live cam sex", "bondage", "fetish video",
    )

    /** Stored in normalised form (see [normalizeText]): ة→ه، ى→ي، hamzated alefs→ا. */
    internal val AR_KEYWORDS = listOf(
        "بورن", "اباحي", "سكس", "عري", "اغراء", "فيلم اباحي", "افلام اباحيه", "فيديو اباحي",
        "صور اباحيه", "صور سكس", "صور عاريه", "بنات عاريات", "موقع اباحي", "علاقات جنسيه",
        "مشاهده جنسيه", "كاميرا جنس", "بث سكس", "تعارف جنسي",
    )

    private val marks = Regex("[\\u0640\\u064B-\\u065F\\u0670\\p{Cf}]")
    private val alefs = Regex("[أإآٱ]")

    fun normalizeText(input: String): String = Normalizer.normalize(input, Normalizer.Form.NFKC)
        .lowercase(Locale.ROOT)
        .replace(marks, "")
        .replace(alefs, "ا")
        .replace('ى', 'ي').replace('ة', 'ه')
        .trim()

    /** Returns the matched keyword for internal decisions. Callers must not display or log it. */
    fun findBlockedKeyword(text: String, customKeywords: Set<String> = emptySet()): String? {
        val normalized = normalizeText(text)
        if (normalized.isEmpty()) return null
        val keywords = EN_KEYWORDS + AR_KEYWORDS + customKeywords.map { normalizeText(it) }.filter { it.isNotEmpty() }
        for (keyword in keywords) {
            val hit = if (keyword.contains(' ') || keyword.any { it.code > 127 }) {
                normalized.contains(keyword)
            } else {
                Regex("(?<![a-z0-9])${Regex.escape(keyword)}(?![a-z0-9])").containsMatchIn(normalized)
            }
            if (hit) return keyword
        }
        return null
    }
}

object ShieldDecider {
    fun foregroundApp(packageName: String?, blockedApps: Set<String>): ShieldDecision =
        if (packageName != null && packageName in blockedApps) {
            ShieldDecision.Block(BlockCategory.APP, packageName)
        } else ShieldDecision.Allow

    fun domainInText(
        text: String?,
        customBlocked: Set<String>,
        allowed: Set<String>,
    ): ShieldDecision {
        if (text.isNullOrBlank()) return ShieldDecision.Allow
        val blocked = DomainRules.extractDomains(text)
            .firstOrNull { DomainRules.isBlocked(it, customBlocked, allowed) }
        return if (blocked != null) ShieldDecision.Block(BlockCategory.DOMAIN, blocked) else ShieldDecision.Allow
    }

    fun keywordInText(text: String?, customKeywords: Set<String>): ShieldDecision {
        if (text.isNullOrBlank()) return ShieldDecision.Allow
        // The label deliberately stays empty: matched page text is private and is never logged.
        return if (TextRules.findBlockedKeyword(text, customKeywords) != null) {
            ShieldDecision.Block(BlockCategory.TEXT)
        } else ShieldDecision.Allow
    }

    fun dns(domain: String?, customBlocked: Set<String>, allowed: Set<String>): Boolean =
        domain != null && DomainRules.isBlocked(domain, customBlocked, allowed)
}

/**
 * Deliberately simple on-device heuristic for the optional screen-image layer:
 * the fraction of sampled pixels whose colour falls in a skin-tone range.
 *
 * This is NOT a nudity classifier. Skin-coloured pixels also appear in faces,
 * portraits and film scenes, so the result is only a coarse signal that the
 * user can tune with [ImageSensitivity]; false positives and negatives happen.
 */
object SkinToneHeuristic {
    fun isSkinPixel(rgb: Int): Boolean {
        val r = (rgb shr 16) and 0xFF
        val g = (rgb shr 8) and 0xFF
        val b = rgb and 0xFF
        if (r < 95 || g < 40 || b < 20) return false
        if (r <= g || r <= b) return false
        if (r - g < 12 || r - b < 18) return false // too grey / too blue for skin
        if (r - g > 90) return false // saturated red/orange object, not skin
        val max = maxOf(r, g, b)
        val min = minOf(r, g, b)
        return max - min <= 150
    }

    /** Fraction of [pixels] (packed RGB) classified as skin, in 0.0..1.0. */
    fun skinScore(pixels: IntArray): Double {
        if (pixels.isEmpty()) return 0.0
        var skin = 0
        for (pixel in pixels) if (isSkinPixel(pixel)) skin++
        return skin.toDouble() / pixels.size.toDouble()
    }

    fun isSuspicious(pixels: IntArray, sensitivity: ImageSensitivity): Boolean =
        skinScore(pixels) >= sensitivity.threshold
}
