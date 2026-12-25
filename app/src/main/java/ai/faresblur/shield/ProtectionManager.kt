package ai.faresblur.shield

import android.Manifest
import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import ai.faresblur.FaresBlurApplication
import ai.faresblur.settings.AppLanguage
import ai.faresblur.settings.localized

internal data class ShieldAppOption(val packageName: String, val label: String)

/**
 * Permission checks and start/stop wiring for the three local shield layers:
 * the domain filter (VPN), the screen monitor (accessibility) and the blur
 * guard (MediaProjection). Every check reads real Android state; nothing here
 * assumes a grant.
 */
internal object ProtectionManager {

    fun store(context: Context): ShieldStore =
        (context.applicationContext as FaresBlurApplication).shield

    /** Overlay and service text follows the in-app language choice, not only the system locale. */
    fun localizedContext(context: Context): Context {
        val language = (context.applicationContext as? FaresBlurApplication)
            ?.settings?.state?.value?.language ?: AppLanguage.ARABIC
        return context.localized(language)
    }

    // -- Real permission state -------------------------------------------------------------------

    fun isAccessibilityEnabled(context: Context): Boolean {
        val enabled = Settings.Secure.getString(
            context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        ) ?: return false
        val ours = ShieldAccessibilityService::class.java.name
        return enabled.split(':').any { it.contains(ours) }
    }

    fun canDrawOverlays(context: Context): Boolean = Settings.canDrawOverlays(context)

    fun usageAccessGranted(context: Context): Boolean {
        val manager = context.getSystemService(AppOpsManager::class.java) ?: return false
        @Suppress("DEPRECATION") // The literal op string is available on every supported API level.
        val mode = manager.checkOpNoThrow(
            "android:get_usage_stats", android.os.Process.myUid(), context.packageName,
        )
        return mode == AppOpsManager.MODE_ALLOWED
    }

    /** Null from [VpnService.prepare] means the user has already consented to this app's VPN. */
    fun vpnConsentIntent(context: Context): Intent? = VpnService.prepare(context)

    fun vpnConsentGranted(context: Context): Boolean = vpnConsentIntent(context) == null

    fun notificationsGranted(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun batteryExemptionGranted(context: Context): Boolean {
        val manager = context.getSystemService(PowerManager::class.java) ?: return false
        return manager.isIgnoringBatteryOptimizations(context.packageName)
    }

    // -- Settings deep links ---------------------------------------------------------------------

    fun accessibilitySettingsIntent() = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)

    fun overlaySettingsIntent(context: Context) = Intent(
        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
        Uri.parse("package:${context.packageName}"),
    )

    fun usageAccessSettingsIntent() = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)

    fun batterySettingsIntent(context: Context) = Intent(
        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
        Uri.parse("package:${context.packageName}"),
    )

    // -- App picker ------------------------------------------------------------------------------

    /** Launchable apps only, via the LAUNCHER intent query — no QUERY_ALL_PACKAGES needed. */
    fun installedLauncherApps(context: Context): List<ShieldAppOption> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = if (Build.VERSION.SDK_INT >= 33) {
            context.packageManager.queryIntentActivities(
                intent, PackageManager.ResolveInfoFlags.of(0),
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.queryIntentActivities(intent, 0)
        }
        return resolved
            .mapNotNull { info ->
                val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                if (pkg == context.packageName) return@mapNotNull null
                ShieldAppOption(pkg, info.loadLabel(context.packageManager).toString())
            }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase() }
    }

    // -- Layers on/off ---------------------------------------------------------------------------

    /**
     * Turns the master switch on or off. The domain filter starts only when its
     * VPN consent was already granted, the screen monitor is started by Android
     * itself whenever the user enabled the accessibility service, and the blur
     * guard always needs a fresh screen-sharing consent (see ScreenBlurService).
     */
    fun setMasterEnabled(context: Context, enabled: Boolean) {
        val shield = store(context)
        if (enabled) {
            shield.update { it.copy(masterEnabled = true) }
            if (shield.current().dnsEnabled && vpnConsentGranted(context)) startVpn(context)
        } else {
            shield.update { it.copy(masterEnabled = false, imageScanEnabled = false) }
            stopVpn(context)
            stopBlur(context)
            BlurOverlay.hide()
        }
    }

    fun startVpn(context: Context): Boolean {
        if (!vpnConsentGranted(context)) return false
        context.startService(Intent(context, ShieldVpnService::class.java))
        return true
    }

    fun stopVpn(context: Context) {
        context.stopService(Intent(context, ShieldVpnService::class.java))
    }

    fun stopBlur(context: Context) {
        context.stopService(Intent(context, ScreenBlurService::class.java))
        BlurFrames.clear()
    }

    /** Android requires a fresh consent token for every screen-sharing session. */
    fun blurNeedsConsent(context: Context): Boolean =
        !ScreenBlurService.running && store(context).current().masterEnabled &&
            (store(context).current().blurEnabled || store(context).current().imageScanEnabled)
}
