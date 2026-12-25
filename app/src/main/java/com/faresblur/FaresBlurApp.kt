package com.faresblur

import android.app.Application
import android.util.Log
import androidx.work.Configuration
import com.faresblur.core.di.ServiceContainer

class FaresBlurApp : Application(), Configuration.Provider {

    lateinit var container: ServiceContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = ServiceContainer(this)
        container.start()
        Log.i(TAG, "FARES BLUR ${BuildConfig.VERSION_NAME} started")
    }

    /** WorkManager is initialised manually (the default initializer is removed in the manifest). */
    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setMinimumLoggingLevel(Log.INFO)
            .build()

    private companion object {
        const val TAG = "FaresBlurApp"
    }
}
