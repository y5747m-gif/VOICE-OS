package com.faresblur.core.di

import android.app.Application
import com.faresblur.ai.text.SearchQueryClassifier
import com.faresblur.blur.OverlayBridge
import com.faresblur.core.config.ProtectionSettings
import com.faresblur.core.config.SettingsRepository
import com.faresblur.core.notifications.NotificationHelper
import com.faresblur.core.runtime.ProtectionRuntime
import com.faresblur.database.EventRepository
import com.faresblur.database.FaresDatabase
import com.faresblur.monitoring.DeviceConditions
import com.faresblur.network.BlocklistUpdateWorker
import com.faresblur.security.BlocklistRepository
import com.faresblur.services.protection_manager.ProtectionServiceManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Manual dependency graph for the whole application.
 *
 * One instance lives in [com.faresblur.FaresBlurApp]; services, workers and view models
 * obtain it through the application, so there are no hidden global singletons and no
 * service ever constructs a second database or engine.
 */
class ServiceContainer(val application: Application) {

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val runtime = ProtectionRuntime()

    val settingsRepository = SettingsRepository(application)

    val settings: StateFlow<ProtectionSettings> = settingsRepository.settings
        .stateIn(appScope, SharingStarted.Eagerly, ProtectionSettings.DEFAULT)

    private val database: FaresDatabase by lazy { FaresDatabase.create(application) }

    val eventRepository: EventRepository by lazy {
        EventRepository(database.protectionEventDao(), database.probeResultDao(), runtime)
    }

    val notifications: NotificationHelper by lazy { NotificationHelper(application) }

    val blocklistRepository: BlocklistRepository by lazy {
        BlocklistRepository(application, settingsRepository)
    }

    val overlayBridge = OverlayBridge()

    val visionEngine = VisionEngineHolder(application, runtime)

    val queryClassifier = SearchQueryClassifier()

    val deviceConditions = DeviceConditions(application)

    val protectionManager by lazy { ProtectionServiceManager(application, this) }

    /** Called once from Application.onCreate. */
    fun start() {
        notifications.ensureChannels()

        appScope.launch {
            eventRepository.loadProbesIntoRuntime()
            eventRepository.countToday()
        }
        appScope.launch {
            // Warm the engine so the first frame is not delayed by model loading.
            val engine = visionEngine.get()
            runtime.reportLayer(
                com.faresblur.core.model.ProtectionModule.AI_CLASSIFICATION,
                if (engine.info.trainedModel) {
                    com.faresblur.core.model.ServiceState.HEALTHY
                } else {
                    com.faresblur.core.model.ServiceState.DEGRADED
                },
                reason = if (engine.info.trainedModel) "model_active" else "heuristic_baseline",
            )
        }
        appScope.launch {
            blocklistRepository.ensureLoaded().also { list ->
                blocklistRepository.applyCustomDomains(settings.value.customBlockedDomains)
                // Search protection stays STOPPED until the accessibility service actually
                // connects — a loaded blocklist is not proof that the guard is running.
                android.util.Log.i("ServiceContainer", "blocklist ready: ${list.size} domains")
            }
        }

        BlocklistUpdateWorker.schedulePeriodic(application)

        appScope.launch {
            protectionManager.restoreAfterProcessStart()
        }
    }
}
