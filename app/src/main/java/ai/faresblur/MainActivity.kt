package ai.faresblur

import android.app.Activity
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import ai.faresblur.shield.ProtectionManager
import ai.faresblur.shield.ScreenBlurService
import ai.faresblur.shield.ShieldVpnService
import ai.faresblur.ui.FaresBlurRoot

/**
 * Single activity for the Fares Blur guard: shield status, blur settings and
 * the Android consent dialogs for the local layers. It runs no assistant, no
 * speech recognition and no text-to-speech.
 */
class MainActivity : ComponentActivity() {

    private val vpnLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            ProtectionManager.store(this).update { it.copy(masterEnabled = true) }
            ProtectionManager.startVpn(this)
        }
    }

    private val captureLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            ProtectionManager.store(this).update { it.copy(masterEnabled = true, blurEnabled = true) }
            startForegroundService(ScreenBlurService.startIntent(this, result.resultCode, data))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(false)
        setContent {
            FaresBlurRoot(
                activity = this,
                onRequestVpn = ::requestVpnConsent,
                onRequestScreenCapture = ::requestScreenCapture,
            )
        }
    }

    /** VPN consent is asked through the system dialog; a granted VPN starts immediately. */
    private fun requestVpnConsent() {
        val intent = ShieldVpnService.prepare(this)
        if (intent == null) {
            ProtectionManager.store(this).update { it.copy(masterEnabled = true) }
            ProtectionManager.startVpn(this)
        } else {
            vpnLauncher.launch(intent)
        }
    }

    /** Screen sharing always needs a fresh Android consent; the token is used once by the blur guard. */
    private fun requestScreenCapture() {
        val manager = getSystemService(MediaProjectionManager::class.java) ?: return
        captureLauncher.launch(manager.createScreenCaptureIntent())
    }
}
