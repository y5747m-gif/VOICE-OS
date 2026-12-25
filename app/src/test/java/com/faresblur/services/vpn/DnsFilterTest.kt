package com.faresblur.services.vpn

import com.faresblur.security.DomainBlocklist
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DnsFilterTest {

    private val blocklist = DomainBlocklist.of(
        listOf("blocked.test", "adult.example", "cloudflare-dns.com"),
        "test",
    )

    private fun filter(safeSearch: Boolean = true, custom: Set<String> = emptySet()) = DnsFilter(
        blocklistProvider = { blocklist },
        customDomainsProvider = { custom },
        safeSearchEnabled = { safeSearch },
    )

    @Test
    fun `blocked domain and subdomain are filtered`() {
        val verdict = filter().evaluate("cdn.blocked.test")
        assertTrue(verdict is FilterVerdict.Blocked)
        assertEquals("blocked.test", (verdict as FilterVerdict.Blocked).matchedEntry)
        assertEquals(BlockReason.ADULT_DOMAIN, verdict.category)
    }

    @Test
    fun `custom domain is attributed to the user list`() {
        val verdict = filter(custom = setOf("adult.example")).evaluate("adult.example")
        assertEquals(BlockReason.CUSTOM_DOMAIN, (verdict as FilterVerdict.Blocked).category)
    }

    @Test
    fun `dns bypass host is classified as bypass`() {
        val verdict = filter().evaluate("cloudflare-dns.com")
        assertEquals(BlockReason.DNS_BYPASS, (verdict as FilterVerdict.Blocked).category)
    }

    @Test
    fun `safe search redirects google when enabled`() {
        val verdict = filter(safeSearch = true).evaluate("www.google.com")
        assertTrue(verdict is FilterVerdict.SafeSearch)
        assertEquals("forcesafesearch.google.com", (verdict as FilterVerdict.SafeSearch).target)
    }

    @Test
    fun `safe search disabled leaves google alone`() {
        assertEquals(FilterVerdict.Allowed, filter(safeSearch = false).evaluate("www.google.com"))
    }

    @Test
    fun `unlisted domain is allowed`() {
        assertEquals(FilterVerdict.Allowed, filter().evaluate("wikipedia.org"))
    }
}
