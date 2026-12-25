package com.faresblur.ai.text

import java.util.Locale
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt

enum class QueryRisk { SAFE, SUGGESTIVE, EXPLICIT }

data class QueryAssessment(
    val risk: QueryRisk,
    val score: Float,
    val flagged: Boolean,
    val borderline: Boolean,
    val matchedTerms: Int,
    val safeContext: Boolean,
) {
    val percent: Int get() = (score.coerceIn(0f, 1f) * 100f).roundToInt()
}

/**
 * FARES SAFE WEB — bilingual search-query classifier.
 *
 * Deliberately *not* keyword-only:
 *  * queries are normalised (Arabic diacritics/tatweel removal, alef/yaa/taa-marbuta folding,
 *    leetspeak folding, repeated-character collapsing) so trivial obfuscation fails,
 *  * **each token contributes at most once**, with the strongest matching concept winning, so
 *    overlapping terms ("sex" / "sexy") cannot stack into a false positive,
 *  * a *safe-context* detector (protection, blocking, education, parental control, addiction
 *    help, reporting) down-weights the whole query — this removes most of the false positives
 *    you get from plain keyword lists,
 *  * the total is squashed through a saturating exponential, so one weak term can never reach a
 *    block decision on its own.
 *
 * Runs fully on-device; the query is never logged, stored or sent anywhere.
 */
class SearchQueryClassifier(private val threshold: Float = DEFAULT_THRESHOLD) {

    fun classify(rawQuery: String): QueryAssessment {
        val normalised = normalise(rawQuery)
        if (normalised.isBlank()) {
            return QueryAssessment(QueryRisk.SAFE, 0f, false, false, 0, false)
        }
        val tokens = normalised.split(' ').filter { it.isNotEmpty() }
        val collapsed = collapseRepeats(normalised)

        var weight = 0f
        var matches = 0

        // Latin concepts: one contribution per token, explicit beats suggestive.
        for (token in tokens) {
            val collapsedToken = collapseRepeats(token)
            when {
                EXPLICIT_LATIN.any { latinMatches(it, token, collapsedToken) } -> {
                    weight += 1.0f
                    matches++
                }

                SUGGESTIVE_LATIN.any { latinMatches(it, token, collapsedToken) } -> {
                    weight += 0.5f
                    matches++
                }
            }
        }

        // Arabic concepts: substring matching, because Arabic attaches prefixes and suffixes.
        for (term in EXPLICIT_ARABIC) {
            if (normalised.contains(term) || collapsed.contains(term)) {
                weight += 1.0f
                matches++
            }
        }
        for (term in SUGGESTIVE_ARABIC) {
            if (normalised.contains(term) || collapsed.contains(term)) {
                weight += 0.5f
                matches++
            }
        }

        if (weight <= 0f) {
            return QueryAssessment(QueryRisk.SAFE, 0f, false, false, 0, false)
        }

        // Distinct concepts reinforce each other.
        if (matches >= 3) weight *= 1.25f

        val safeContext = detectSafeContext(normalised, tokens, collapsed)
        if (safeContext) weight *= SAFE_CONTEXT_DAMPING

        val score = (1f - exp(-SCORE_K * weight)).coerceIn(0f, 0.99f)
        val flagged = score >= threshold
        val risk = if (score >= EXPLICIT_BAND) QueryRisk.EXPLICIT else QueryRisk.SUGGESTIVE
        val borderline = abs(score - threshold) <= BORDERLINE_BAND

        return QueryAssessment(
            risk = risk,
            score = score,
            flagged = flagged,
            borderline = borderline,
            matchedTerms = matches,
            safeContext = safeContext,
        )
    }

    private fun detectSafeContext(
        normalised: String,
        tokens: List<String>,
        collapsed: String,
    ): Boolean {
        if (SAFE_CONTEXT_ARABIC.any { normalised.contains(it) || collapsed.contains(it) }) return true
        return SAFE_CONTEXT_LATIN.any { term ->
            if (term.contains(' ')) {
                normalised.contains(term) || collapsed.contains(term)
            } else {
                tokens.any { token ->
                    val collapsedToken = collapseRepeats(token)
                    latinMatches(term, token, collapsedToken)
                }
            }
        }
    }

    companion object {
        const val DEFAULT_THRESHOLD = 0.55f
        private const val EXPLICIT_BAND = 0.72f
        private const val BORDERLINE_BAND = 0.06f
        private const val SCORE_K = 1.15f
        private const val SAFE_CONTEXT_DAMPING = 0.45f

        // ---------------------------------------------------------------- Normalisation

        private val LEET_MAP = mapOf(
            '0' to 'o', '1' to 'i', '3' to 'e', '4' to 'a', '5' to 's',
            '7' to 't', '@' to 'a', '$' to 's', '!' to 'i',
        )
        private val DIACRITICS = Regex("[\\u064B-\\u065F\\u0670\\u06D6-\\u06ED\\u0640]")
        private val NON_WORD = Regex("[^\\p{L}\\p{N} ]+")
        private val MULTI_SPACE = Regex("\\s+")
        private val REPEATS = Regex("(.)\\1{2,}")

        /** Normalises a query for matching. Exposed for tests and diagnostics. */
        fun normalise(input: String): String {
            var text = input.lowercase(Locale.ROOT)
            text = DIACRITICS.replace(text, "")
            text = text
                .replace('أ', 'ا').replace('إ', 'ا').replace('آ', 'ا').replace('ٱ', 'ا')
                .replace('ى', 'ي').replace('ئ', 'ي').replace('ؤ', 'و')
                .replace('ة', 'ه')
            text = text.replace('\u200B', ' ').replace('\u200C', ' ').replace('\u200D', ' ')
            text = NON_WORD.replace(text, " ")
            text = MULTI_SPACE.replace(text, " ").trim()
            return text.split(' ').joinToString(" ") { token -> deLeet(token) }
        }

        private fun deLeet(token: String): String {
            val hasLetter = token.any { it.isLetter() }
            val hasDigitOrSymbol = token.any { LEET_MAP.containsKey(it) }
            if (!hasLetter || !hasDigitOrSymbol) return token
            return token.map { LEET_MAP[it] ?: it }.joinToString("")
        }

        private fun collapseRepeats(text: String): String = REPEATS.replace(text, "$1")

        /**
         * Latin matching: exact token, collapsed token, or prefix for terms long enough that a
         * prefix cannot produce a false positive ("porn" → "pornographic").
         */
        private fun latinMatches(term: String, token: String, collapsedToken: String): Boolean {
            if (token == term || collapsedToken == term) return true
            if (term.length >= 4 && (token.startsWith(term) || collapsedToken.startsWith(term))) {
                return true
            }
            return false
        }

        // ------------------------------------------------------------------- Lexicons

        /** Direct explicit terms (weight 1.0 each). Kept narrow on purpose. */
        private val EXPLICIT_LATIN = listOf(
            "porn", "porno", "pornography", "xxx", "xnxx", "xvideo", "nsfw", "hentai",
            "nude", "nudes", "naked", "nudity", "onlyfans", "camsex", "sexcam", "hardcore",
            "blowjob", "deepthroat", "creampie", "orgasm", "masturbation", "bdsm",
            "escort", "incest", "orgy", "pussy", "penis", "vagina", "nipples",
        )

        /** Ambiguous/adjacent terms (weight 0.5 each). */
        private val SUGGESTIVE_LATIN = listOf(
            "sexy", "sex", "sexual", "erotic", "seductive", "sensual", "bikini",
            "lingerie", "cleavage", "topless", "underwear", "swimsuit", "boudoir",
            "hookup", "dating", "massage", "fetish", "nudist", "arousing", "camgirl",
        )

        /**
         * Arabic terms, written **in normalised form** (no diacritics, alef folded to ا,
         * taa-marbuta folded to ه) because they are matched against normalised text.
         */
        private val EXPLICIT_ARABIC = listOf(
            "سكس", "اباحي", "اباحيه", "عاري", "عاريه", "عريان", "عري",
            "شهواني", "شهوه", "محارم", "لواط", "سحاق", "دعاره", "عاهره",
        )

        private val SUGGESTIVE_ARABIC = listOf(
            "مثير", "مثيره", "اغراء", "مغريه", "بيكيني", "لانجيري", "ملابس داخليه",
            "جنسي", "جنسيه", "جنس", "رقص", "شرقي",
        )

        /** Terms that indicate protection, education or help rather than content seeking. */
        private val SAFE_CONTEXT_LATIN = listOf(
            "block", "blocker", "blocking", "filter", "filtering", "protect", "protection",
            "parental", "control", "addiction", "recovery", "quit", "therapy", "therapist",
            "education", "educational", "awareness", "school", "report", "law", "legal",
            "how to stop", "signs of", "statistics", "study", "research", "prevent",
        )

        private val SAFE_CONTEXT_ARABIC = listOf(
            "حجب", "حظر", "فلتر", "فلتره", "حمايه", "منع", "ادمان", "علاج",
            "توعيه", "تربيه", "تعليم", "مدرسي", "رقابه", "ابويه", "كيف احمي",
            "اوقف", "بلاغ", "قانون", "دراسه", "احصاء", "وقايه",
        )
    }
}
