package com.example.audio

import kotlin.math.roundToInt

/**
 * Portable custom equalizer tune representation encoded into / decoded from
 * shareable `HMQ1-...` codes.
 */
data class SharedEqTune(
    val name: String,
    val bandsDb: List<Float>,
    val bassDb: Float,
    val trebleDb: Float,
    val preampDb: Float
)

sealed class EqCodeDecodeResult {
    data class Success(val tune: SharedEqTune) : EqCodeDecodeResult()
    data class Error(val message: String) : EqCodeDecodeResult()
}

/**
 * Compact, URL- and chat-safe binary codec for sharing custom Harmonic EQ tunes.
 *
 * Wire format (version 1):
 * - Byte 0: version (1)
 * - Bytes 1..10: 10-band EQ gains in 0.5 dB steps (signed byte, -30..+30 => -15..+15 dB)
 * - Byte 11: bass gain in 0.5 dB steps (-24..+24 => -12..+12 dB)
 * - Byte 12: treble gain in 0.5 dB steps (-24..+24 => -12..+12 dB)
 * - Byte 13: preamp gain in 0.5 dB steps (-12..+12 => -6..+6 dB)
 * - Byte 14: UTF-8 tune name byte length (0..40)
 * - Bytes 15..(15 + nameLen - 1): UTF-8 tune name
 * - Last byte: CRC-8 checksum (poly 0x07, init 0x5A) over all preceding bytes
 *
 * Uses pure-Kotlin Base64URL (RFC 4648 §5, no padding) for full API 24+ and JVM compatibility.
 */
object EqShareCodeCodec {

    const val PREFIX = "HMQ1-"
    private const val VERSION: Byte = 1
    private const val BAND_COUNT = 10
    private const val HEADER_SIZE = 15 // version(1) + bands(10) + bass(1) + treble(1) + preamp(1) + nameLen(1)
    private const val MAX_NAME_BYTES = 40
    private const val CHECKSUM_SIZE = 1

    private val CODE_TOKEN_REGEX = Regex("[Hh][Mm][Qq]1-([A-Za-z0-9_-]{18,120})")

    private const val BASE64_URL_ALPHABET =
        "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"

    private val BASE64_URL_DECODE_TABLE = IntArray(128) { -1 }.apply {
        BASE64_URL_ALPHABET.forEachIndexed { index, ch ->
            this[ch.code] = index
        }
    }

    fun encode(tune: SharedEqTune): String {
        val normalizedBands = List(BAND_COUNT) { idx ->
            tune.bandsDb.getOrElse(idx) { 0f }.coerceIn(-15f, 15f)
        }
        val nameBytes = truncateUtf8(tune.name.trim().ifBlank { "Shared Tune" }, MAX_NAME_BYTES)
        val payload = ByteArray(HEADER_SIZE + nameBytes.size + CHECKSUM_SIZE)

        payload[0] = VERSION
        for (i in 0 until BAND_COUNT) {
            payload[1 + i] = encodeHalfDb(normalizedBands[i], -15f, 15f)
        }
        payload[11] = encodeHalfDb(tune.bassDb, -12f, 12f)
        payload[12] = encodeHalfDb(tune.trebleDb, -12f, 12f)
        payload[13] = encodeHalfDb(tune.preampDb, -6f, 6f)
        payload[14] = nameBytes.size.toByte()
        if (nameBytes.isNotEmpty()) {
            nameBytes.copyInto(payload, destinationOffset = HEADER_SIZE)
        }
        payload[payload.lastIndex] = crc8(payload, payload.size - 1)

        return PREFIX + base64UrlEncode(payload)
    }

    fun decode(rawInput: String): EqCodeDecodeResult {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            return EqCodeDecodeResult.Error("Paste a Harmonic tune code starting with HMQ1-.")
        }

        // First try extracting a token from a larger message (e.g. "Try my EQ: HMQ1-...")
        val directMatch = CODE_TOKEN_REGEX.find(trimmed)
        val encodedBody = when {
            directMatch != null -> directMatch.groupValues[1]
            else -> {
                // Also support a bare code that was split across lines/spaces when copied
                val collapsed = trimmed.replace(Regex("\\s+"), "")
                val collapsedMatch = CODE_TOKEN_REGEX.matchEntire(collapsed)
                collapsedMatch?.groupValues?.get(1)
            }
        } ?: return EqCodeDecodeResult.Error("Invalid code format. Harmonic codes start with HMQ1-.")

        val bytes = base64UrlDecode(encodedBody)
            ?: return EqCodeDecodeResult.Error("Tune code contains invalid characters.")

        if (bytes.size < HEADER_SIZE + CHECKSUM_SIZE) {
            return EqCodeDecodeResult.Error("Tune code is incomplete.")
        }

        val version = bytes[0]
        if (version != VERSION) {
            return EqCodeDecodeResult.Error("Unsupported tune code version (v${version.toInt() and 0xFF}).")
        }

        val expectedChecksum = crc8(bytes, bytes.size - 1)
        val actualChecksum = bytes[bytes.lastIndex]
        if (expectedChecksum != actualChecksum) {
            return EqCodeDecodeResult.Error("Tune code checksum mismatch. Check for missing characters.")
        }

        val nameLen = bytes[14].toInt() and 0xFF
        val expectedSize = HEADER_SIZE + nameLen + CHECKSUM_SIZE
        if (nameLen > MAX_NAME_BYTES || bytes.size != expectedSize) {
            return EqCodeDecodeResult.Error("Tune code structure is corrupted.")
        }

        val bands = ArrayList<Float>(BAND_COUNT)
        for (i in 0 until BAND_COUNT) {
            val raw = bytes[1 + i].toInt()
            if (raw < -30 || raw > 30) {
                return EqCodeDecodeResult.Error("EQ band gain is out of valid range.")
            }
            bands.add(raw * 0.5f)
        }

        val bassRaw = bytes[11].toInt()
        val trebleRaw = bytes[12].toInt()
        val preampRaw = bytes[13].toInt()
        if (bassRaw !in -24..24 || trebleRaw !in -24..24 || preampRaw !in -12..12) {
            return EqCodeDecodeResult.Error("Tone control value is out of valid range.")
        }

        val decodedName = if (nameLen == 0) {
            "Shared Tune"
        } else {
            bytes.copyOfRange(HEADER_SIZE, HEADER_SIZE + nameLen)
                .decodeToString()
                .trim()
                .ifBlank { "Shared Tune" }
        }

        return EqCodeDecodeResult.Success(
            SharedEqTune(
                name = decodedName,
                bandsDb = bands,
                bassDb = bassRaw * 0.5f,
                trebleDb = trebleRaw * 0.5f,
                preampDb = preampRaw * 0.5f
            )
        )
    }

    private fun encodeHalfDb(valueDb: Float, minDb: Float, maxDb: Float): Byte {
        return (valueDb.coerceIn(minDb, maxDb) * 2f).roundToInt().toByte()
    }

    private fun truncateUtf8(text: String, maxBytes: Int): ByteArray {
        val full = text.encodeToByteArray()
        if (full.size <= maxBytes) return full
        var end = maxBytes
        // Back up if landing on a UTF-8 continuation byte (10xxxxxx)
        while (end > 0 && (full[end].toInt() and 0xC0) == 0x80) {
            end--
        }
        return full.copyOf(end)
    }

    private fun crc8(data: ByteArray, length: Int): Byte {
        var crc = 0x5A
        for (i in 0 until length) {
            crc = crc xor (data[i].toInt() and 0xFF)
            repeat(8) {
                crc = if ((crc and 0x80) != 0) {
                    ((crc shl 1) xor 0x07) and 0xFF
                } else {
                    (crc shl 1) and 0xFF
                }
            }
        }
        return crc.toByte()
    }

    private fun base64UrlEncode(input: ByteArray): String {
        if (input.isEmpty()) return ""
        val out = StringBuilder((input.size * 4 + 2) / 3)
        var i = 0
        while (i < input.size) {
            val b0 = input[i].toInt() and 0xFF
            val hasB1 = i + 1 < input.size
            val hasB2 = i + 2 < input.size
            val b1 = if (hasB1) input[i + 1].toInt() and 0xFF else 0
            val b2 = if (hasB2) input[i + 2].toInt() and 0xFF else 0

            out.append(BASE64_URL_ALPHABET[b0 ushr 2])
            out.append(BASE64_URL_ALPHABET[((b0 and 0x03) shl 4) or (b1 ushr 4)])
            if (hasB1) {
                out.append(BASE64_URL_ALPHABET[((b1 and 0x0F) shl 2) or (b2 ushr 6)])
            }
            if (hasB2) {
                out.append(BASE64_URL_ALPHABET[b2 and 0x3F])
            }
            i += 3
        }
        return out.toString()
    }

    private fun base64UrlDecode(encoded: String): ByteArray? {
        if (encoded.isEmpty()) return ByteArray(0)
        val remainder = encoded.length % 4
        if (remainder == 1) return null

        val outputLen = (encoded.length / 4) * 3 + when (remainder) {
            2 -> 1
            3 -> 2
            else -> 0
        }
        val out = ByteArray(outputLen)
        var outIndex = 0
        var i = 0

        while (i < encoded.length) {
            val c0 = decodeChar(encoded[i]) ?: return null
            val c1 = decodeChar(encoded[i + 1]) ?: return null
            val hasC2 = i + 2 < encoded.length
            val hasC3 = i + 3 < encoded.length
            val c2 = if (hasC2) decodeChar(encoded[i + 2]) ?: return null else 0
            val c3 = if (hasC3) decodeChar(encoded[i + 3]) ?: return null else 0

            out[outIndex++] = ((c0 shl 2) or (c1 ushr 4)).toByte()
            if (hasC2 && outIndex < outputLen) {
                out[outIndex++] = (((c1 and 0x0F) shl 4) or (c2 ushr 2)).toByte()
            } else if (!hasC2 && (c1 and 0x0F) != 0) {
                return null
            }
            if (hasC3 && outIndex < outputLen) {
                out[outIndex++] = (((c2 and 0x03) shl 6) or c3).toByte()
            } else if (hasC2 && !hasC3 && (c2 and 0x03) != 0) {
                return null
            }
            i += 4
        }
        return out
    }

    private fun decodeChar(ch: Char): Int? {
        val code = ch.code
        if (code < 0 || code >= BASE64_URL_DECODE_TABLE.size) return null
        val v = BASE64_URL_DECODE_TABLE[code]
        return if (v >= 0) v else null
    }
}
