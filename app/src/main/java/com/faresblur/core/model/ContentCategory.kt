package com.faresblur.core.model

/**
 * FARES VISION AI output taxonomy.
 *
 * Declared in severity order; the ordinal is what gets persisted in the event database,
 * so never reorder these constants without a database migration.
 */
enum class ContentCategory(val severity: Int) {
    SAFE(0),
    SUGGESTIVE(1),
    PARTIAL_NUDITY(2),
    EXPLICIT_NUDITY(3),
    SEXUAL_CONTENT(4);

    val isUnsafe: Boolean get() = this != SAFE

    companion object {
        fun fromOrdinal(value: Int): ContentCategory =
            entries.firstOrNull { it.ordinal == value } ?: SAFE
    }
}
