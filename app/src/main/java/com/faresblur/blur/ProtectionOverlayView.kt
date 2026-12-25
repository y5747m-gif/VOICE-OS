package com.faresblur.blur

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import com.faresblur.core.config.BlurIntensity
import kotlin.math.max
import kotlin.math.min

/**
 * Backdrop of the protection shield.
 *
 * ### Why this is a cover and not an optical blur
 * No Android API lets one app apply a blur filter to *another* app's rendered pixels. The
 * only honest implementations are (a) drawing an opaque/frosted layer above the content, or
 * (b) mirroring captured frames back — which would mean re-exposing the very content we are
 * hiding. FARES BLUR does (a): the region is fully occluded with a frosted cybersecurity
 * surface, and "blur intensity" controls opacity/feather, which is exactly what the user
 * sees in the UI.
 */
class ProtectionOverlayView(context: Context) : View(context) {

    var intensity: BlurIntensity = BlurIntensity.MEDIUM
        set(value) {
            field = value
            invalidate()
        }

    /** Covered area in view coordinates. Null = whole screen. */
    var coverage: RectF? = null
        set(value) {
            field = value
            invalidate()
        }

    private val dimPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(38, 39, 168, 255)
        strokeWidth = max(1f, 1f * resources.displayMetrics.density)
        style = Paint.Style.STROKE
    }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(110, 39, 168, 255)
        style = Paint.Style.STROKE
        strokeWidth = max(1.5f, 1.5f * resources.displayMetrics.density)
    }
    private val target = RectF()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val density = resources.displayMetrics.density
        val hasRegion = coverage?.let { it.width() > 1f && it.height() > 1f } == true
        if (hasRegion) {
            target.set(coverage!!)
            val feather = intensity.feather * density
            target.inset(-feather, -feather)
        } else {
            target.set(0f, 0f, width.toFloat(), height.toFloat())
        }

        val alpha = (intensity.shieldOpacity * 255).toInt().coerceIn(0, 255)
        val radius = if (hasRegion) 28f * density else 0f

        dimPaint.shader = LinearGradient(
            target.left, target.top, target.right, target.bottom,
            intArrayOf(
                Color.argb(alpha, 8, 10, 14),
                Color.argb(alpha, 16, 20, 29),
                Color.argb(alpha, 8, 10, 14),
            ),
            null,
            Shader.TileMode.CLAMP,
        )
        canvas.drawRoundRect(target, radius, radius, dimPaint)

        // Electric-blue glow from the middle of the covered area.
        glowPaint.shader = RadialGradient(
            target.centerX(), target.centerY(),
            max(target.width(), target.height()) * 0.62f,
            Color.argb(46, 8, 120, 255),
            Color.TRANSPARENT,
            Shader.TileMode.CLAMP,
        )
        canvas.drawRoundRect(target, radius, radius, glowPaint)

        // Fine geometric hairlines — no cartoon artefacts, no large gradients.
        val spacing = 16f * density
        val save = canvas.save()
        canvas.clipRect(target)
        var offset = target.left - target.height()
        while (offset < target.right) {
            canvas.drawLine(offset, target.bottom, offset + target.height(), target.top, linePaint)
            offset += spacing
        }
        canvas.restoreToCount(save)

        canvas.drawRoundRect(target, radius, radius, borderPaint)
    }

    /** Convenience for computing a region in view coordinates from normalised bounds. */
    fun coverageFor(left: Float, top: Float, right: Float, bottom: Float): RectF {
        val l = min(left, right).coerceIn(0f, 1f) * width
        val t = min(top, bottom).coerceIn(0f, 1f) * height
        val r = max(left, right).coerceIn(0f, 1f) * width
        val b = max(top, bottom).coerceIn(0f, 1f) * height
        return RectF(l, t, r, b)
    }
}
