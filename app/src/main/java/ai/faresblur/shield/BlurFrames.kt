package ai.faresblur.shield

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import ai.faresblur.core.BlurLevel

/**
 * The only place the screen guard keeps pixels.
 *
 * [ScreenBlurService] stores one tiny tile of the newest
 * captured frame (a few kilobytes). Nothing readable is retained: the tile is
 * already far too small to recognise, it is overwritten on every capture, and
 * the blur the user sees is that tile stretched back over the display.
 */
internal object BlurFrames {

    @Volatile private var latest: Bitmap? = null

    @Synchronized fun hasFrame(): Boolean = latest != null

    @Synchronized fun put(frame: Bitmap) {
        val previous = latest
        latest = frame
        if (previous !== frame) runCatching { previous?.recycle() }
    }

    @Synchronized fun clear() {
        val previous = latest
        latest = null
        runCatching { previous?.recycle() }
    }

    /**
     * Returns a small tile that looks like the frozen, heavily blurred screen
     * once it is stretched to the display size, or null when no frame was ever
     * captured (for example when the screen-sharing consent was declined).
     */
    @Synchronized fun blurred(level: BlurLevel): Bitmap? {
        val source = latest ?: return null
        if (source.isRecycled || source.width < 4 || source.height < 4) return null
        val width = (source.width / level.tileDivisor).coerceIn(2, 96)
        val height = (source.height / level.tileDivisor).coerceIn(2, 160)
        return runCatching {
            val tile = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            Canvas(tile).drawBitmap(
                source,
                null,
                Rect(0, 0, width, height),
                Paint().apply { isFilterBitmap = true },
            )
            val pixels = IntArray(width * height)
            tile.getPixels(pixels, 0, width, 0, 0, width, height)
            boxBlur(pixels, width, height, level.smoothing)
            tile.setPixels(pixels, 0, width, 0, 0, width, height)
            tile
        }.getOrNull()
    }

    /** Separable box blur over packed ARGB pixels; small tiles only, never the raw frame. */
    private fun boxBlur(pixels: IntArray, width: Int, height: Int, radius: Int) {
        if (radius <= 0 || width < 2 || height < 2) return
        val pass = IntArray(pixels.size)
        for (y in 0 until height) {
            val row = y * width
            for (x in 0 until width) {
                var red = 0
                var green = 0
                var blue = 0
                var count = 0
                for (dx in -radius..radius) {
                    val pixel = pixels[row + (x + dx).coerceIn(0, width - 1)]
                    red += (pixel shr 16) and 0xFF
                    green += (pixel shr 8) and 0xFF
                    blue += pixel and 0xFF
                    count++
                }
                pass[row + x] = (0xFF shl 24) or ((red / count) shl 16) or
                    ((green / count) shl 8) or (blue / count)
            }
        }
        for (x in 0 until width) {
            for (y in 0 until height) {
                var red = 0
                var green = 0
                var blue = 0
                var count = 0
                for (dy in -radius..radius) {
                    val pixel = pass[(y + dy).coerceIn(0, height - 1) * width + x]
                    red += (pixel shr 16) and 0xFF
                    green += (pixel shr 8) and 0xFF
                    blue += pixel and 0xFF
                    count++
                }
                pixels[y * width + x] = (0xFF shl 24) or ((red / count) shl 16) or
                    ((green / count) shl 8) or (blue / count)
            }
        }
    }
}
