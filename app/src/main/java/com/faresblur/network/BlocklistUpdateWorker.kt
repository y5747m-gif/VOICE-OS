package com.faresblur.network

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.faresblur.FaresBlurApp
import com.faresblur.security.BlocklistRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

/**
 * Downloads a blocklist, validates it, and atomically replaces the local cache.
 *
 * Safety rules:
 *  * HTTPS only,
 *  * hard size cap so a bad endpoint cannot fill storage,
 *  * at least [MIN_ENTRIES] valid entries, otherwise the download is rejected and the
 *    previous list stays in place,
 *  * written to a temp file and renamed, so a partial download never becomes the cache.
 */
class BlocklistUpdateWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val app = applicationContext as? FaresBlurApp ?: return@withContext Result.failure()
        val url = inputData.getString(KEY_URL) ?: DEFAULT_URL

        try {
            val lines = download(url) ?: return@withContext Result.retry()
            val domains = BlocklistRepository.parseHostsOrDomains(lines)
            if (domains.size < MIN_ENTRIES) {
                Log.w(TAG, "rejected list from $url: only ${domains.size} valid entries")
                return@withContext Result.failure()
            }
            writeCache(domains)
            app.container.blocklistRepository.onCacheUpdated()
            app.container.settingsRepository.update {
                it.copy(blocklistLastUpdatedMillis = System.currentTimeMillis())
            }
            Log.i(TAG, "blocklist updated: ${domains.size} domains")
            Result.success()
        } catch (error: Throwable) {
            Log.w(TAG, "blocklist update failed", error)
            Result.retry()
        }
    }

    private fun download(url: String): List<String>? {
        if (!url.startsWith("https://")) {
            Log.w(TAG, "refusing non-https blocklist url")
            return null
        }
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 30_000
            requestMethod = "GET"
            setRequestProperty("User-Agent", "FaresBlur/1.0 (blocklist updater)")
            instanceFollowRedirects = true
        }
        return try {
            if (connection.responseCode !in 200..299) {
                Log.w(TAG, "unexpected status ${connection.responseCode}")
                return null
            }
            connection.inputStream.bufferedReader().use { reader ->
                val lines = ArrayList<String>(8_192)
                var bytesRead = 0L
                while (true) {
                    val line = reader.readLine() ?: break
                    bytesRead += line.length + 1
                    if (bytesRead > MAX_BYTES) {
                        Log.w(TAG, "blocklist exceeded size cap, aborting")
                        return null
                    }
                    lines += line
                }
                Log.i(TAG, "downloaded ${lines.size} lines ($bytesRead bytes)")
                lines
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun writeCache(domains: Set<String>) {
        val filesDir = applicationContext.filesDir
        val target = File(filesDir, BlocklistRepository.CACHE_FILE)
        val temp = File(filesDir, "${BlocklistRepository.CACHE_FILE}.tmp")
        temp.bufferedWriter().use { writer ->
            domains.forEach { domain ->
                writer.write(domain)
                writer.newLine()
            }
        }
        if (target.exists() && !target.delete()) Log.w(TAG, "could not delete previous cache")
        if (!temp.renameTo(target)) Log.w(TAG, "could not move new cache into place")
    }

    companion object {
        private const val TAG = "BlocklistUpdateWorker"
        const val KEY_URL = "url"
        const val UNIQUE_PERIODIC_WORK = "faresblur_blocklist_periodic"
        const val UNIQUE_MANUAL_WORK = "faresblur_blocklist_manual"
        private const val MIN_ENTRIES = 200
        private const val MAX_BYTES = 32L * 1024 * 1024

        /**
         * Default feed: a maintained hosts-format adult list. Any HTTPS source can be used;
         * the payload is validated before it replaces the cache.
         */
        const val DEFAULT_URL =
            "https://raw.githubusercontent.com/StevenBlack/hosts/master/alternates/porn/hosts"

        fun schedulePeriodic(context: Context) {
            val request = PeriodicWorkRequestBuilder<BlocklistUpdateWorker>(7, TimeUnit.DAYS)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.UNMETERED)
                        .setRequiresBatteryNotLow(true)
                        .build(),
                )
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_PERIODIC_WORK,
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }

        /** Manual refresh from the Web protection screen. */
        fun runNow(context: Context) {
            val request = OneTimeWorkRequestBuilder<BlocklistUpdateWorker>()
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build(),
                )
                .setInputData(workDataOf(KEY_URL to DEFAULT_URL))
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                UNIQUE_MANUAL_WORK,
                ExistingWorkPolicy.REPLACE,
                request,
            )
        }
    }
}
