package com.clickpod.player.audio

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.FileInputStream
import kotlin.math.min

/**
 * Pure Kotlin RFC 9639 FLAC STREAMINFO inspector and CRC-8-verified duration recovery.
 * Many web-downloaded FLAC files leave STREAMINFO.total_samples = 0, which causes ExoPlayer's
 * FlacExtractor to report C.TIME_UNSET (-0:00 remaining) and disable seeking.
 */
object FlacHeaderHelper {

    data class StreamInfo(
        val streamStartOffset: Long,
        val minBlockSize: Int,
        val maxBlockSize: Int,
        val sampleRate: Int,
        val channels: Int,
        val bitsPerSample: Int,
        val totalSamples: Long
    ) {
        val isFixedBlockSize: Boolean
            get() = minBlockSize == maxBlockSize && minBlockSize in 16..65535
    }

    /** If the file has an ID3v2 tag before "fLaC", returns its total byte length; otherwise 0. */
    fun findId3v2Offset(header: ByteArray): Int {
        if (header.size < 10) return 0
        if (header[0] != 'I'.code.toByte() || header[1] != 'D'.code.toByte() || header[2] != '3'.code.toByte()) {
            return 0
        }
        val size = ((header[6].toInt() and 0x7F) shl 21) or
            ((header[7].toInt() and 0x7F) shl 14) or
            ((header[8].toInt() and 0x7F) shl 7) or
            (header[9].toInt() and 0x7F)
        val hasFooter = (header[5].toInt() and 0x10) != 0
        return 10 + size + if (hasFooter) 10 else 0
    }

    /** Parses the 42-byte "fLaC" + STREAMINFO metadata block starting at [streamStartOffset]. */
    fun parseStreamInfo(bytes: ByteArray, baseOffsetInHeader: Int = 0, streamStartOffset: Long = baseOffsetInHeader.toLong()): StreamInfo? {
        if (bytes.size < baseOffsetInHeader + 42) return null
        if (bytes[baseOffsetInHeader] != 'f'.code.toByte() ||
            bytes[baseOffsetInHeader + 1] != 'L'.code.toByte() ||
            bytes[baseOffsetInHeader + 2] != 'a'.code.toByte() ||
            bytes[baseOffsetInHeader + 3] != 'C'.code.toByte()
        ) return null

        val blockType = bytes[baseOffsetInHeader + 4].toInt() and 0x7F
        val blockLen = ((bytes[baseOffsetInHeader + 5].toInt() and 0xFF) shl 16) or
            ((bytes[baseOffsetInHeader + 6].toInt() and 0xFF) shl 8) or
            (bytes[baseOffsetInHeader + 7].toInt() and 0xFF)
        if (blockType != 0 || blockLen < 34) return null

        val p = baseOffsetInHeader + 8
        val minBlockSize = ((bytes[p].toInt() and 0xFF) shl 8) or (bytes[p + 1].toInt() and 0xFF)
        val maxBlockSize = ((bytes[p + 2].toInt() and 0xFF) shl 8) or (bytes[p + 3].toInt() and 0xFF)

        val b18 = bytes[p + 10].toInt() and 0xFF
        val b19 = bytes[p + 11].toInt() and 0xFF
        val b20 = bytes[p + 12].toInt() and 0xFF
        val b21 = bytes[p + 13].toInt() and 0xFF
        val b22 = bytes[p + 14].toLong() and 0xFFL
        val b23 = bytes[p + 15].toLong() and 0xFFL
        val b24 = bytes[p + 16].toLong() and 0xFFL
        val b25 = bytes[p + 17].toLong() and 0xFFL

        val sampleRate = (b18 shl 12) or (b19 shl 4) or (b20 ushr 4)
        val channels = ((b20 ushr 1) and 0x07) + 1
        val bitsPerSample = (((b20 and 0x01) shl 4) or (b21 ushr 4)) + 1
        val totalSamples = ((b21.toLong() and 0x0FL) shl 32) or
            (b22 shl 24) or (b23 shl 16) or (b24 shl 8) or b25

        if (sampleRate <= 0 || channels !in 1..8) return null
        return StreamInfo(
            streamStartOffset = streamStartOffset,
            minBlockSize = minBlockSize,
            maxBlockSize = maxBlockSize,
            sampleRate = sampleRate,
            channels = channels,
            bitsPerSample = bitsPerSample,
            totalSamples = totalSamples
        )
    }

    /** Builds the patched 5 bytes corresponding to stream offsets [21..25] preserving bitsPerSample's low nibble. */
    fun buildPatchedTotalSampleBytes(byte21Original: Byte, totalSamples: Long): ByteArray {
        val clamped = totalSamples.coerceIn(1L, 0x0FFFFFFFFFL)
        val out = ByteArray(5)
        out[0] = ((byte21Original.toInt() and 0xF0) or ((clamped ushr 32).toInt() and 0x0F)).toByte()
        out[1] = ((clamped ushr 24) and 0xFFL).toByte()
        out[2] = ((clamped ushr 16) and 0xFFL).toByte()
        out[3] = ((clamped ushr 8) and 0xFFL).toByte()
        out[4] = (clamped and 0xFFL).toByte()
        return out
    }

    /** RFC 9639 §9.1.8 FLAC frame header CRC-8 (polynomial 0x07). */
    fun crc8(data: ByteArray, start: Int, endExclusive: Int): Int {
        var crc = 0
        for (i in start until endExclusive) {
            crc = crc xor (data[i].toInt() and 0xFF)
            repeat(8) {
                crc = if ((crc and 0x80) != 0) ((crc shl 1) xor 0x07) and 0xFF else (crc shl 1) and 0xFF
            }
        }
        return crc
    }

    /**
     * Scans [tail] (from end of file) backwards looking for the last CRC-8-verified FLAC frame
     * matching [info], and computes the file's total sample count from its frame/sample number.
     */
    fun estimateTotalSamplesFromTail(info: StreamInfo, tail: ByteArray): Long? {
        var bestSamples: Long? = null
        val limit = tail.size - 7
        for (pos in limit downTo 0) {
            val b0 = tail[pos].toInt() and 0xFF
            val b1 = tail[pos + 1].toInt() and 0xFF
            // FLAC frame sync code: 14 bits = 11111111111110, bit 1 = reserved (0), bit 0 = blocking strategy
            if (b0 != 0xFF || (b1 and 0xFE) != 0xF8) continue
            val isVariableBlock = (b1 and 0x01) == 1
            if (isVariableBlock && info.isFixedBlockSize) continue

            val b2 = tail[pos + 2].toInt() and 0xFF
            val b3 = tail[pos + 3].toInt() and 0xFF
            val blockSizeCode = b2 ushr 4
            val sampleRateCode = b2 and 0x0F
            val channelAssignment = b3 ushr 4
            val sampleSizeCode = (b3 ushr 1) and 0x07
            val reservedZero = b3 and 0x01

            if (blockSizeCode == 0 || sampleRateCode == 0x0F || reservedZero != 0) continue
            if (!channelAssignmentMatches(channelAssignment, info.channels)) continue
            if (!sampleSizeMatches(sampleSizeCode, info.bitsPerSample)) continue
            if (!sampleRateCodeCompatible(sampleRateCode, info.sampleRate)) continue

            // Decode UTF-8 coded frame or sample number
            val utf8 = decodeFlacUtf8(tail, pos + 4) ?: continue
            val (codedValue, nextPosAfterUtf8) = utf8
            var cursor = nextPosAfterUtf8

            // Optional explicit block size (1 or 2 bytes)
            val blockSize = when (blockSizeCode) {
                1 -> 192
                in 2..5 -> 576 shl (blockSizeCode - 2)
                6 -> {
                    if (cursor >= tail.size) continue
                    (tail[cursor++].toInt() and 0xFF) + 1
                }
                7 -> {
                    if (cursor + 1 >= tail.size) continue
                    val v = ((tail[cursor].toInt() and 0xFF) shl 8) or (tail[cursor + 1].toInt() and 0xFF)
                    cursor += 2
                    v + 1
                }
                in 8..15 -> 256 shl (blockSizeCode - 8)
                else -> continue
            }

            if (info.maxBlockSize > 0 && blockSize > info.maxBlockSize) continue

            // Optional explicit sample rate (1 or 2 bytes)
            val explicitSrOk = when (sampleRateCode) {
                12 -> {
                    if (cursor >= tail.size) false
                    else ((tail[cursor++].toInt() and 0xFF) * 1000) == info.sampleRate
                }
                13 -> {
                    if (cursor + 1 >= tail.size) false
                    else {
                        val v = ((tail[cursor].toInt() and 0xFF) shl 8) or (tail[cursor + 1].toInt() and 0xFF)
                        cursor += 2
                        v == info.sampleRate
                    }
                }
                14 -> {
                    if (cursor + 1 >= tail.size) false
                    else {
                        val v = ((tail[cursor].toInt() and 0xFF) shl 8) or (tail[cursor + 1].toInt() and 0xFF)
                        cursor += 2
                        v * 10 == info.sampleRate
                    }
                }
                else -> true
            }
            if (!explicitSrOk || cursor >= tail.size) continue

            val expectedCrc = tail[cursor].toInt() and 0xFF
            if (crc8(tail, pos, cursor) != expectedCrc) continue

            val estimated = if (isVariableBlock) {
                codedValue + blockSize
            } else {
                // In fixed-blocksize FLAC, codedValue is the 0-based frame index;
                // use maxBlockSize (matches every non-final frame) + current blockSize for final frame.
                val nominalBlock = if (info.maxBlockSize in 16..65535) info.maxBlockSize else blockSize
                (codedValue * nominalBlock.toLong()) + blockSize.toLong()
            }

            // Sanity bounds: at least 1s or blockSize, and less than 48 hours of audio
            if (estimated > blockSize && estimated < info.sampleRate.toLong() * 60L * 60L * 48L) {
                bestSamples = estimated
                break
            }
        }
        return bestSamples
    }

    /**
     * Inspects a local content/file URI for a zero-total-samples FLAC header and returns
     * the patch coordinates + 5 replacement bytes, or null if no patch is needed.
     */
    data class HeaderPatch(
        val patchOffset: Long,
        val patchBytes: ByteArray,
        val durationMs: Long
    )

    fun computePatchForUri(context: Context, uri: Uri): HeaderPatch? {
        if (uri.scheme != "content" && uri.scheme != "file") return null
        return runCatching {
            val pfd: ParcelFileDescriptor = context.contentResolver.openFileDescriptor(uri, "r")
                ?: return@runCatching null
            pfd.use { descriptor ->
                FileInputStream(descriptor.fileDescriptor).use { fis ->
                    val channel = fis.channel
                    val fileSize = channel.size()
                    if (fileSize < 128L) return@runCatching null

                    val probe = ByteArray(10)
                    if (readFully(fis, probe) < 10) return@runCatching null
                    val id3Offset = findId3v2Offset(probe).toLong()
                    if (id3Offset + 42L > fileSize) return@runCatching null

                    channel.position(id3Offset)
                    val header = ByteArray(42)
                    if (readFully(fis, header) < 42) return@runCatching null

                    val info = parseStreamInfo(header, baseOffsetInHeader = 0, streamStartOffset = id3Offset)
                        ?: return@runCatching null

                    // Already has a valid total_samples — leave completely untouched
                    if (info.totalSamples > 0L) return@runCatching null

                    // 1. Scan tail up to 512 KB for final CRC-8-verified FLAC frame
                    val tailSize = min(fileSize - (id3Offset + 42L), 512L * 1024L).toInt()
                    if (tailSize <= 0) return@runCatching null
                    val tail = ByteArray(tailSize)
                    channel.position(fileSize - tailSize)
                    val actuallyRead = readFully(fis, tail)
                    val tailSlice = if (actuallyRead == tail.size) tail else tail.copyOf(actuallyRead)

                    val estimatedSamples = estimateTotalSamplesFromTail(info, tailSlice)
                        ?: run {
                            // 2. Fallback: ask platform MediaMetadataRetriever / MediaExtractor
                            val fallbackMs = resolveDurationViaAndroid(context, uri)
                            if (fallbackMs > 0L) {
                                (fallbackMs * info.sampleRate.toLong()) / 1000L
                            } else null
                        } ?: return@runCatching null

                    if (estimatedSamples <= 0L) return@runCatching null
                    val durationMs = (estimatedSamples * 1000L) / info.sampleRate.toLong()
                    val patchBytes = buildPatchedTotalSampleBytes(header[21], estimatedSamples)
                    HeaderPatch(
                        patchOffset = id3Offset + 21L,
                        patchBytes = patchBytes,
                        durationMs = durationMs
                    )
                }
            }
        }.getOrNull()
    }

    /** Resolves duration for freshly downloaded or unindexed audio files via Android platform parsers. */
    fun resolveDurationViaAndroid(context: Context, uri: Uri): Long {
        runCatching {
            val mmr = MediaMetadataRetriever()
            try {
                mmr.setDataSource(context, uri)
                val dur = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                if (dur > 0L) return dur
            } finally {
                runCatching { mmr.release() }
            }
        }
        runCatching {
            val extractor = MediaExtractor()
            try {
                extractor.setDataSource(context, uri, null)
                for (i in 0 until extractor.trackCount) {
                    val fmt = extractor.getTrackFormat(i)
                    val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                    if (mime.startsWith("audio/") && fmt.containsKey(MediaFormat.KEY_DURATION)) {
                        val durUs = fmt.getLong(MediaFormat.KEY_DURATION)
                        if (durUs > 0L) return durUs / 1000L
                    }
                }
            } finally {
                runCatching { extractor.release() }
            }
        }
        return 0L
    }

    /** Resolves best duration (ms) for a track URI: platform parsers first, then FLAC header tail scan. */
    fun resolveBestDurationMs(context: Context, uri: Uri): Long {
        val androidDur = resolveDurationViaAndroid(context, uri)
        if (androidDur > 0L) return androidDur
        return computePatchForUri(context, uri)?.durationMs ?: 0L
    }

    private fun readFully(fis: FileInputStream, dest: ByteArray): Int {
        var total = 0
        while (total < dest.size) {
            val n = fis.read(dest, total, dest.size - total)
            if (n <= 0) break
            total += n
        }
        return total
    }

    private fun decodeFlacUtf8(bytes: ByteArray, offset: Int): Pair<Long, Int>? {
        if (offset >= bytes.size) return null
        val first = bytes[offset].toInt() and 0xFF
        val extraBytes: Int
        var value: Long
        when {
            (first and 0x80) == 0 -> {
                return first.toLong() to (offset + 1)
            }
            (first and 0xE0) == 0xC0 -> {
                extraBytes = 1; value = (first and 0x1F).toLong()
            }
            (first and 0xF0) == 0xE0 -> {
                extraBytes = 2; value = (first and 0x0F).toLong()
            }
            (first and 0xF8) == 0xF0 -> {
                extraBytes = 3; value = (first and 0x07).toLong()
            }
            (first and 0xFC) == 0xF8 -> {
                extraBytes = 4; value = (first and 0x03).toLong()
            }
            (first and 0xFE) == 0xFC -> {
                extraBytes = 5; value = (first and 0x01).toLong()
            }
            first == 0xFE -> {
                extraBytes = 6; value = 0L
            }
            else -> return null
        }
        if (offset + 1 + extraBytes > bytes.size) return null
        for (i in 1..extraBytes) {
            val b = bytes[offset + i].toInt() and 0xFF
            if ((b and 0xC0) != 0x80) return null
            value = (value shl 6) or (b and 0x3F).toLong()
        }
        return value to (offset + 1 + extraBytes)
    }

    private fun channelAssignmentMatches(assignment: Int, channels: Int): Boolean = when (channels) {
        1 -> assignment == 0
        2 -> assignment == 1 || assignment in 8..10
        in 3..8 -> assignment == channels - 1
        else -> false
    }

    private fun sampleSizeMatches(code: Int, bitsPerSample: Int): Boolean = when (code) {
        0 -> true // get from STREAMINFO
        1 -> bitsPerSample == 8
        2 -> bitsPerSample == 12
        4 -> bitsPerSample == 16
        5 -> bitsPerSample == 20
        6 -> bitsPerSample == 24
        7 -> bitsPerSample == 32
        else -> false
    }

    private fun sampleRateCodeCompatible(code: Int, sr: Int): Boolean = when (code) {
        0, 12, 13, 14 -> true
        1 -> sr == 88200
        2 -> sr == 176400
        3 -> sr == 192000
        4 -> sr == 8000
        5 -> sr == 16000
        6 -> sr == 22050
        7 -> sr == 24000
        8 -> sr == 32000
        9 -> sr == 44100
        10 -> sr == 48000
        11 -> sr == 96000
        else -> false
    }
}
