package com.faresblur.services.vpn

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class DnsPacketTest {

    private fun buildQuery(name: String, type: Int = DnsPacket.TYPE_A, id: Int = 0x1234): ByteArray {
        val out = ByteArrayOutputStream()
        out.write((id shr 8) and 0xFF)
        out.write(id and 0xFF)
        out.write(0x01) // flags: RD
        out.write(0x00)
        out.write(0x00); out.write(0x01) // QDCOUNT
        repeat(6) { out.write(0x00) }    // AN/NS/AR counts
        name.split('.').forEach { label ->
            out.write(label.length)
            out.write(label.toByteArray(Charsets.US_ASCII))
        }
        out.write(0x00)
        out.write((type shr 8) and 0xFF); out.write(type and 0xFF)
        out.write(0x00); out.write(0x01)
        return out.toByteArray()
    }

    @Test
    fun `parses a standard A query`() {
        val query = DnsPacket.parseQuery(buildQuery("www.example.com"))
        assertNotNull(query)
        assertEquals(0x1234, query!!.transactionId)
        assertEquals("www.example.com", query.question.name)
        assertEquals(DnsPacket.TYPE_A, query.question.type)
    }

    @Test
    fun `rejects responses and malformed packets`() {
        val response = buildQuery("a.com").copyOf()
        response[2] = 0x81.toByte() // QR bit set
        assertNull(DnsPacket.parseQuery(response))
        assertNull(DnsPacket.parseQuery(ByteArray(4)))
    }

    @Test
    fun `blocked A query answers 0_0_0_0 with one answer record`() {
        val query = DnsPacket.parseQuery(buildQuery("blocked.test"))!!
        val response = DnsPacket.buildResponse(query, DnsPacket.blockedAnswer(query))

        assertEquals(0x12, response[0].toInt() and 0xFF)
        assertEquals(0x34, response[1].toInt() and 0xFF)
        assertTrue("QR bit must be set", response[2].toInt() and 0x80 != 0)
        assertEquals("ANCOUNT", 1, ((response[6].toInt() and 0xFF) shl 8) or (response[7].toInt() and 0xFF))

        val lastFour = response.takeLast(4)
        assertArrayEquals(byteArrayOf(0, 0, 0, 0), lastFour.toByteArray())
    }

    @Test
    fun `nxdomain uses rcode 3 and no answers`() {
        val query = DnsPacket.parseQuery(buildQuery("blocked.test"))!!
        val response = DnsPacket.buildResponse(query, DnsPacket.Answer.NxDomain)
        assertEquals(3, response[3].toInt() and 0x0F)
        assertEquals(0, ((response[6].toInt() and 0xFF) shl 8) or (response[7].toInt() and 0xFF))
    }

    @Test
    fun `safe search cname redirect questions an A and two records`() {
        val query = DnsPacket.parseQuery(buildQuery("www.google.com"))!!
        val redirect = DnsPacket.Answer.CnameRedirect(
            "forcesafesearch.google.com",
            DnsPacket.ipv4ToBytes("216.239.38.120"),
        )
        val response = DnsPacket.buildResponse(query, redirect)

        assertEquals(2, ((response[6].toInt() and 0xFF) shl 8) or (response[7].toInt() and 0xFF))
        val text = String(response, Charsets.ISO_8859_1)
        assertTrue(text.contains("forcesafesearch"))
        assertTrue(
            response.takeLast(4).toByteArray()
                .contentEquals(byteArrayOf(216.toByte(), 239.toByte(), 38, 120)),
        )
    }

    @Test
    fun `encodeName produces length prefixed labels`() {
        val encoded = DnsPacket.encodeName("a.bc")
        assertArrayEquals(byteArrayOf(1, 'a'.code.toByte(), 2, 'b'.code.toByte(), 'c'.code.toByte(), 0), encoded)
    }

    @Test
    fun `udp datagram round trip swaps addresses and ports`() {
        val payload = byteArrayOf(1, 2, 3, 4)
        val request = IpPacket.UdpDatagram(
            sourceAddress = byteArrayOf(10, 111, 222.toByte(), 1),
            destAddress = byteArrayOf(1, 1, 1, 1),
            sourcePort = 40000,
            destPort = 53,
            payload = payload,
        )
        val packet = IpPacket.buildUdpResponse(request, byteArrayOf(9, 9))

        val parsed = IpPacket.parseUdp(packet, packet.size)
        assertNotNull(parsed)
        assertArrayEquals(request.destAddress, parsed!!.sourceAddress)
        assertArrayEquals(request.sourceAddress, parsed.destAddress)
        assertEquals(53, parsed.sourcePort)
        assertEquals(40000, parsed.destPort)
        assertArrayEquals(byteArrayOf(9, 9), parsed.payload)
    }

    @Test
    fun `ipv4 parser rejects bad input`() {
        assertArrayEquals(byteArrayOf(0, 0, 0, 0), DnsPacket.ipv4ToBytes("1.2.3"))
        assertArrayEquals(byteArrayOf(8, 8, 4, 4), DnsPacket.ipv4ToBytes("8.8.4.4"))
    }
}
