package com.faresblur.permissions

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.core.content.ContextCompat
import com.faresblur.core.notifications.NotificationHelper
import com.faresblur.network.BlocklistUpdateWorker
import com.faresblur.services.accessibility.FaresAccessibilityService
import com.faresblur.services.vpn.FaresVpnService

/**
 * Every permission the product needs, checked against the real system state.
 * No cached "granted" flags, no optimistic assumptions.
 */
object PermissionManager {

    data class PermissionState(
        val accessibilityEnabled: Boolean,
        val vpnConsentGranted: Boolean,
        val notificationsGranted: Boolean,
        val batteryOptimisationIgnored: Boolean,
    ) {
        val coreGranted: Boolean
            get() = accessibilityEnabled && notificationsGranted
    }

    /** The five steps shown by the permission wizard, in the order they must be granted. */
    enum class Step { ACCESSIBILITY, SCREEN_CAPTURE, VPN, NOTIFICATIONS, BATTERY }

    fun state(context: Context): PermissionState = PermissionState(
        accessibilityEnabled = isAccessibilityEnabled(context),
        vpnConsentGranted = vpnConsentIntent(context) == null,
        notificationsGranted = notificationsGranted(context),
        batteryOptimisationIgnored = isBatteryOptimisationIgnored(context),
    )

    fun isAccessibilityEnabled(context: Context): Boolean {
        val manager = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
            ?: return false
        val expected = ComponentName(context, FaresAccessibilityService::class.java)
        val enabled = manager.getEnabledAccessibilityServiceList(
            android.accessibilityservice.AccessibilityServiceInfo.FEEDBACK_ALL_MASK,
        )
        return enabled.any { info ->
            val serviceInfo = info.resolveInfo?.serviceInfo ?: return@any false
            serviceInfo.packageName == expected.packageName &&
                serviceInfo.name == expected.className
        }
    }

    fun notificationsGranted(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            NotificationHelper(context).canPost()
        }

    fun isBatteryOptimisationIgnored(context: Context): Boolean {
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            ?: return false
        return powerManager.isIgnoringBatteryOptimizations(context.packageName)
    }

    /** Non-null when the user still has to approve the VPN consent dialog. */
    fun vpnConsentIntent(context: Context): Intent? = runCatching {
        FaresVpnService.consentIntent(context)
    }.getOrNull()

    // --------------------------------------------------------------- intents

    fun accessibilitySettingsIntent(): Intent =
        Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun notificationSettingsIntent(context: Context): Intent =
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun batteryOptimisationIntent(context: Context): Intent =
        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
            .setData(Uri.parse("package:${context.packageName}"))

    fun batterySettingsIntent(): Intent =
        Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** "Private DNS" is the usual reason DNS filtering stops working. */
    fun isPrivateDnsLikelyEnabled(context: Context): Boolean = runCatching {
        val mode = Settings.Global.getString(context.contentResolver, "private_dns_mode")
        mode != null && mode != "off"
    }.getOrDefault(false)

    fun privateDnsSettingsIntent(): Intent =
        Intent("android.settings.PRIVATE_DNS_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** Called after the wizard completes so periodic maintenance starts. */
    fun onWizardFinished(context: Context) {
        BlocklistUpdateWorker.schedulePeriodic(context)
    }
}
