package com.faresblur.core.notifications

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.faresblur.MainActivity
import com.faresblur.R

/**
 * All notifications the product can post, with real permission checks.
 *
 * On API 33+ nothing is posted unless POST_NOTIFICATIONS is granted — no silent failures,
 * the UI reports the state instead.
 */
class NotificationHelper(private val context: Context) {

    private val manager = NotificationManagerCompat.from(context)

    fun ensureChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val system = context.getSystemService(NotificationManager::class.java) ?: return
        system.createNotificationChannel(
            NotificationChannel(
                CHANNEL_SERVICE,
                context.getString(R.string.notif_channel_service),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = context.getString(R.string.notif_channel_service_desc)
                setShowBadge(false)
            },
        )
        system.createNotificationChannel(
            NotificationChannel(
                CHANNEL_EVENTS,
                context.getString(R.string.notif_channel_events),
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = context.getString(R.string.notif_channel_events_desc)
            },
        )
    }

    fun canPost(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            manager.areNotificationsEnabled()
        }

    /** Ongoing notification for the screen-monitoring foreground service. */
    fun buildServiceNotification(
        appLabel: String?,
        eventsToday: Int,
        screenCapture: Boolean,
    ): Notification {
        val text = if (appLabel != null) {
            context.getString(R.string.notif_service_text, appLabel, eventsToday)
        } else {
            context.getString(R.string.notif_service_text_idle)
        }
        return NotificationCompat.Builder(context, CHANNEL_SERVICE)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.notif_service_title))
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(openApp())
            .apply {
                if (!screenCapture) {
                    setSubText(context.getString(R.string.dashboard_status_partial))
                }
            }
            .build()
    }

    fun postServiceNotification(notification: Notification, id: Int = SERVICE_NOTIFICATION_ID) {
        if (!canPost()) return
        runCatching { manager.notify(id, notification) }
    }

    fun postEvent(title: String, body: String) {
        if (!canPost()) return
        val notification = NotificationCompat.Builder(context, CHANNEL_EVENTS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(openApp())
            .build()
        runCatching { manager.notify(EVENT_NOTIFICATION_ID, notification) }
    }

    fun postFailure(body: String) {
        if (!canPost()) return
        val notification = NotificationCompat.Builder(context, CHANNEL_EVENTS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.notif_stopped_title))
            .setContentText(body)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(openApp())
            .build()
        runCatching { manager.notify(FAILURE_NOTIFICATION_ID, notification) }
    }

    fun cancelServiceNotification() {
        runCatching { manager.cancel(SERVICE_NOTIFICATION_ID) }
    }

    private fun openApp(): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    companion object {
        const val CHANNEL_SERVICE = "faresblur_service"
        const val CHANNEL_EVENTS = "faresblur_events"
        const val SERVICE_NOTIFICATION_ID = 4101
        const val EVENT_NOTIFICATION_ID = 4102
        const val FAILURE_NOTIFICATION_ID = 4103
    }
}
