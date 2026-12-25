package ai.faresblur.shield

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Restarts the local DNS layer after a reboot when protection was left on.
 * The accessibility layer is restarted by Android itself; screen-image
 * scanning is intentionally not auto-restarted because Android requires a
 * fresh MediaProjection consent after every boot.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_BOOT_COMPLETED) return
        val settings = ProtectionManager.store(context).current()
        if (!settings.masterEnabled || !settings.dnsEnabled) return
        if (ProtectionManager.vpnConsentGranted(context)) ProtectionManager.startVpn(context)
    }
}
