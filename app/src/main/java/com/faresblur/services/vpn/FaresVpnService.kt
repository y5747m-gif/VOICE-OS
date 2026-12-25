package com.faresblur.services.vpn

import android.app.Notification
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.Build
import androidx.core.content.ContextCompat
import android.os.ParcelFileDescriptor
import android.util.Log
import com.faresblur.FaresBlurApp
import com.faresblur.R
import com.faresblur.core.di.ServiceContainer
import com.faresblur.core.model.ContentCategory
import com.faresblur.core.model.ProtectionModule
import com.faresblur.core.notifications.NotificationHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * FARES SAFE WEB — local DNS filtering service.
 *
 * ## What the tunnel actually does
 * The VPN routes **only** the two upstream resolver addresses (/32 routes). Application
 * DNS therefore arrives on the tun device, while all other traffic keeps using the normal
 * network path untouched. Every DNS question is answered locally when the domain is
 * blocked (0.0.0.0 / NXDOMAIN) or needs SafeSearch (CNAME redirect), and is otherwise
 * relayed to the upstream resolver over a *protected* socket.
 *
 * ## Honest limits (also shown in the UI)
 * * Traffic content is never inspected, proxied or logged.
 * * Encrypted DNS (Private DNS / DoH) bypasses this filter unless the resolver endpoints
 *   are themselves blocked — the DoH hosts in [com.faresblur.security.BlocklistRepository]
 *   cover the common ones.
 * * IPv6 DNS is not intercepted. Devices preferring IPv6 resolvers may leak DNS; the UI
 *   warns about Private DNS.
 * * A DNS block cannot show a web page: blocked names simply fail to resolve.
 */
class FaresVpnService : VpnService() {

    private var tun: ParcelFileDescriptor? = null
    private var tunnelThread: Thread? = null
    private lateinit var container: ServiceContainer
    private lateinit var notifications: NotificationHelper
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val relayPool = Executors.newFixedThreadPool(RELAY_THREADS)

    @Volatile private var running = false
    @Volatile private var lastEventAt = 0L
    private val recentDomains = ConcurrentHashMap<String, Long>()

    private val dnsFilter by lazy {
        DnsFilter(
            blocklistProvider = { container.blocklistRepository.current() },
            customDomainsProvider = { container.settings.value.customBlockedDomains.toSet() },
            safeSearchEnabled = {
                container.settings.value.safeSearchEnabled &&
                    container.settings.value.websiteFilteringEnabled
            },
        )
    }

    override fun onCreate() {
        super.onCreate()
        container = (application as FaresBlurApp).container
        notifications = NotificationHelper(this)
        notifications.ensureChannels()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopTunnel(reason = "user_stop")
                stopSelf()
                return START_NOT_STICKY
            }

            else -> startTunnel()
        }
        return START_STICKY
    }

    private fun startTunnel() {
        if (running) {
            reportActive()
            return
        }

        // Foreground service type "specialUse": required since API 34 for a VpnService that
        // wants to stay alive, and declared/justified in the manifest + docs/PLAY_POLICY.md.
        // It is promoted to foreground *before* any early return, because the service may
        // have been started with startForegroundService().
        runCatching { startForeground(FGS_ID, buildNotification()) }

        val settings = container.settings.value
        if (!settings.websiteFilteringEnabled) {
            Log.i(TAG, "website filtering disabled, not starting tunnel")
            runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
            stopSelf()
            return
        }

        scope.launch {
            container.blocklistRepository.ensureLoaded()
            container.blocklistRepository.applyCustomDomains(settings.customBlockedDomains)
        }

        val descriptor = runCatching { establish() }.getOrElse { error ->
            Log.e(TAG, "establish() failed", error)
            container.runtime.setVpnActive(false, "establish_failed")
            notifications.postFailure("DNS filter could not start (${error.javaClass.simpleName})")
            stopSelf()
            return
        }
        if (descriptor == null) {
            Log.w(TAG, "establish() returned null (VPN consent missing)")
            container.runtime.setVpnActive(false, "consent_missing")
            notifications.postFailure(getString(R.string.perm_vpn_title))
            stopSelf()
            return
        }

        tun = descriptor
        running = true
        reportActive()

        tunnelThread = Thread({ readLoop(descriptor) }, "fares-dns-tunnel").apply {
            priority = Thread.NORM_PRIORITY - 1
            start()
        }
    }

    private fun establish(): ParcelFileDescriptor? {
        val builder = Builder()
            .setSession("FARES BLUR DNS filter")
            .setMtu(TUN_MTU)
            .addAddress(TUN_ADDRESS, 32)
            .addDnsServer(UPSTREAM_PRIMARY)
            .addDnsServer(UPSTREAM_SECONDARY)
            // Only resolver traffic enters the tunnel; everything else stays on the real path.
            .addRoute(UPSTREAM_PRIMARY, 32)
            .addRoute(UPSTREAM_SECONDARY, 32)
            .setBlocking(false)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            builder.setMetered(false)
        }
        // Do not capture our own (identical) app traffic.
        runCatching { builder.addDisallowedApplication(packageName) }
            .onFailure { Log.w(TAG, "could not exclude own package from tunnel", it) }

        return builder.establish()
    }

    private fun readLoop(descriptor: ParcelFileDescriptor) {
        val input = FileInputStream(descriptor.fileDescriptor)
        val output = FileOutputStream(descriptor.fileDescriptor)
        val buffer = ByteArray(MAX_PACKET)

        try {
            while (running) {
                val read = try {
                    input.read(buffer)
                } catch (error: Throwable) {
                    if (running) Log.w(TAG, "tun read failed", error)
                    break
                }
                if (read <= 0) continue

                val datagram = IpPacket.parseUdp(buffer, read) ?: continue
                if (datagram.destPort != DNS_PORT) continue
                val payload = datagram.payload

                relayPool.execute {
                    val response = runCatching { handleQuery(payload) }
                        .getOrElse { error ->
                            Log.w(TAG, "query handling failed", error)
                            null
                        } ?: return@execute

                    synchronized(output) {
                        runCatching { output.write(IpPacket.buildUdpResponse(datagram, response)) }
                            .onFailure { if (running) Log.w(TAG, "tun write failed", it) }
                    }
                }
            }
        } finally {
            runCatching { input.close() }
            runCatching { output.close() }
        }
    }

    private fun handleQuery(payload: ByteArray): ByteArray? {
        val query = DnsPacket.parseQuery(payload) ?: return forwardUpstream(payload)
        val domain = query.question.name

        return when (val verdict = dnsFilter.evaluate(domain)) {
            is FilterVerdict.Blocked -> {
                Log.i(TAG, "blocked ${verdict.matchedEntry} (${verdict.category})")
                recordBlock(domain, verdict)
                DnsPacket.buildResponse(query, DnsPacket.blockedAnswer(query))
            }

            is FilterVerdict.SafeSearch -> {
                DnsPacket.buildResponse(
                    query,
                    DnsPacket.Answer.CnameRedirect(verdict.target, verdict.ipv4),
                )
            }

            FilterVerdict.Allowed -> forwardUpstream(payload)
        }
    }

    /** Relays to the upstream resolver through a protected socket (never back into the tun). */
    private fun forwardUpstream(payload: ByteArray): ByteArray? {
        for (upstream in listOf(UPSTREAM_PRIMARY, UPSTREAM_SECONDARY)) {
            val socket = DatagramSocket()
            try {
                if (!protect(socket)) {
                    // Without protect() the relay socket would route back into our own tunnel.
                    Log.w(TAG, "protect() failed, refusing to relay")
                    continue
                }
                socket.soTimeout = RELAY_TIMEOUT_MS
                val address = InetAddress.getByName(upstream)
                socket.send(DatagramPacket(payload, payload.size, address, DNS_PORT))
                val responseBuffer = ByteArray(MAX_DNS_RESPONSE)
                val response = DatagramPacket(responseBuffer, responseBuffer.size)
                socket.receive(response)
                return responseBuffer.copyOf(response.length)
            } catch (error: Throwable) {
                Log.w(TAG, "upstream $upstream failed: ${error.javaClass.simpleName}")
            } finally {
                runCatching { socket.close() }
            }
        }
        return null
    }

    private fun recordBlock(domain: String, verdict: FilterVerdict.Blocked) {
        val now = System.currentTimeMillis()
        val previous = recentDomains.put(verdict.matchedEntry, now)
        if (previous != null && now - previous < EVENT_DEDUPE_MS) return

        scope.launch {
            container.eventRepository.record(
                module = ProtectionModule.WEBSITE_FILTERING,
                category = ContentCategory.SEXUAL_CONTENT,
                confidencePercent = 100,
                subject = verdict.matchedEntry,
                action = "dns_blocked",
            )
        }

        val settings = container.settings.value
        if (settings.notifyOnEvents && now - lastEventAt > NOTIFICATION_THROTTLE_MS) {
            lastEventAt = now
            notifications.postEvent(
                getString(R.string.notif_event_title),
                getString(R.string.history_web) + ": " + verdict.matchedEntry,
            )
        }
    }

    private fun reportActive() {
        // Only the website-filtering layer is ours. Search protection is owned by the
        // accessibility service; reporting it from here would be a fabricated status.
        container.runtime.setVpnActive(true)
    }

    private fun stopTunnel(reason: String) {
        running = false
        tunnelThread?.interrupt()
        tunnelThread = null
        runCatching { tun?.close() }
        tun = null
        container.runtime.setVpnActive(false, reason)
        notifications.cancelServiceNotification()
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        Log.i(TAG, "tunnel stopped: $reason")
    }

    override fun onRevoke() {
        Log.w(TAG, "VPN permission revoked by system or another VPN")
        val settings = container.settings.value
        stopTunnel(reason = "revoked")
        if (settings.notifyOnFailure) {
            notifications.postFailure(getString(R.string.web_vpn_inactive))
        }
        stopSelf()
        super.onRevoke()
    }

    override fun onDestroy() {
        running = false
        tunnelThread?.interrupt()
        runCatching { tun?.close() }
        tun = null
        relayPool.shutdownNow()
        scope.cancel()
        container.runtime.setVpnActive(false, "destroyed")
        super.onDestroy()
    }

    private fun buildNotification(): Notification {
        val text = getString(R.string.web_vpn_active) + " • " +
            getString(R.string.web_blocklist_size, container.blocklistRepository.current().size)
        val builder = Notification.Builder(this, NotificationHelper.CHANNEL_SERVICE)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.notif_service_title))
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
        // API 31+: start the FGS without the system's 10 s deferred behaviour.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        }
        return builder.build()
    }

    companion object {
        private const val TAG = "FaresVpnService"
        const val ACTION_START = "com.faresblur.vpn.action.START"
        const val ACTION_STOP = "com.faresblur.vpn.action.STOP"
        const val FGS_ID = 4201

        private const val TUN_ADDRESS = "10.111.222.1"
        private const val TUN_MTU = 1500
        private const val DNS_PORT = 53
        private const val MAX_PACKET = 32_767
        private const val MAX_DNS_RESPONSE = 4_096
        private const val RELAY_TIMEOUT_MS = 3_000
        private const val RELAY_THREADS = 4
        private const val EVENT_DEDUPE_MS = 60_000L
        private const val NOTIFICATION_THROTTLE_MS = 30_000L

        // Public resolvers. Users can override the concept only by editing this build;
        // the socket is always protected so the query never loops through our own tun.
        private const val UPSTREAM_PRIMARY = "1.1.1.1"
        private const val UPSTREAM_SECONDARY = "1.0.0.1"

        /** Starts (or restarts) the filter. The service promotes itself to foreground. */
        fun start(context: Context) {
            val intent = Intent(context, FaresVpnService::class.java).setAction(ACTION_START)
            runCatching { ContextCompat.startForegroundService(context, intent) }
                .onFailure { error ->
                    Log.w(TAG, "startForegroundService failed, falling back to startService", error)
                    runCatching { context.startService(intent) }
                }
        }

        fun stop(context: Context) {
            val intent = Intent(context, FaresVpnService::class.java).setAction(ACTION_STOP)
            runCatching { context.startService(intent) }
                .onFailure { Log.w(TAG, "could not send stop action", it) }
        }

        /** Intent used by the UI to send the user to the stop action. */
        fun stopIntent(context: Context): Intent =
            Intent(context, FaresVpnService::class.java).setAction(ACTION_STOP)

        /** Returns the system consent intent, or null when the app already holds consent. */
        fun consentIntent(context: Context): Intent? = prepare(context)
    }
}
