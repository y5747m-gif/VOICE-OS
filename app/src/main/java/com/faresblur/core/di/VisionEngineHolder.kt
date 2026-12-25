package com.faresblur.core.di

import android.app.Application
import android.util.Log
import com.faresblur.ai.VisionEngine
import com.faresblur.ai.VisionEngineFactory
import com.faresblur.core.model.EngineInfo
import com.faresblur.core.runtime.ProtectionRuntime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Lazily creates the single vision engine instance shared by every consumer.
 *
 * Model loading is expensive (file map + interpreter init), so it happens off the main
 * thread on first use, exactly once, and the result — including the *reason* a model is
 * not active — is published to the runtime for the UI to display.
 */
class VisionEngineHolder(
    private val application: Application,
    private val runtime: ProtectionRuntime,
) {

    private val mutex = Mutex()

    @Volatile
    private var engine: VisionEngine? = null

    val info: EngineInfo? get() = engine?.info

    suspend fun get(): VisionEngine = mutex.withLock {
        engine ?: withContext(Dispatchers.IO) { VisionEngineFactory.create(application) }
            .also { created ->
                engine = created
                runtime.setEngineInfo(created.info)
                Log.i(TAG, "vision engine ready: ${created.info.kind} (${created.info.reason ?: "ok"})")
            }
    }

    suspend fun reload(): VisionEngine = mutex.withLock {
        withContext(Dispatchers.IO) {
            engine?.close()
            VisionEngineFactory.create(application)
        }.also { created ->
            engine = created
            runtime.setEngineInfo(created.info)
        }
    }

    fun close() {
        engine?.close()
        engine = null
    }

    private companion object {
        const val TAG = "VisionEngineHolder"
    }
}
