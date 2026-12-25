package com.faresblur.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DomainMatcherTest {

    @Test
    fun `normalises urls to bare domains`() {
        assertEquals("example.com", DomainMatcher.normalise("https://Example.COM/path?q=1"))
        assertEquals("example.com", DomainMatcher.normalise("http://www.example.com"))
        assertEquals("example.com", DomainMatcher.normalise("example.com."))
        assertEquals("example.com", DomainMatcher.normalise("example.com:8080/x"))
        assertEquals("sub.example.co.uk", DomainMatcher.normalise("  SUB.Example.CO.UK  "))
    }

    @Test
    fun `rejects nonsense`() {
        assertNull(DomainMatcher.normalise(""))
        assertNull(DomainMatcher.normalise("not a domain"))
        assertNull(DomainMatcher.normalise("localhost"))
        assertNull(DomainMatcher.normalise("192.168.1.1"))
        assertNull(DomainMatcher.normalise("example.123"))
    }

    @Test
    fun `validates domains`() {
        assertTrue(DomainMatcher.isValidDomain("example.com"))
        assertTrue(DomainMatcher.isValidDomain("a.b.co"))
        assertFalse(DomainMatcher.isValidDomain("-bad.com"))
        assertFalse(DomainMatcher.isValidDomain("bad-.com"))
        assertFalse(DomainMatcher.isValidDomain("no-tld"))
    }

    @Test
    fun `suffixes are ordered from most to least specific`() {
        assertEquals(listOf("a.b.c", "b.c"), DomainMatcher.suffixes("a.b.c"))
    }

    @Test
    fun `blocklist matches domain and every subdomain`() {
        val list = DomainBlocklist.of(listOf("example.com", "www.two.org"), "test")
        assertTrue(list.isBlocked("example.com"))
        assertTrue(list.isBlocked("media.example.com"))
        assertTrue(list.isBlocked("deep.media.example.com"))
        assertTrue(list.isBlocked("EXAMPLE.com."))
        assertTrue(list.isBlocked("two.org"))
        assertFalse(list.isBlocked("notexample.com"))
        assertFalse(list.isBlocked("example.com.evil.net"))
    }

    @Test
    fun `match returns the entry that fired`() {
        val list = DomainBlocklist.of(listOf("example.com"), "test")
        assertEquals("example.com", list.match("cdn.example.com"))
        assertNull(list.match("safe.org"))
    }

    @Test
    fun `hosts file format is parsed and localhost skipped`() {
        val parsed = BlocklistRepository.parseHostsOrDomains(
            listOf(
                "# comment",
                "0.0.0.0 ads.example.com",
                "127.0.0.1 localhost",
                "blocked.example.org",
                "! adblock comment",
                "||tracker.example.net^",
            ),
        )
        assertTrue(parsed.contains("ads.example.com"))
        assertTrue(parsed.contains("blocked.example.org"))
        assertTrue(parsed.contains("tracker.example.net"))
        assertFalse(parsed.contains("localhost"))
    }
}
