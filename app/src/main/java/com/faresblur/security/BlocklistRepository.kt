package com.faresblur.security

import android.content.Context
import android.util.Log
import com.faresblur.core.config.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Assembles the effective blocklist from three sources:
 *
 *  1. `assets/blocklist/seed_blocklist.txt` — a small, always-available seed so filtering
 *     does real work out of the box. It is *not* a complete adult-domain list; docs explain
 *     how to ship or fetch a full one.
 *  2. `filesDir/blocklist_cache.txt` — a validated list downloaded by
 *     [com.faresblur.network.BlocklistUpdateWorker].
 *  3. The user's custom domains (stored encrypted in settings).
 *
 * Plus a hard-coded set of encrypted-DNS (DoH) endpoints, which are blocked to stop the
 * most common DNS-filter bypass.
 */
class BlocklistRepository(
    private val context: Context,
    private val settingsRepository: SettingsRepository,
) {

    private val reloadMutex = Mutex()
    private val _blocklist = MutableStateFlow(DomainBlocklist.EMPTY)
    val blocklist: StateFlow<DomainBlocklist> = _blocklist.asStateFlow()

    private var seed: Set<String> = emptySet()
    private var remote: Set<String> = emptySet()
    private var custom: Set<String> = emptySet()

    /** Hot-path accessor for the DNS loop. Never suspends. */
    fun current(): DomainBlocklist = _blocklist.value

    suspend fun ensureLoaded(): DomainBlocklist = reloadMutex.withLock {
        if (_blocklist.value.size > 0) return _blocklist.value
        withContext(Dispatchers.IO) {
            seed = loadSeed()
            remote = loadCache()
            custom = settingsRepository.current().customBlockedDomains.toSet()
            rebuild()
        }
        _blocklist.value
    }

    suspend fun applyCustomDomains(domains: List<String>) = reloadMutex.withLock {
        custom = domains.toSet()
        rebuild()
        Unit
    }

    suspend fun reloadFromDisk() = reloadMutex.withLock {
        withContext(Dispatchers.IO) {
            remote = loadCache()
            seed = if (seed.isEmpty()) loadSeed() else seed
            rebuild()
        }
        _blocklist.value
    }

    /** Called by the updater after it validated and wrote a new cache file. */
    suspend fun onCacheUpdated() = reloadFromDisk()

    fun bulkCounts(): Counts = Counts(seed = seed.size, downloaded = remote.size, custom = custom.size)

    private fun rebuild() {
        // The DoH endpoints are always part of the effective list: they only matter while the
        // local DNS filter is running, and running without them would make filtering bypassable.
        val effective = seed + remote + custom + DOH_BLOCKLIST
        _blocklist.value = DomainBlocklist.of(effective, "seed+remote+custom")
        Log.i(TAG, "blocklist rebuilt: ${_blocklist.value.size} entries")
    }

    private fun loadSeed(): Set<String> = runCatching {
        context.assets.open(SEED_ASSET).bufferedReader().use { reader ->
            parseHostsOrDomains(reader.readLines())
        }
    }.onFailure { Log.w(TAG, "seed blocklist missing", it) }.getOrDefault(emptySet())

    private fun loadCache(): Set<String> {
        val file = File(context.filesDir, CACHE_FILE)
        if (!file.exists()) return emptySet()
        return runCatching {
            file.bufferedReader().use { reader -> parseHostsOrDomains(reader.readLines()) }
        }.onFailure { Log.w(TAG, "cache blocklist unreadable", it) }.getOrDefault(emptySet())
    }

    data class Counts(val seed: Int, val downloaded: Int, val custom: Int) {
        val total: Int get() = seed + downloaded + custom
    }

    companion object {
        private const val TAG = "BlocklistRepository"
        private const val SEED_ASSET = "blocklist/seed_blocklist.txt"
        const val CACHE_FILE = "blocklist_cache.txt"

        /** Hard cap so a malicious/corrupt feed cannot exhaust memory. */
        const val MAX_DOMAINS = 500_000

        /**
         * Encrypted-DNS endpoints. Blocking these keeps DNS going through the local filter;
         * they are only relevant while the local DNS filter is enabled.
         */
        val DOH_BLOCKLIST: Set<String> = setOf(
            "dns.google",
            "dns.google.com",
            "cloudflare-dns.com",
            "mozilla.cloudflare-dns.com",
            "dns.quad9.net",
            "doh.opendns.com",
            "doh.cleanbrowsing.org",
            "dns.nextdns.io",
            "doh.pub",
            "dns.adguard.com",
        )

        /**
         * Parses either a plain domain list (one per line) or an AdBlock/hosts style file.
         * Comments (`#`, `!`) and localhost entries are ignored.
         */
        fun parseHostsOrDomains(lines: List<String>): Set<String> {
            val result = HashSet<String>(lines.size.coerceAtMost(MAX_DOMAINS))
            for (raw in lines) {
                if (result.size >= MAX_DOMAINS) break
                val line = raw.trim()
                if (line.isEmpty() || line.startsWith("#") || line.startsWith("!")) continue
                if (line.startsWith("//")) continue

                val candidate = when {
                    line.startsWith("0.0.0.0 ") || line.startsWith("127.0.0.1 ") ->
                        line.substringAfter(' ').trim().substringBefore(' ')

                    line.startsWith("||") -> line.removePrefix("||").substringBefore('^').substringBefore('/')
                    !line.contains(' ') -> line
                    else -> continue
                }
                if (candidate.isEmpty()) continue
                if (candidate == "localhost" || candidate.startsWith("127.") ||
                    candidate == "0.0.0.0" || candidate.endsWith(".local")
                ) {
                    continue
                }
                DomainMatcher.normalise(candidate)?.let(result::add)
            }
            return result
        }
    }
}
