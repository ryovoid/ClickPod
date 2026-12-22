package com.clickpod.player.audio

import android.content.ComponentName
import android.content.Context
import android.media.AudioManager
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.clickpod.player.model.PodRepeatMode
import com.clickpod.player.model.Song
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.guava.await

/**
 * Manages connection to PlaybackService's MediaController, system media volume,
 * queue loading, seek/skip/repeat/shuffle operations.
 */
class PlayerController(
    context: Context,
    private val onPlaybackEvent: () -> Unit,
    private val onSongChanged: (Song?) -> Unit
) {
    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var currentQueue: List<Song> = emptyList()
    private var lastReportedSongUri: String? = null
    private val resolvedDurations = HashMap<String, Long>()

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            val activeUri = player.currentMediaItem?.mediaId
            if (activeUri != lastReportedSongUri) {
                lastReportedSongUri = activeUri
                val matched = currentQueue.firstOrNull { it.contentUri == activeUri }
                onSongChanged(matched)
            }
            onPlaybackEvent()
        }
    }

    suspend fun connect() {
        if (controller != null) return
        val token = SessionToken(appContext, ComponentName(appContext, PlaybackService::class.java))
        val future = MediaController.Builder(appContext, token).buildAsync()
        controllerFuture = future
        runCatching {
            val mc = future.await()
            controller = mc
            mc.addListener(listener)
            onPlaybackEvent()
        }
    }

    fun setResolvedDuration(contentUri: String, durationMs: Long) {
        if (durationMs > 0L) {
            resolvedDurations[contentUri] = durationMs
            onPlaybackEvent()
        }
    }

    fun setQueueAndPlay(
        queue: List<Song>,
        startIndex: Int,
        shuffle: Boolean,
        repeatMode: PodRepeatMode
    ) {
        if (queue.isEmpty()) return
        currentQueue = queue
        val mc = controller ?: return
        val safeIndex = startIndex.coerceIn(0, queue.lastIndex)
        val items = queue.map { it.toMediaItem() }
        mc.shuffleModeEnabled = shuffle
        mc.repeatMode = repeatMode.toMedia3Repeat()
        mc.setMediaItems(items, safeIndex, 0L)
        mc.prepare()
        mc.play()
        lastReportedSongUri = queue[safeIndex].contentUri
        onSongChanged(queue[safeIndex])
        onPlaybackEvent()
    }

    fun togglePlayPause() {
        val mc = controller ?: return
        if (mc.isPlaying) {
            mc.pause()
        } else if (mc.mediaItemCount > 0) {
            if (mc.playbackState == Player.STATE_ENDED) {
                mc.seekTo(0, 0L)
            }
            mc.play()
        }
    }

    fun pause() {
        controller?.pause()
    }

    fun skipNext() {
        val mc = controller ?: return
        if (mc.mediaItemCount == 0) return
        if (mc.hasNextMediaItem()) {
            mc.seekToNextMediaItem()
        } else if (mc.repeatMode == Player.REPEAT_MODE_ALL) {
            mc.seekTo(0, 0L)
        }
        if (!mc.isPlaying && mc.playbackState != Player.STATE_IDLE) {
            mc.play()
        }
    }

    fun skipPreviousOrRestart() {
        val mc = controller ?: return
        if (mc.mediaItemCount == 0) return
        if (mc.currentPosition > 3_500L) {
            mc.seekTo(0L)
        } else if (mc.hasPreviousMediaItem()) {
            mc.seekToPreviousMediaItem()
        } else {
            mc.seekTo(0L)
        }
    }

    /**
     * Seeks forward/backward by [deltaMs]. Returns true if seeking is supported for the active track.
     */
    fun seekBy(deltaMs: Long): Boolean {
        val mc = controller ?: return false
        val activeUri = mc.currentMediaItem?.mediaId
        val activeSong = activeUri?.let { id -> currentQueue.firstOrNull { it.contentUri == id } }
        val mcDuration = validDurationOrNull(mc.duration)
        val fallbackDuration = activeUri?.let { validDurationOrNull(resolvedDurations[it] ?: 0L) }
            ?: activeSong?.let { validDurationOrNull(it.durationMs) }
        val effectiveDuration = mcDuration ?: fallbackDuration

        if (!mc.isCurrentMediaItemSeekable && effectiveDuration == null) {
            return false
        }

        val currentPos = mc.currentPosition.coerceAtLeast(0L)
        val target = if (effectiveDuration != null) {
            (currentPos + deltaMs).coerceIn(0L, effectiveDuration)
        } else {
            (currentPos + deltaMs).coerceAtLeast(0L)
        }
        mc.seekTo(target)
        onPlaybackEvent()
        return mc.isCurrentMediaItemSeekable || mcDuration != null
    }

    fun setShuffle(enabled: Boolean) {
        controller?.shuffleModeEnabled = enabled
        onPlaybackEvent()
    }

    fun setRepeatMode(mode: PodRepeatMode) {
        controller?.repeatMode = mode.toMedia3Repeat()
        onPlaybackEvent()
    }

    fun adjustVolumeSteps(steps: Int) {
        val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val currentVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        val next = (currentVol + steps).coerceIn(0, maxVol)
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, next, 0)
        onPlaybackEvent()
    }

    fun getVolumeFraction(): Float {
        val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val currentVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        return currentVol.toFloat() / maxVol.toFloat()
    }

    fun getQueue(): List<Song> = currentQueue

    fun getSnapshot(): ControllerSnapshot {
        val mc = controller
        val activeId = mc?.currentMediaItem?.mediaId
        val songIndex = if (activeId != null) currentQueue.indexOfFirst { it.contentUri == activeId } else -1
        val currentSong = if (songIndex >= 0) currentQueue[songIndex] else null
        val mcDur = validDurationOrNull(mc?.duration ?: 0L)
        val resolvedDur = activeId?.let { validDurationOrNull(resolvedDurations[it] ?: 0L) }
        val songDur = currentSong?.let { validDurationOrNull(it.durationMs) }
        return ControllerSnapshot(
            currentSong = currentSong,
            queueIndex = songIndex,
            isPlaying = mc?.isPlaying == true,
            positionMs = mc?.currentPosition?.coerceAtLeast(0L) ?: 0L,
            durationMs = mcDur ?: resolvedDur ?: songDur ?: 0L,
            volumeFraction = getVolumeFraction()
        )
    }

    fun updateQueueSong(updated: Song) {
        currentQueue = currentQueue.map { if (it.contentUri == updated.contentUri) updated else it }
    }

    fun release() {
        controller?.removeListener(listener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        controller = null
    }

    private fun validDurationOrNull(raw: Long): Long? =
        if (raw > 0L && raw != C.TIME_UNSET) raw else null

    private fun Song.toMediaItem(): MediaItem {
        val metadata = MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist)
            .setAlbumTitle(album)
            .setGenre(genre)
            .setArtworkUri(albumArtUri?.let(Uri::parse))
            .build()
        return MediaItem.Builder()
            .setMediaId(contentUri)
            .setUri(Uri.parse(contentUri))
            .setMediaMetadata(metadata)
            .build()
    }

    private fun PodRepeatMode.toMedia3Repeat(): Int = when (this) {
        PodRepeatMode.OFF -> Player.REPEAT_MODE_OFF
        PodRepeatMode.ONE -> Player.REPEAT_MODE_ONE
        PodRepeatMode.ALL -> Player.REPEAT_MODE_ALL
    }

    data class ControllerSnapshot(
        val currentSong: Song?,
        val queueIndex: Int,
        val isPlaying: Boolean,
        val positionMs: Long,
        val durationMs: Long,
        val volumeFraction: Float
    )
}
