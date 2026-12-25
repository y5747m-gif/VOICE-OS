package com.faresblur.services.vpn

import java.io.ByteArrayOutputStream
import java.util.Locale

/**
 * Minimal DNS wire-format codec — only what a DNS filter needs:
 * parse a standard query, build a standard response.
 *
 * Pure Kotlin, no Android types, fully unit-tested (DnsPacketTest).
 */
object DnsPacket {

    const val TYPE_A = 1
    const val TYPE_CNAME = 5
    const val TYPE_AAAA = 28

    private const val HEADER_SIZE = 12

    data class Question(val name: String, val type: Int, val qClass: Int)

    data class Query(
        val transactionId: Int,
        val flags: Int,
        val question: Question,
        val questionEndOffset: Int,
        val raw: ByteArray,
    )

    /** What to answer for a filtered name. */
    sealed interface Answer {
        /** Standard "does not exist" answer (rcode 3). */
        data object NxDomain : Answer

        /** Empty NOERROR answer: name exists but has no records of the asked type. */
        data object Empty : Answer

        /** Redirect an A query to a fixed IPv4 address (used for SafeSearch). */
        data class Address(val ipv4: ByteArray) : Answer

        /**
         * Canonical-name redirect (SafeSearch): `name CNAME target` plus an A record so
         * clients that ignore the CNAME still end up at the restricted frontend.
         */
        data class CnameRedirect(val target: String, val ipv4: ByteArray) : Answer
    }

    fun parseQuery(packet: ByteArray, length: Int = packet.size): Query? {
        if (length < HEADER_SIZE) return null
        val transactionId = ((packet[0].toInt() and 0xFF) shl 8) or (packet[1].toInt() and 0xFF)
        val flags = ((packet[2].toInt() and 0xFF) shl 8) or (packet[3].toInt() and 0xFF)
        if (flags and 0x8000 != 0) return null // already a response
        val questionCount = ((packet[4].toInt() and 0xFF) shl 8) or (packet[5].toInt() and 0xFF)
        if (questionCount < 1) return null

        var offset = HEADER_SIZE
        val labels = ArrayList<String>(4)
        while (offset < length) {
            val labelLength = packet[offset].toInt() and 0xFF
            offset++
            if (labelLength == 0) break
            if (labelLength and 0xC0 != 0) return null // compression pointer: not valid in questions
            if (offset + labelLength > length) return null
            labels += String(packet, offset, labelLength, Charsets.US_ASCII)
            offset += labelLength
        }
        if (labels.isEmpty() || offset + 4 > length) return null

        val type = ((packet[offset].toInt() and 0xFF) shl 8) or (packet[offset + 1].toInt() and 0xFF)
        val qClass = ((packet[offset + 2].toInt() and 0xFF) shl 8) or (packet[offset + 3].toInt() and 0xFF)
        val questionEnd = offset + 4

        return Query(
            transactionId = transactionId,
            flags = flags,
            question = Question(
                name = labels.joinToString(".").lowercase(Locale.ROOT),
                type = type,
                qClass = qClass,
            ),
            questionEndOffset = questionEnd,
            raw = packet.copyOf(length),
        )
    }

    fun buildResponse(query: Query, answer: Answer, ttlSeconds: Int = 60): ByteArray {
        val out = ByteArrayOutputStream(512)

        val rcode = if (answer is Answer.NxDomain) 3 else 0
        val recursionDesired = query.flags and 0x0100
        val responseFlags = 0x8000 or recursionDesired or 0x0080 or rcode

        writeShort(out, query.transactionId)
        writeShort(out, responseFlags)
        writeShort(out, 1) // QDCOUNT
        val answerCount = when (answer) {
            is Answer.Address -> if (query.question.type == TYPE_A) 1 else 0
            is Answer.CnameRedirect -> if (query.question.type == TYPE_A) 2 else 0
            Answer.Empty, Answer.NxDomain -> 0
        }
        writeShort(out, answerCount)
        writeShort(out, 0)
        writeShort(out, 0)

        // Echo the question section verbatim.
        out.write(query.raw, HEADER_SIZE, query.questionEndOffset - HEADER_SIZE)

        if (answer is Answer.Address && query.question.type == TYPE_A) {
            writeARecord(out, namePointer = true, name = null, ipv4 = answer.ipv4, ttlSeconds = ttlSeconds)
        }

        if (answer is Answer.CnameRedirect && query.question.type == TYPE_A) {
            val targetLabels = encodeName(answer.target)
            out.write(0xC0); out.write(0x0C) // owner: the question name
            writeShort(out, TYPE_CNAME)
            writeShort(out, 1)
            writeInt(out, ttlSeconds)
            writeShort(out, targetLabels.size)
            out.write(targetLabels, 0, targetLabels.size)
            writeARecord(out, namePointer = false, name = targetLabels, ipv4 = answer.ipv4, ttlSeconds = ttlSeconds)
        }

        return out.toByteArray()
    }

    private fun writeARecord(
        out: ByteArrayOutputStream,
        namePointer: Boolean,
        name: ByteArray?,
        ipv4: ByteArray,
        ttlSeconds: Int,
    ) {
        if (namePointer) {
            out.write(0xC0); out.write(0x0C)
        } else if (name != null) {
            out.write(name, 0, name.size)
        }
        writeShort(out, TYPE_A)
        writeShort(out, 1) // class IN
        writeInt(out, ttlSeconds)
        writeShort(out, 4)
        out.write(ipv4, 0, 4)
    }

    /** Encodes a dotted name into DNS label format (terminated by a zero length label). */
    fun encodeName(name: String): ByteArray {
        val out = ByteArrayOutputStream(name.length + 2)
        for (label in name.trimEnd('.').split('.')) {
            if (label.isEmpty()) continue
            val bytes = label.toByteArray(Charsets.US_ASCII)
            if (bytes.size > 63) continue
            out.write(bytes.size)
            out.write(bytes, 0, bytes.size)
        }
        out.write(0)
        return out.toByteArray()
    }

    /** Convenience: A/AAAA-aware blocked answer. */
    fun blockedAnswer(query: Query): Answer = when (query.question.type) {
        TYPE_A -> Answer.Address(byteArrayOf(0, 0, 0, 0))
        TYPE_AAAA -> Answer.NxDomain
        else -> Answer.NxDomain
    }

    fun ipv4ToBytes(ip: String, fallback: ByteArray = byteArrayOf(0, 0, 0, 0)): ByteArray {
        val parts = ip.split('.')
        if (parts.size != 4) return fallback
        val bytes = ByteArray(4)
        for (i in 0..3) {
            val value = parts[i].toIntOrNull() ?: return fallback
            if (value !in 0..255) return fallback
            bytes[i] = value.toByte()
        }
        return bytes
    }

    private fun writeShort(out: ByteArrayOutputStream, value: Int) {
        out.write((value shr 8) and 0xFF)
        out.write(value and 0xFF)
    }

    private fun writeInt(out: ByteArrayOutputStream, value: Int) {
        out.write((value ushr 24) and 0xFF)
        out.write((value ushr 16) and 0xFF)
        out.write((value ushr 8) and 0xFF)
        out.write(value and 0xFF)
    }
}
