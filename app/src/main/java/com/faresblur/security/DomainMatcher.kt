package com.faresblur.security

import java.net.IDN
import java.util.Locale

/**
 * Domain normalisation and suffix matching for the DNS filter.
 *
 * Handles common bypass attempts that do not require a proxy:
 *  * hosting tricks — `www.`, trailing dot, mixed case, `HTTP://` prefixes, explicit ports,
 *  * unicode look-alikes — converted to punycode via [IDN] before comparison,
 *  * sub-domain evasion — an entry blocks the domain *and* every sub-domain,
 *  * path noise — `example.com/path?x=1` reduces to the host.
 */
object DomainMatcher {

    private const val MAX_DOMAIN_LENGTH = 253
    private val LABEL_REGEX = Regex("^[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?$")

    /**
     * Extracts a canonical domain from user input, a URL, or a DNS name.
     * Returns null when the result is not a plausible domain.
     */
    fun normalise(input: String?): String? {
        if (input.isNullOrBlank()) return null
        var value = input.trim().lowercase(Locale.ROOT)

        // Strip the scheme *first*: "https://a.com/x" would otherwise reduce to "https:".
        value = value.substringAfter("://", value)
        value = value.substringBefore('/')
        value = value.substringBefore('?')
        value = value.substringBefore('#')
        if (value.contains('@')) value = value.substringAfterLast('@')
        // Strip a port (but keep IPv6 brackets untouched — those are rejected later).
        if (value.count { it == ':' } == 1) value = value.substringBefore(':')
        value = value.trimEnd('.')
        value = value.removePrefix("www.")

        if (value.isEmpty() || value.length > MAX_DOMAIN_LENGTH) return null
        val ascii = runCatching { IDN.toASCII(value, IDN.ALLOW_UNASSIGNED) }
            .getOrElse { return null }
            .lowercase(Locale.ROOT)

        if (!isValidDomain(ascii)) return null
        return ascii
    }

    fun isValidDomain(domain: String): Boolean {
        if (domain.isEmpty() || domain.length > MAX_DOMAIN_LENGTH) return false
        if (!domain.contains('.')) return false
        val labels = domain.split('.')
        if (labels.any { it.isEmpty() || it.length > 63 }) return false
        if (labels.any { !LABEL_REGEX.matches(it) }) return false
        val tld = labels.last()
        return tld.length >= 2 && !tld.all { it.isDigit() }
    }

    /** All suffix forms of a domain, most specific first: a.b.c → [a.b.c, b.c, c]. */
    fun suffixes(domain: String): List<String> {
        val parts = domain.split('.')
        if (parts.size <= 1) return listOf(domain)
        return (0 until parts.size - 1).map { index -> parts.drop(index).joinToString(".") }
    }
}

/**
 * Immutable blocklist with O(number of labels) lookups.
 *
 * Entries are stored without the `www.` prefix; matching walks every suffix of the
 * queried name so a sub-domain of a blocked domain is blocked too.
 */
class DomainBlocklist private constructor(
    val entries: Set<String>,
    val source: String,
) {
    val size: Int get() = entries.size

    fun isBlocked(domain: String): Boolean = match(domain) != null

    /** Returns the blocklist entry that matched, for the blocking page / event detail. */
    fun match(domain: String): String? {
        if (entries.isEmpty()) return null
        val normalised = domain.lowercase(Locale.ROOT).trimEnd('.')
        if (entries.contains(normalised)) return normalised
        for (suffix in DomainMatcher.suffixes(normalised)) {
            if (entries.contains(suffix)) return suffix
        }
        return null
    }

    fun plus(extra: Set<String>): DomainBlocklist =
        if (extra.isEmpty()) this else DomainBlocklist(entries + extra, source)

    companion object {
        val EMPTY = DomainBlocklist(emptySet(), "empty")

        fun of(domains: Collection<String>, source: String): DomainBlocklist {
            val cleaned = domains.asSequence()
                .mapNotNull { DomainMatcher.normalise(it) }
                .filter { DomainMatcher.isValidDomain(it) }
                .toSet()
            return DomainBlocklist(cleaned, source)
        }
    }
}
