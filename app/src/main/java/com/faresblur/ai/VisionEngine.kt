package com.faresblur.ai

import android.graphics.Bitmap
import com.faresblur.core.model.ClassificationResult
import com.faresblur.core.model.EngineInfo

/**
 * FARES VISION AI contract.
 *
 * Implementations must:
 *  * run entirely on-device,
 *  * never persist the bitmap they receive,
 *  * never throw: a failed inference returns [ClassificationResult.safe] with a note so a
 *    single bad frame cannot crash the monitoring service.
 */
interface VisionEngine {

    val info: EngineInfo

    suspend fun classify(bitmap: Bitmap): ClassificationResult

    /** Releases model resources. Safe to call more than once. */
    fun close()
}
