package com.clickpod.player.audio

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.TransferListener
import java.util.Collections

/**
 * Lightweight ExoPlayer DataSource wrapper that transparently patches the 5 total_samples bytes
 * of zero-duration FLAC headers in memory (never touches the user's file on disk).
 * This enables ExoPlayer's native FlacBinarySearchSeeker & accurate remaining time on
 * downloaded FLAC files that were encoded with total_samples = 0.
 */
@OptIn(UnstableApi::class)
class FlacRepairDataSourceFactory(context: Context) : DataSource.Factory {
    private val appContext = context.applicationContext
    private val delegateFactory = DefaultDataSource.Factory(appContext)
    private val patchCache = Collections.synchronizedMap(
        object : LinkedHashMap<String, OptionalPatch>(64, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, OptionalPatch>?): Boolean =
                size > 128
        }
    )

    override fun createDataSource(): DataSource {
        return FlacRepairDataSource(appContext, delegateFactory.createDataSource(), patchCache)
    }

    data class OptionalPatch(val patch: FlacHeaderHelper.HeaderPatch?)
}

@OptIn(UnstableApi::class)
private class FlacRepairDataSource(
    private val context: Context,
    private val delegate: DataSource,
    private val patchCache: MutableMap<String, FlacRepairDataSourceFactory.OptionalPatch>
) : DataSource {

    private var activePatch: FlacHeaderHelper.HeaderPatch? = null
    private var currentPos: Long = 0L

    override fun addTransferListener(transferListener: TransferListener) {
        delegate.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        currentPos = dataSpec.position
        val key = dataSpec.uri.toString()
        activePatch = if (dataSpec.uri.scheme == "content" || dataSpec.uri.scheme == "file") {
            val cached = patchCache[key]
            if (cached != null) {
                cached.patch
            } else {
                val computed = FlacHeaderHelper.computePatchForUri(context, dataSpec.uri)
                patchCache[key] = FlacRepairDataSourceFactory.OptionalPatch(computed)
                computed
            }
        } else {
            null
        }
        return delegate.open(dataSpec)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        val bytesRead = delegate.read(buffer, offset, length)
        if (bytesRead <= 0) return bytesRead

        val patch = activePatch
        if (patch != null) {
            val readStart = currentPos
            val readEnd = currentPos + bytesRead
            val patchStart = patch.patchOffset
            val patchEnd = patch.patchOffset + patch.patchBytes.size
            if (readStart < patchEnd && readEnd > patchStart) {
                val overlapStart = maxOf(readStart, patchStart)
                val overlapEnd = minOf(readEnd, patchEnd)
                for (pos in overlapStart until overlapEnd) {
                    val bufIdx = offset + (pos - readStart).toInt()
                    val patchIdx = (pos - patchStart).toInt()
                    buffer[bufIdx] = patch.patchBytes[patchIdx]
                }
            }
        }

        currentPos += bytesRead
        return bytesRead
    }

    override fun getUri(): Uri? = delegate.uri

    override fun getResponseHeaders(): Map<String, List<String>> = delegate.responseHeaders

    override fun close() {
        activePatch = null
        delegate.close()
    }
}
