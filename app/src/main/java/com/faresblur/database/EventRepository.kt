package com.faresblur.database

import com.faresblur.core.model.CaptureProbeResult
import com.faresblur.core.model.CaptureProbeVerdict
import com.faresblur.core.model.ContentCategory
import com.faresblur.core.model.ProtectionModule
import com.faresblur.core.runtime.ProtectionRuntime
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.Calendar
import java.util.concurrent.TimeUnit

/** Aggregated, privacy-safe history numbers for the dashboard and history screen. */
data class EventSummary(
    val total: Int = 0,
    val images: Int = 0,
    val videos: Int = 0,
    val web: Int = 0,
    val search: Int = 0,
) {
    val protectedTotal: Int get() = images + videos + web + search
}

class EventRepository(
    private val eventDao: ProtectionEventDao,
    private val probeDao: ProbeResultDao,
    private val runtime: ProtectionRuntime,
) {

    fun recentEvents(limit: Int = 40): Flow<List<ProtectionEventEntity>> = eventDao.recent(limit)

    fun totalCount(): Flow<Int> = eventDao.totalCount()

    fun totalToday(): Flow<Int> = eventDao.countSinceFlow(startOfToday()).map { count ->
        runtime.setEventsToday(count)
        count
    }

    fun probes(): Flow<List<ProbeResultEntity>> = probeDao.all()

    suspend fun record(
        module: ProtectionModule,
        category: ContentCategory,
        confidencePercent: Int,
        appPackage: String? = null,
        subject: String? = null,
        action: String = "",
    ) {
        // Never persist free-form content: `subject` is restricted to domains.
        val safeSubject = subject?.takeIf { module == ProtectionModule.WEBSITE_FILTERING }
            ?.take(120)
        eventDao.insert(
            ProtectionEventEntity(
                timestamp = System.currentTimeMillis(),
                module = module.name,
                category = category.ordinal,
                confidencePercent = confidencePercent.coerceIn(0, 100),
                appPackage = appPackage,
                subject = safeSubject,
                action = action,
            ),
        )
        runtime.setEventsToday(eventDao.countSince(startOfToday()))
    }

    suspend fun summary(): EventSummary {
        val counts = eventDao.countsByModuleAll().associate { it.module to it.count }
        return EventSummary(
            total = counts.values.sum(),
            images = counts[ProtectionModule.IMAGE_DETECTION.name] ?: 0,
            videos = counts[ProtectionModule.VIDEO_DETECTION.name] ?: 0,
            web = counts[ProtectionModule.WEBSITE_FILTERING.name] ?: 0,
            search = counts[ProtectionModule.SEARCH_PROTECTION.name] ?: 0,
        )
    }

    suspend fun countToday(): Int = eventDao.countSince(startOfToday()).also(runtime::setEventsToday)

    suspend fun prune(retentionDays: Int) {
        val cutoff = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(retentionDays.toLong())
        eventDao.deleteOlderThan(cutoff)
    }

    suspend fun clearAll() {
        eventDao.deleteAll()
        runtime.setEventsToday(0)
    }

    suspend fun saveProbe(result: CaptureProbeResult) {
        probeDao.upsert(
            ProbeResultEntity(
                appId = result.appId,
                verdict = result.verdict.name,
                testedAtMillis = result.testedAtMillis,
                blackFrameRatio = result.blackFrameRatio,
                sampledFrames = result.sampledFrames,
            ),
        )
        runtime.recordProbe(result)
    }

    suspend fun loadProbesIntoRuntime() {
        probeDao.allOnce().forEach { entity ->
            runtime.recordProbe(
                CaptureProbeResult(
                    appId = entity.appId,
                    verdict = CaptureProbeVerdict.fromName(entity.verdict),
                    testedAtMillis = entity.testedAtMillis,
                    blackFrameRatio = entity.blackFrameRatio,
                    sampledFrames = entity.sampledFrames,
                ),
            )
        }
    }

    suspend fun clearProbes() = probeDao.deleteAll()

    private fun startOfToday(): Long = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
}
