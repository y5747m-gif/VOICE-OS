package com.faresblur.database

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * One privacy-safe protection event.
 *
 * Explicitly **not** stored: frames, screenshots, thumbnails, search query text, message
 * content, or anything that could reconstruct what the user saw. `subject` only ever holds
 * a blocked *domain* (for web blocks), because a domain is not personal content.
 */
@Entity(tableName = "protection_events")
data class ProtectionEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestamp: Long,
    val module: String,
    val category: Int,
    val confidencePercent: Int,
    val appPackage: String? = null,
    val subject: String? = null,
    val action: String = "",
)

/** Result of a runtime capture probe for one app. */
@Entity(tableName = "capture_probes")
data class ProbeResultEntity(
    @PrimaryKey val appId: String,
    val verdict: String,
    val testedAtMillis: Long,
    val blackFrameRatio: Float,
    val sampledFrames: Int,
)

/** Aggregated counter row returned by the summary queries. */
data class ModuleCount(
    val module: String,
    val count: Int,
)
