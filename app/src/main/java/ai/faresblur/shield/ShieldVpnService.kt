package ai.faresblur.shield

import android.content.Intent
import android.net.VpnService
import android.os.ParcelFileDescriptor
import ai.faresblur.core.BlockCategory
import ai.faresblur.core.DomainRules
import ai.faresblur.core.ShieldDecider
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Local DNS filter running through Android's VpnService API.
 *
 * Only traffic to well-known public DNS resolvers is routed into the tunnel;
 * everything else keeps its normal path. UDP/53 queries are answered here:
 * blocked names get NXDOMAIN, allowed names are forwarded over a protected
 * socket to the resolver the app asked for and the reply is written back.
 *
 * Honest limits: apps that use DNS-over-HTTPS/DNS-over-TLS with their own
 * resolver, or hard-code non-listed resolvers, do not pass through this
 * filter. The accessibility layer still covers those cases on screen.
 */
private fun newTunnelBuilder(): VpnService.Builder = VpnService.Builder()

class ShieldVpnService : VpnService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val outputLock = Any()
    private val packetId = AtomicInteger(1)

    @Volatile private var stopping = false
    private var tunFd: ParcelFileDescriptor? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (running) return START_STICKY
        if (VpnService.prepare(this) != null) { // User consent is required and has not been granted.
            stopSelf()
            return START_NOT_STICKY
        }
        val builder = newTunnelBuilder()
            .setSession("Fares Blur")
            .setMtu(1500)
        DNS_SERVERS.forEach { builder.addRoute(it, 32) }
        builder.addDnsServer("1.1.1.1")
        builder.addDnsServer("8.8.8.8")
        builder.addDnsServer("9.9.9.9")

        val fd = builder.establish()
        if (fd == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        tunFd = fd
        running = true
        scope.launch { packetLoop(fd) }
        return START_STICKY
    }

    override fun onRevoke() {
        stopSelf()
    }

    override fun onDestroy() {
        stopping = true
        running = false
        runCatching { tunFd?.close() }
        tunFd = null
        scope.cancel()
        super.onDestroy()
    }

    private fun packetLoop(fd: ParcelFileDescriptor) {
        val input = FileInputStream(fd.fileDescriptor)
        val output = FileOutputStream(fd.fileDescriptor)
        val buffer = ByteArray(MAX_PACKET)
        while (!stopping) {
            val length = try {
                input.read(buffer)
            } catch (_: IOException) {
                break
            }
            if (length <= 0) continue
            handlePacket(buffer.copyOf(length), output)
        }
    }

    private fun handlePacket(packet: ByteArray, output: FileOutputStream) {
        if (packet.size < 28) return
        if (packet[0].toInt() and 0xF0 != 0x40) return // IPv4 only; IPv6 DNS is not routed here.
        val headerLength = (packet[0].toInt() and 0x0F) * 4
        if (headerLength < 20 || packet.size < headerLength + 8) return
        if (packet[9].toInt() != 17) return // UDP only.
        val sourceIp = packet.copyOfRange(12, 16)
        val destinationIp = packet.copyOfRange(16, 20)
        val sourcePort = u16(packet, headerLength)
        val destinationPort = u16(packet, headerLength + 2)
        if (destinationPort != 53) return
        val udpLength = u16(packet, headerLength + 4)
        val payloadEnd = minOf(packet.size, headerLength + udpLength)
        if (payloadEnd <= headerLength + 8) return
        val payload = packet.copyOfRange(headerLength + 8, payloadEnd)

        val question = parseQuestion(payload)
        val settings = ProtectionManager.store(applicationContext).current()
        val blocked = question != null && settings.masterEnabled && settings.dnsEnabled &&
            ShieldDecider.dns(question.name, settings.blockedDomains, settings.allowedDomains)

        if (blocked && question != null) {
            val label = DomainRules.normalize(question.name) ?: question.name.lowercase()
            ProtectionManager.store(applicationContext).recordBlock(BlockCategory.DOMAIN, label)
            val response = buildNxDomainResponse(payload, question.endExclusive)
            writeLocked(output, buildUdpPacket(destinationIp, sourceIp, destinationPort, sourcePort, response))
            return
        }

        scope.launch { forwardQuery(payload, destinationIp, sourceIp, sourcePort, output) }
    }

    private fun forwardQuery(
        payload: ByteArray,
        destinationIp: ByteArray,
        sourceIp: ByteArray,
        sourcePort: Int,
        output: FileOutputStream,
    ) {
        var socket: DatagramSocket? = null
        try {
            socket = DatagramSocket()
            if (!protect(socket)) return
            socket.soTimeout = QUERY_TIMEOUT_MS
            val packet = DatagramPacket(payload, payload.size, InetAddress.getByAddress(destinationIp), 53)
            socket.send(packet)
            val buffer = ByteArray(MAX_PACKET)
            val reply = DatagramPacket(buffer, buffer.size)
            socket.receive(reply)
            val answer = reply.data.copyOf(reply.length)
            writeLocked(output, buildUdpPacket(destinationIp, sourceIp, 53, sourcePort, answer))
        } catch (_: Exception) {
            // A lost DNS answer is surfaced by the app's own retry/resolver logic.
        } finally {
            runCatching { socket?.close() }
        }
    }

    private fun writeLocked(output: FileOutputStream, packet: ByteArray) {
        synchronized(outputLock) {
            try {
                output.write(packet)
            } catch (_: IOException) {
                stopping = true
            }
        }
    }

    // -- Packet crafting ---------------------------------------------------------------------------

    private data class Question(val name: String, val endExclusive: Int)

    private fun parseQuestion(payload: ByteArray): Question? {
        if (payload.size < 13 || u16(payload, 4) < 1) return null
        var index = 12
        val labels = mutableListOf<String>()
        while (index < payload.size) {
            val length = payload[index].toInt() and 0xFF
            if (length == 0) {
                index++
                break
            }
            if (length > 63 || index + 1 + length > payload.size) return null
            labels += payload.copyOfRange(index + 1, index + 1 + length).toString(Charsets.US_ASCII)
            index += 1 + length
        }
        val end = index + 4 // QTYPE + QCLASS
        if (labels.isEmpty() || end > payload.size) return null
        return Question(labels.joinToString("."), end)
    }

    private fun buildNxDomainResponse(query: ByteArray, questionEnd: Int): ByteArray {
        val response = query.copyOf(questionEnd)
        response[2] = 0x81.toByte() // QR + RD
        response[3] = 0x83.toByte() // RA=0, RCODE=NXDOMAIN(3)
        for (offset in 6..11) response[offset] = 0 // no answers/authorities/additionals
        return response
    }

    private fun buildUdpPacket(
        sourceIp: ByteArray,
        destinationIp: ByteArray,
        sourcePort: Int,
        destinationPort: Int,
        payload: ByteArray,
    ): ByteArray {
        val totalLength = 20 + 8 + payload.size
        val packet = ByteArray(totalLength)
        packet[0] = 0x45
        putU16(packet, 2, totalLength)
        putU16(packet, 4, packetId.getAndIncrement() and 0xFFFF)
        packet[6] = 0x40 // DF
        packet[8] = 64 // TTL
        packet[9] = 17 // UDP
        sourceIp.copyInto(packet, 12)
        destinationIp.copyInto(packet, 16)
        putU16(packet, 10, internetChecksum(packet, 0, 20))
        putU16(packet, 20, sourcePort)
        putU16(packet, 22, destinationPort)
        putU16(packet, 24, 8 + payload.size)
        payload.copyInto(packet, 28)
        var udpChecksum = udpChecksum(sourceIp, destinationIp, packet, 20, 8 + payload.size)
        if (udpChecksum == 0) udpChecksum = 0xFFFF
        putU16(packet, 26, udpChecksum)
        return packet
    }

    private fun internetChecksum(data: ByteArray, offset: Int, length: Int): Int {
        var sum = 0L
        var index = offset
        val end = offset + length
        while (index + 1 < end) {
            sum += u16(data, index).toLong()
            index += 2
        }
        if (index < end) sum += (data[index].toInt() and 0xFF).shl(8).toLong()
        while (sum shr 16 != 0L) sum = (sum and 0xFFFF) + (sum shr 16)
        return (sum.inv() and 0xFFFF).toInt()
    }

    private fun udpChecksum(
        sourceIp: ByteArray,
        destinationIp: ByteArray,
        packet: ByteArray,
        offset: Int,
        length: Int,
    ): Int {
        var sum = 0L
        sum += u16(sourceIp, 0).toLong() + u16(sourceIp, 2).toLong()
        sum += u16(destinationIp, 0).toLong() + u16(destinationIp, 2).toLong()
        sum += 17L + length.toLong()
        sum += internetChecksumPartial(packet, offset, length)
        while (sum shr 16 != 0L) sum = (sum and 0xFFFF) + (sum shr 16)
        return (sum.inv() and 0xFFFF).toInt()
    }

    /** Sums 16-bit words without inverting, for use inside [udpChecksum]. */
    private fun internetChecksumPartial(data: ByteArray, offset: Int, length: Int): Long {
        var sum = 0L
        var index = offset
        val end = offset + length
        while (index + 1 < end) {
            sum += u16(data, index).toLong()
            index += 2
        }
        if (index < end) sum += (data[index].toInt() and 0xFF).shl(8).toLong()
        return sum
    }

    private fun u16(data: ByteArray, offset: Int): Int =
        ((data[offset].toInt() and 0xFF) shl 8) or (data[offset + 1].toInt() and 0xFF)

    private fun putU16(data: ByteArray, offset: Int, value: Int) {
        data[offset] = (value shr 8).toByte()
        data[offset + 1] = value.toByte()
    }

    companion object {
        @Volatile internal var running: Boolean = false
        private const val MAX_PACKET = 32_767
        private const val QUERY_TIMEOUT_MS = 3_500

        /** Public resolvers whose traffic is routed into the tunnel; everything else bypasses it. */
        internal val DNS_SERVERS = listOf(
            "1.1.1.1", "1.0.0.1", "8.8.8.8", "8.8.4.4", "9.9.9.9", "149.112.112.112",
            "94.140.14.14", "94.140.15.15", "208.67.222.222", "208.67.220.220",
        )
    }
}
