package com.faresblur.services.vpn

import com.faresblur.security.DomainBlocklist

/** Outcome of one DNS question. */
sealed interface FilterVerdict {
    data class Blocked(val matchedEntry: String, val category: BlockReason) : FilterVerdict
    data class SafeSearch(val target: String, val ipv4: ByteArray) : FilterVerdict
    data object Allowed : FilterVerdict
}

enum class BlockReason { ADULT_DOMAIN, CUSTOM_DOMAIN, DNS_BYPASS }

/**
 * Pure decision logic for a single domain. Kept free of Android types so it is
 * unit-testable and so the DNS loop stays cheap.
 */
class DnsFilter(
    private val blocklistProvider: () -> DomainBlocklist,
    private val customDomainsProvider: () -> Set<String>,
    private val safeSearchEnabled: () -> Boolean,
) {

    fun evaluate(domain: String): FilterVerdict {
        val normalised = domain.trimEnd('.').lowercase()
        if (normalised.isEmpty()) return FilterVerdict.Allowed

        val list = blocklistProvider()
        val match = list.match(normalised)
        if (match != null) {
            val custom = customDomainsProvider().any { it.equals(normalised, ignoreCase = true) }
            val reason = when {
                custom -> BlockReason.CUSTOM_DOMAIN
                SAFE_SEARCH_ENTRIES.containsKey(match) || DNS_BYPASS_HOSTS.contains(match) ->
                    BlockReason.DNS_BYPASS

                else -> BlockReason.ADULT_DOMAIN
            }
            return FilterVerdict.Blocked(match, reason)
        }

        if (safeSearchEnabled()) {
            SAFE_SEARCH_RULES.forEach { (pattern, target) ->
                if (pattern.matches(normalised)) {
                    return FilterVerdict.SafeSearch(target.first, DnsPacket.ipv4ToBytes(target.second))
                }
            }
        }
        return FilterVerdict.Allowed
    }

    companion object {
        /** Hosts that would let a device bypass the local filter by using encrypted DNS. */
        val DNS_BYPASS_HOSTS: Set<String> = setOf(
            "dns.google",
            "cloudflare-dns.com",
            "mozilla.cloudflare-dns.com",
            "dns.quad9.net",
            "doh.opendns.com",
        )

        private val SAFE_SEARCH_ENTRIES: Map<String, String> = mapOf(
            "forcesafesearch.google.com" to "216.239.38.120",
            "restrict.youtube.com" to "216.239.38.120",
            "strict.bing.com" to "204.79.197.220",
        )

        /**
         * DNS-level SafeSearch. Google and Bing publish dedicated SafeSearch frontends that
         * are selected by DNS name, so a CNAME redirect is the only correct mechanism
         * (pointing an A record at the IP alone would not change the served results).
         *
         * Coverage is partial by design: DuckDuckGo, Yandex and Startpage cannot be forced
         * this way, which is stated in the UI.
         */
        val SAFE_SEARCH_RULES: List<Pair<Regex, Pair<String, String>>> = listOf(
            Regex("^(www\\.)?google\\.[a-z]{2,4}(\\.[a-z]{2,4})?$") to
                ("forcesafesearch.google.com" to "216.239.38.120"),
            Regex("^(www\\.)?m\\.google\\.[a-z]{2,4}(\\.[a-z]{2,4})?$") to
                ("forcesafesearch.google.com" to "216.239.38.120"),
            Regex("^(www\\.|m\\.)?youtube\\.com$") to
                ("restrict.youtube.com" to "216.239.38.120"),
            Regex("^(www\\.)?bing\\.com$") to
                ("strict.bing.com" to "204.79.197.220"),
        )
    }
}
