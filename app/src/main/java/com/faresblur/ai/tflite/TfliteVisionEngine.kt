package com.faresblur.ai.tflite

import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import android.util.Log
import com.faresblur.ai.VisionEngine
import com.faresblur.core.model.ClassificationResult
import com.faresblur.core.model.ContentCategory
import com.faresblur.core.model.EngineInfo
import com.faresblur.core.model.EngineKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.tensorflow.lite.DataType
import org.tensorflow.lite.Interpreter
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel

/**
 * TensorFlow Lite implementation of FARES VISION AI.
 *
 * Contract for the optional model (documented in docs/MODEL.md):
 *  * input  : `[1, H, W, 3]`, NHWC, FLOAT32 in 0..1 or UINT8 in 0..255,
 *  * output : `[1, N]` FLOAT32, either a probability distribution over the N labels in
 *             `assets/models/labels.txt`, or a single NSFW probability when N == 1.
 *
 * The model file is *not* vendored in this repository (binary + licence). If it is absent
 * or incompatible, [VisionEngineFactory] falls back to the heuristic baseline and the UI
 * says so. Nothing here fakes a model.
 */
class TfliteVisionEngine private constructor(
    private val interpreter: Interpreter,
    private val labels: List<ContentCategory>,
    private val inputSize: Int,
    private val floatInput: Boolean,
    private val outputCount: Int,
    override val info: EngineInfo,
) : VisionEngine {

    private val mutex = Mutex()
    private val inputBuffer: ByteBuffer = createInputBuffer()

    override suspend fun classify(bitmap: Bitmap): ClassificationResult =
        withContext(Dispatchers.Default) {
            mutex.withLock {
                val started = SystemClock.elapsedRealtime()
                try {
                    fillInput(bitmap)
                    val output = Array(1) { FloatArray(outputCount) }
                    interpreter.run(inputBuffer, output)
                    interpret(output[0], SystemClock.elapsedRealtime() - started)
                } catch (error: Throwable) {
                    Log.w(TAG, "tflite inference failed", error)
                    ClassificationResult.safe(EngineKind.TFLITE_MODEL, SystemClock.elapsedRealtime() - started)
                        .copy(notes = "inference_error")
                }
            }
        }

    private fun createInputBuffer(): ByteBuffer {
        val bytesPerChannel = if (floatInput) 4 else 1
        return ByteBuffer
            .allocateDirect(inputSize * inputSize * 3 * bytesPerChannel)
            .order(ByteOrder.nativeOrder())
    }

    private fun fillInput(bitmap: Bitmap) {
        val scaled = Bitmap.createScaledBitmap(bitmap, inputSize, inputSize, true)
        val pixels = IntArray(inputSize * inputSize)
        scaled.getPixels(pixels, 0, inputSize, 0, 0, inputSize, inputSize)
        if (scaled !== bitmap) scaled.recycle()

        inputBuffer.rewind()
        if (floatInput) {
            for (pixel in pixels) {
                inputBuffer.putFloat(((pixel shr 16) and 0xFF) / 255f)
                inputBuffer.putFloat(((pixel shr 8) and 0xFF) / 255f)
                inputBuffer.putFloat((pixel and 0xFF) / 255f)
            }
        } else {
            for (pixel in pixels) {
                inputBuffer.put(((pixel shr 16) and 0xFF).toByte())
                inputBuffer.put(((pixel shr 8) and 0xFF).toByte())
                inputBuffer.put((pixel and 0xFF).toByte())
            }
        }
        inputBuffer.rewind()
    }

    private fun interpret(raw: FloatArray, millis: Long): ClassificationResult {
        if (raw.size == 1) {
            // Single-output NSFW probability head.
            val p = raw[0].coerceIn(0f, 1f)
            val category = if (p >= 0.5f) ContentCategory.EXPLICIT_NUDITY else ContentCategory.SAFE
            val scores = mapOf(
                ContentCategory.SAFE to (1f - p),
                ContentCategory.EXPLICIT_NUDITY to p,
            )
            return ClassificationResult(
                category = category,
                confidence = if (category == ContentCategory.SAFE) 1f - p else p,
                engine = EngineKind.TFLITE_MODEL,
                inferenceMillis = millis,
                scores = scores,
                notes = "single_output_head",
            )
        }

        val sum = raw.sum()
        val normalised = if (sum > 0.5f && sum < 1.5f) raw else softmax(raw)

        var bestIndex = 0
        var bestValue = -1f
        val scores = LinkedHashMap<ContentCategory, Float>()
        for (i in normalised.indices) {
            val category = labels.getOrNull(i) ?: continue
            val value = normalised[i]
            scores[category] = maxOf(scores[category] ?: 0f, value)
            if (value > bestValue) {
                bestValue = value
                bestIndex = i
            }
        }

        val category = labels.getOrElse(bestIndex) { ContentCategory.SAFE }
        val second = normalised.sortedDescending().getOrElse(1) { 0f }
        val uncertain = bestValue - second < UNCERTAINTY_MARGIN && category != ContentCategory.SAFE

        return ClassificationResult(
            category = category,
            confidence = bestValue.coerceIn(0f, 1f),
            engine = EngineKind.TFLITE_MODEL,
            inferenceMillis = millis,
            scores = scores,
            uncertain = uncertain,
            notes = "softmax_margin=" + (bestValue - second),
        )
    }

    private fun softmax(input: FloatArray): FloatArray {
        val max = input.max()
        val exp = FloatArray(input.size) { kotlin.math.exp(input[it] - max) }
        val total = exp.sum().takeIf { it > 0f } ?: 1f
        return FloatArray(input.size) { exp[it] / total }
    }

    override fun close() {
        runCatching { interpreter.close() }
    }

    companion object {
        private const val TAG = "TfliteVisionEngine"
        private const val UNCERTAINTY_MARGIN = 0.12f

        const val MODEL_ASSET = "models/fares_vision_nsfw.tflite"
        const val LABELS_ASSET = "models/labels.txt"

        fun create(context: Context): Result<TfliteVisionEngine> = runCatching {
            val categories = readLabels(context)
            val interpreter = Interpreter(
                loadModelBuffer(context),
                Interpreter.Options().setNumThreads(THREADS),
            )

            val inputTensor = interpreter.getInputTensor(0)
            val shape = inputTensor.shape()
            require(shape.size == 4 && shape[3] == 3) {
                "unsupported input shape ${shape.toList()} (expected [1,H,W,3])"
            }
            val height = shape[1]
            val width = shape[2]
            val size = minOf(height, width)
            val floatInput = when (inputTensor.dataType()) {
                DataType.FLOAT32 -> true
                DataType.UINT8 -> false
                else -> error("unsupported input type ${inputTensor.dataType()}")
            }

            val outputTensor = interpreter.getOutputTensor(0)
            require(outputTensor.dataType() == DataType.FLOAT32) {
                "unsupported output type ${outputTensor.dataType()}"
            }
            val outputCount = outputTensor.shape().last()
            require(outputCount == 1 || outputCount == categories.size) {
                "output count $outputCount does not match ${categories.size} labels"
            }

            val info = EngineInfo(
                kind = EngineKind.TFLITE_MODEL,
                name = "FARES Vision TFLite ($width×$height)",
                inputSize = size,
                trainedModel = true,
                reason = null,
            )
            TfliteVisionEngine(interpreter, categories, size, floatInput, outputCount, info)
        }

        private fun readLabels(context: Context): List<ContentCategory> {
            val lines = context.assets.open(LABELS_ASSET).bufferedReader().use { it.readLines() }
                .map { it.trim() }
                .filter { it.isNotEmpty() }
            require(lines.isNotEmpty()) { "labels file is empty" }
            return lines.map { line ->
                val normalised = line.uppercase().replace(' ', '_').replace('-', '_')
                ContentCategory.entries.firstOrNull { it.name == normalised }
                    ?: error("label '$line' is not a FARES BLUR category")
            }
        }

        private fun loadModelBuffer(context: Context): ByteBuffer {
            // Assets are stored uncompressed (see app/build.gradle.kts) but copying once to
            // internal storage keeps memory-mapping reliable across OEM asset implementations.
            val target = File(context.filesDir, "fares_vision_model.tflite")
            if (!target.exists() || target.length() == 0L) {
                context.assets.open(MODEL_ASSET).use { input ->
                    target.outputStream().use { output -> input.copyTo(output, DEFAULT_BUFFER_SIZE) }
                }
            }
            return FileInputStream(target).channel.map(FileChannel.MapMode.READ_ONLY, 0, target.length())
        }

        private val THREADS: Int = Runtime.getRuntime().availableProcessors().coerceIn(1, 2)
    }
}
