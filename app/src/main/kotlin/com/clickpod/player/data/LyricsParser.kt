package com.clickpod.player.data

import android.content.Context
import android.net.Uri
import com.clickpod.player.model.Song
import java.io.File
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets

/**
 * Lightweight reader for embedded unsynced lyrics (ID3v2 USLT, FLAC Vorbis LYRICS/UNSYNCEDLYRICS)
 * and sidecar .lrc / .txt lyric files.
 */
object LyricsParser {

    private val lrcTimestampRegex = Regex("""\[\d{1,2}:\d{2}(?:\.\d{1,3})?]""")

    fun loadLyrics(context: Context, song: Song): String? {
        // 1. Check sidecar .lrc / .txt next to file if path is readable
        song.filePath?.let { path ->
            runCatching {
                val base = path.substringBeforeLast('.')
                val lrcFile = File("$base.lrc")
                if (lrcFile.exists() && lrcFile.canRead() && lrcFile.length() in 1..200_000) {
                    val cleaned = stripLrcTimestamps(lrcFile.readText(Charsets.UTF_8))
                    if (cleaned.isNotBlank()) return cleaned
                }
                val txtFile = File("$base.txt")
                if (txtFile.exists() && txtFile.canRead() && txtFile.length() in 1..200_000) {
                    val text = txtFile.readText(Charsets.UTF_8).trim()
                    if (text.isNotBlank()) return text
                }
            }
        }

        // 2. Inspect header bytes from ContentResolver stream for embedded lyrics
        return runCatching {
            val uri = Uri.parse(song.contentUri)
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val maxHeader = 512 * 1024 // 512 KB cap to stay lightweight
                val buffer = ByteArray(maxHeader)
                var totalRead = 0
                while (totalRead < maxHeader) {
                    val read = stream.read(buffer, totalRead, maxHeader - totalRead)
                    if (read <= 0) break
                    totalRead += read
                }
                if (totalRead < 16) return@use null
                val data = if (totalRead == buffer.size) buffer else buffer.copyOf(totalRead)

                // Try ID3v2 (MP3 / some WAV/AIFF)
                parseId3v2Uslt(data)?.let { return@use stripLrcTimestamps(it) }
                // Try FLAC Vorbis comment
                parseFlacVorbisLyrics(data)?.let { return@use stripLrcTimestamps(it) }
                null
            }
        }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    internal fun stripLrcTimestamps(raw: String): String {
        return raw.lineSequence()
            .filterNot { line ->
                val trimmed = line.trim()
                trimmed.startsWith("[ar:") || trimmed.startsWith("[ti:") ||
                    trimmed.startsWith("[al:") || trimmed.startsWith("[by:") ||
                    trimmed.startsWith("[offset:") || trimmed.startsWith("[length:")
            }
            .map { line -> lrcTimestampRegex.replace(line, "").trim() }
            .joinToString("\n")
            .trim()
    }

    internal fun parseId3v2Uslt(bytes: ByteArray): String? {
        if (bytes.size < 10 ||
            bytes[0] != 'I'.code.toByte() ||
            bytes[1] != 'D'.code.toByte() ||
            bytes[2] != '3'.code.toByte()
        ) return null

        val majorVersion = bytes[3].toInt() and 0xFF
        val tagSize = syncSafeToInt(bytes, 6)
        val end = (10 + tagSize).coerceAtMost(bytes.size)
        var pos = 10

        while (pos + 10 <= end) {
            val frameId = String(bytes, pos, 4, StandardCharsets.ISO_8859_1)
            if (frameId.all { it == '\u0000' }) break
            val frameSize = if (majorVersion == 4) {
                syncSafeToInt(bytes, pos + 4)
            } else {
                bigEndianToInt(bytes, pos + 4)
            }
            if (frameSize <= 0 || pos + 10 + frameSize > end) break
            if (frameId == "USLT") {
                return decodeUsltPayload(bytes, pos + 10, frameSize)
            }
            pos += 10 + frameSize
        }
        return null
    }

    private fun decodeUsltPayload(bytes: ByteArray, offset: Int, length: Int): String? {
        if (length < 5) return null
        val encoding = bytes[offset].toInt() and 0xFF
        val contentStart = offset + 4 // skip encoding (1) + language (3)
        val contentEnd = offset + length
        val (charset, nullWidth) = when (encoding) {
            1, 2 -> StandardCharsets.UTF_16 to 2
            3 -> StandardCharsets.UTF_8 to 1
            else -> StandardCharsets.ISO_8859_1 to 1
        }
        val effectiveCharset: Charset = when (encoding) {
            2 -> StandardCharsets.UTF_16BE
            else -> charset
        }
        val terminatorEnd = findTerminator(bytes, contentStart, contentEnd, nullWidth)
        val textStart = (terminatorEnd + nullWidth).coerceAtMost(contentEnd)
        if (textStart >= contentEnd) return null
        return String(bytes, textStart, contentEnd - textStart, effectiveCharset).trim('\u0000', ' ', '\r', '\n')
    }

    internal fun parseFlacVorbisLyrics(bytes: ByteArray): String? {
        if (bytes.size < 8 ||
            bytes[0] != 'f'.code.toByte() ||
            bytes[1] != 'L'.code.toByte() ||
            bytes[2] != 'a'.code.toByte() ||
            bytes[3] != 'C'.code.toByte()
        ) return null

        var pos = 4
        while (pos + 4 <= bytes.size) {
            val header = bytes[pos].toInt() and 0xFF
            val isLast = (header and 0x80) != 0
            val blockType = header and 0x7F
            val length = ((bytes[pos + 1].toInt() and 0xFF) shl 16) or
                ((bytes[pos + 2].toInt() and 0xFF) shl 8) or
                (bytes[pos + 3].toInt() and 0xFF)
            pos += 4
            if (pos + length > bytes.size) break
            if (blockType == 4) { // VORBIS_COMMENT
                return parseVorbisCommentBlock(bytes, pos, pos + length)
            }
            if (isLast) break
            pos += length
        }
        return null
    }

    private fun parseVorbisCommentBlock(bytes: ByteArray, start: Int, end: Int): String? {
        var pos = start
        if (pos + 4 > end) return null
        val vendorLen = littleEndianToInt(bytes, pos)
        pos += 4 + vendorLen
        if (pos + 4 > end) return null
        val count = littleEndianToInt(bytes, pos)
        pos += 4
        repeat(count.coerceAtLeast(0).coerceAtMost(512)) {
            if (pos + 4 > end) return null
            val entryLen = littleEndianToInt(bytes, pos)
            pos += 4
            if (entryLen < 0 || pos + entryLen > end) return null
            val entry = String(bytes, pos, entryLen, StandardCharsets.UTF_8)
            pos += entryLen
            val eqIdx = entry.indexOf('=')
            if (eqIdx > 0) {
                val key = entry.substring(0, eqIdx).uppercase()
                if (key == "LYRICS" || key == "UNSYNCEDLYRICS" || key == "SYNCEDLYRICS") {
                    return entry.substring(eqIdx + 1).trim()
                }
            }
        }
        return null
    }

    private fun findTerminator(bytes: ByteArray, start: Int, end: Int, width: Int): Int {
        var i = start
        if (width == 2) {
            while (i + 1 < end) {
                if (bytes[i] == 0.toByte() && bytes[i + 1] == 0.toByte()) return i
                i += 2
            }
        } else {
            while (i < end) {
                if (bytes[i] == 0.toByte()) return i
                i++
            }
        }
        return end
    }

    private fun syncSafeToInt(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0x7F) shl 21) or
            ((bytes[offset + 1].toInt() and 0x7F) shl 14) or
            ((bytes[offset + 2].toInt() and 0x7F) shl 7) or
            (bytes[offset + 3].toInt() and 0x7F)

    private fun bigEndianToInt(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0xFF) shl 24) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 8) or
            (bytes[offset + 3].toInt() and 0xFF)

    private fun littleEndianToInt(bytes: ByteArray, offset: Int): Int =
        (bytes[offset].toInt() and 0xFF) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 8) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 3].toInt() and 0xFF) shl 24)
}
