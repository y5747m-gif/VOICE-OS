package com.faresblur.services

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.faresblur.FaresBlurApp
import com.faresblur.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Restores what Android allows after a reboot.
 *
 * Restored: the local DNS filter (its consent survives reboots).
 * **Not** restored: screen capture — MediaProjection tokens are single-use and require a
 * fresh consent dialog, so the user gets a notification instead of a false "active" state.
 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        when (intent?.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> {
                val app = context.applicationContext as? FaresBlurApp ?: return
                val pendingResult = goAsync()
                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                    try {
                        val settings = app.container.settingsRepository.current()
                        if (!settings.protectionEnabled || !settings.autoStartOnBoot) {
                            Log.i(TAG, "auto start disabled, nothing restored")
                            return@launch
                        }
                        app.container.protectionManager.refreshPermissionDerivedState()
                        app.container.protectionManager.startWebsiteFiltering()
                        if (settings.notifyOnFailure) {
                            app.container.notifications.postFailure(
                                app.getString(R.string.perm_projection_why),
                            )
                        }
                    } catch (error: Throwable) {
                        Log.w(TAG, "boot restore failed", error)
                    } finally {
                        pendingResult.finish()
                    }
                }
            }

            else -> Unit
        }
    }

    private companion object {
        const val TAG = "BootReceiver"
    }
}
