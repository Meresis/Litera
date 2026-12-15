package com.litera.app.data.remote

import java.io.ByteArrayInputStream
import java.io.DataInputStream

object CoverImageValidator {

    private const val MIN_BYTE_SIZE = 3072
    private const val MIN_WIDTH_PX = 100
    private const val MIN_HEIGHT_PX = 140
    private const val MIN_PORTRAIT_RATIO = 1.0f
    private const val MAX_PORTRAIT_RATIO = 2.6f

    fun isValidHttpImage(statusCode: Int, contentType: String?, bytes: ByteArray): Boolean {
        if (statusCode != 200) return false
        val normalizedType = contentType?.substringBefore(';')?.trim()?.lowercase()
        if (normalizedType.isNullOrBlank() || !normalizedType.startsWith("image/")) return false
        return isValidImage(bytes)
    }

    fun isValidImage(bytes: ByteArray): Boolean {
        if (bytes.size <= MIN_BYTE_SIZE) return false
        val dims = parseDimensions(bytes) ?: return false
        val (width, height) = dims
        if (width < MIN_WIDTH_PX || height < MIN_HEIGHT_PX) return false
        val ratio = height.toFloat() / width.toFloat()
        return ratio in MIN_PORTRAIT_RATIO..MAX_PORTRAIT_RATIO
    }

    fun parseDimensions(bytes: ByteArray): Pair<Int, Int>? {
        if (bytes.size < 24) return null
        return parsePng(bytes) ?: parseJpeg(bytes) ?: parseWebp(bytes)
    }

    private fun parsePng(bytes: ByteArray): Pair<Int, Int>? {
        if (bytes[0] != 0x89.toByte() || bytes[1] != 0x50.toByte() ||
            bytes[2] != 0x4E.toByte() || bytes[3] != 0x47.toByte()
        ) return null
        val dis = DataInputStream(ByteArrayInputStream(bytes, 16, 8))
        val w = dis.readInt()
        val h = dis.readInt()
        return if (w > 0 && h > 0) w to h else null
    }

    private fun parseJpeg(bytes: ByteArray): Pair<Int, Int>? {
        if (bytes[0] != 0xFF.toByte() || bytes[1] != 0xD8.toByte()) return null
        var i = 2
        while (i + 9 < bytes.size) {
            if (bytes[i] != 0xFF.toByte()) {
                i++
                continue
            }
            val marker = bytes[i + 1].toInt() and 0xFF
            i += 2
            if (marker == 0xD8 || marker == 0xD9 || marker == 0x00 || marker in 0xD0..0xD7) {
                continue
            }
            if (i + 2 > bytes.size) break
            val segLen = ((bytes[i].toInt() and 0xFF) shl 8) or (bytes[i + 1].toInt() and 0xFF)
            if (segLen < 2 || i + segLen > bytes.size) break
            if (marker in listOf(0xC0, 0xC1, 0xC2, 0xC3, 0xC5, 0xC6, 0xC7, 0xC9, 0xCA, 0xCB, 0xCD, 0xCE, 0xCF)) {
                if (i + 7 <= bytes.size) {
                    val h = ((bytes[i + 3].toInt() and 0xFF) shl 8) or (bytes[i + 4].toInt() and 0xFF)
                    val w = ((bytes[i + 5].toInt() and 0xFF) shl 8) or (bytes[i + 6].toInt() and 0xFF)
                    return if (w > 0 && h > 0) w to h else null
                }
            }
            i += segLen
        }
        return null
    }

    private fun parseWebp(bytes: ByteArray): Pair<Int, Int>? {
        if (bytes.size < 30) return null
        val riff = String(bytes, 0, 4, Charsets.US_ASCII)
        val webp = String(bytes, 8, 4, Charsets.US_ASCII)
        if (riff != "RIFF" || webp != "WEBP") return null
        val chunk = String(bytes, 12, 4, Charsets.US_ASCII)
        return when (chunk) {
            "VP8X" -> {
                val w = 1 + ((bytes[24].toInt() and 0xFF) or ((bytes[25].toInt() and 0xFF) shl 8) or ((bytes[26].toInt() and 0xFF) shl 16))
                val h = 1 + ((bytes[27].toInt() and 0xFF) or ((bytes[28].toInt() and 0xFF) shl 8) or ((bytes[29].toInt() and 0xFF) shl 16))
                w to h
            }
            "VP8 " -> {
                if (bytes.size < 30) return null
                val w = ((bytes[26].toInt() and 0xFF) or ((bytes[27].toInt() and 0xFF) shl 8)) and 0x3FFF
                val h = ((bytes[28].toInt() and 0xFF) or ((bytes[29].toInt() and 0xFF) shl 8)) and 0x3FFF
                if (w > 0 && h > 0) w to h else null
            }
            "VP8L" -> {
                if (bytes.size < 25) return null
                val b0 = bytes[21].toInt() and 0xFF
                val b1 = bytes[22].toInt() and 0xFF
                val b2 = bytes[23].toInt() and 0xFF
                val b3 = bytes[24].toInt() and 0xFF
                val bits = b0 or (b1 shl 8) or (b2 shl 16) or (b3 shl 24)
                val w = (bits and 0x3FFF) + 1
                val h = ((bits shr 14) and 0x3FFF) + 1
                w to h
            }
            else -> null
        }
    }
}
