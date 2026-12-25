package com.faresblur.core.model

/**
 * Region of a frame that triggered protection, in normalised coordinates (0..1).
 * Used by region-based cover; if unavailable the shield covers the whole screen.
 */
data class DetectionRegion(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
    val area: Float get() = width * height

    val isUsable: Boolean
        get() = width > 0.02f && height > 0.02f && left in 0f..1f && top in 0f..1f &&
            right in 0f..1f && bottom in 0f..1f

    fun padded(fraction: Float): DetectionRegion {
        val padX = width * fraction
        val padY = height * fraction
        return DetectionRegion(
            left = (left - padX).coerceIn(0f, 1f),
            top = (top - padY).coerceIn(0f, 1f),
            right = (right + padX).coerceIn(0f, 1f),
            bottom = (bottom + padY).coerceIn(0f, 1f),
        )
    }
}
