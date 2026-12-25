package ai.voiceos

import android.app.Activity
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import ai.voiceos.ai.Phase
import ai.voiceos.ai.SessionViewModel
import ai.voiceos.core.DeviceAction
import ai.voiceos.permissions.MicrophonePermission
import ai.voiceos.shield.ProtectionManager
import ai.voiceos.shield.ScreenScanService
import ai.voiceos.shield.ShieldVpnService
import ai.voiceos.site.SiteViewModel
import ai.voiceos.ui.FaresBlurRoot

class MainActivity : ComponentActivity() {
    private val model by viewModels<SessionViewModel> { SessionViewModel.Factory(application as FaresBlurApplication) }
    private val site by viewModels<SiteViewModel>()
    private var resumed = false
    private var permissionForVoice: Boolean? = null
    private var listenOnResume = false
    private var pendingDeepLink: DeviceAction? = null
    private val vpnLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            ProtectionManager.store(this).update { it.copy(masterEnabled = true) }
            ProtectionManager.startVpn(this)
        }
    }
    private val screenCaptureLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            ProtectionManager.store(this).update { it.copy(masterEnabled = true, imageScanEnabled = true) }
            startForegroundService(ScreenScanService.startIntent(this, result.resultCode, data))
        }
    }
    private val microphoneLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val start = permissionForVoice == true
        permissionForVoice = null
        model.refreshPermission()
        if (start) {
            if (!granted) model.permissionDenied()
            else if (resumed) model.startVoice()
            else listenOnResume = true
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(false)
        consumeDeepLink(intent)
        setContent {
            FaresBlurRoot(
                activity = this,
                model = model,
                site = site,
                onMic = ::onMic,
                onRequestPermission = { requestMicrophone(start = false) },
                onOpenAppSettings = { MicrophonePermission.openAppSettings(this) },
                onRequestVpn = ::onRequestVpn,
                onRequestScreenCapture = ::onRequestScreenCapture,
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeDeepLink(intent)
    }

    /** The web edition sends faresblur://open?action=<catalogue key> (legacy voiceos:// too); only catalogue keys run. */
    private fun consumeDeepLink(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme?.lowercase() !in setOf("faresblur", "voiceos") || data.host?.equals("open", ignoreCase = true) != true) return
        pendingDeepLink = DeviceAction.fromKey(data.getQueryParameter("action") ?: "")
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        model.enterForeground(this)
        val action = pendingDeepLink
        if (action != null && model.runDeepLink(action)) pendingDeepLink = null
        if (listenOnResume) {
            listenOnResume = false
            model.startVoice()
        }
    }

    override fun onPause() {
        resumed = false
        model.leaveForeground(this)
        super.onPause()
    }

    /** VPN consent is asked through the system dialog; a granted VPN starts immediately. */
    private fun onRequestVpn() {
        val intent = ShieldVpnService.prepare(this)
        if (intent == null) {
            ProtectionManager.store(this).update { it.copy(masterEnabled = true) }
            ProtectionManager.startVpn(this)
        } else {
            vpnLauncher.launch(intent)
        }
    }

    /** Screen sharing always needs a fresh Android consent; the token is used once by the scan service. */
    private fun onRequestScreenCapture() {
        val manager = getSystemService(MediaProjectionManager::class.java) ?: return
        screenCaptureLauncher.launch(manager.createScreenCaptureIntent())
    }

    private fun onMic() {
        if (!resumed || permissionForVoice != null) return
        if (model.session.value.phase == Phase.LISTENING) { model.finishSpeech(); return }
        if (model.session.value.busy) return
        if (MicrophonePermission.granted(this) || model.voiceAvailability.value != null) model.startVoice()
        else requestMicrophone(start = true)
    }

    private fun requestMicrophone(start: Boolean) {
        if (!resumed || permissionForVoice != null) return
        if (MicrophonePermission.granted(this)) {
            model.refreshPermission()
            if (start) model.startVoice()
            return
        }
        permissionForVoice = start
        microphoneLauncher.launch(MicrophonePermission.NAME)
    }
}
