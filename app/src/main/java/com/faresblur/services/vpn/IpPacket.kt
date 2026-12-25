package com.faresblur.services.vpn

/**
 * Just enough IPv4/UDP handling to answer a DNS query that arrived on the tun device.
 *
 * We only ever inspect UDP; every other packet is dropped by the reader loop, because the
 * tunnel routes nothing except the DNS resolver addresses (see FaresVpnService).
 */
object IpPacket {

    private const val PROTOCOL_UDP = 17
    private const val IPV4_HEADER_MIN = 20

    data class UdpDatagram(
        val sourceAddress: ByteArray,
        val destAddress: ByteArray,
        val sourcePort: Int,
        val destPort: Int,
        val payload: ByteArray,
    )

    fun parseUdp(packet: ByteArray, length: Int): UdpDatagram? {
        if (length < IPV4_HEADER_MIN + 8) return null
        val version = (packet[0].toInt() and 0xF0) shr 4
        if (version != 4) return null
        val headerLength = (packet[0].toInt() and 0x0F) * 4
        if (headerLength < IPV4_HEADER_MIN || length < headerLength + 8) return null
        val protocol = packet[9].toInt() and 0xFF
        if (protocol != PROTOCOL_UDP) return null

        val totalLength = ((packet[2].toInt() and 0xFF) shl 8) or (packet[3].toInt() and 0xFF)
        val effectiveLength = if (totalLength in (headerLength + 8)..length) totalLength else length

        val sourcePort = ((packet[headerLength].toInt() and 0xFF) shl 8) or
            (packet[headerLength + 1].toInt() and 0xFF)
        val destPort = ((packet[headerLength + 2].toInt() and 0xFF) shl 8) or
            (packet[headerLength + 3].toInt() and 0xFF)
        val udpLength = ((packet[headerLength + 4].toInt() and 0xFF) shl 8) or
            (packet[headerLength + 5].toInt() and 0xFF)

        val payloadOffset = headerLength + 8
        val payloadLength = minOf(udpLength - 8, effectiveLength - payloadOffset)
        if (payloadLength <= 0) return null

        return UdpDatagram(
            sourceAddress = packet.copyOfRange(12, 16),
            destAddress = packet.copyOfRange(16, 20),
            sourcePort = sourcePort,
            destPort = destPort,
            payload = packet.copyOfRange(payloadOffset, payloadOffset + payloadLength),
        )
    }

    /** Builds the IP+UDP packet that carries [payload] back to the original sender. */
    fun buildUdpResponse(request: UdpDatagram, payload: ByteArray): ByteArray {
        val udpLength = 8 + payload.size
        val totalLength = IPV4_HEADER_MIN + udpLength
        val packet = ByteArray(totalLength)

        packet[0] = 0x45                       // IPv4, 5 words
        packet[1] = 0
        packet[2] = ((totalLength shr 8) and 0xFF).toByte()
        packet[3] = (totalLength and 0xFF).toByte()
        packet[4] = 0                          // id
        packet[5] = 0
        packet[6] = 0x40                       // don't fragment
        packet[7] = 0
        packet[8] = 64                         // ttl
        packet[9] = PROTOCOL_UDP.toByte()
        packet[10] = 0
        packet[11] = 0
        System.arraycopy(request.destAddress, 0, packet, 12, 4) // swap src/dst
        System.arraycopy(request.sourceAddress, 0, packet, 16, 4)

        val headerChecksum = checksum(packet, 0, IPV4_HEADER_MIN)
        packet[10] = ((headerChecksum shr 8) and 0xFF).toByte()
        packet[11] = (headerChecksum and 0xFF).toByte()

        val udpOffset = IPV4_HEADER_MIN
        packet[udpOffset] = ((request.destPort shr 8) and 0xFF).toByte()     // swap ports
        packet[udpOffset + 1] = (request.destPort and 0xFF).toByte()
        packet[udpOffset + 2] = ((request.sourcePort shr 8) and 0xFF).toByte()
        packet[udpOffset + 3] = (request.sourcePort and 0xFF).toByte()
        packet[udpOffset + 4] = ((udpLength shr 8) and 0xFF).toByte()
        packet[udpOffset + 5] = (udpLength and 0xFF).toByte()
        packet[udpOffset + 6] = 0
        packet[udpOffset + 7] = 0 // checksum omitted: legal for IPv4/UDP
        System.arraycopy(payload, 0, packet, udpOffset + 8, payload.size)

        return packet
    }

    /** Internet checksum (RFC 1071). */
    fun checksum(data: ByteArray, offset: Int, length: Int): Int {
        var sum = 0L
        var index = offset
        val end = offset + length
        while (index + 1 < end) {
            sum += (((data[index].toInt() and 0xFF) shl 8) or (data[index + 1].toInt() and 0xFF)).toLong()
            index += 2
        }
        if (index < end) sum += ((data[index].toInt() and 0xFF) shl 8).toLong()
        while (sum shr 16 != 0L) sum = (sum and 0xFFFF) + (sum shr 16)
        return (sum.inv() and 0xFFFF).toInt()
    }
}
