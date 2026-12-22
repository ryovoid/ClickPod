package com.clickpod.player.audio

import android.app.PendingIntent
import android.content.Intent
import android.media.audiofx.Equalizer
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.clickpod.player.MainActivity
import com.clickpod.player.model.PodEqPreset
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * In-process bridge exposing Equalizer preset control & active decoder telemetry
 * from PlaybackService without extra Binder ceremony.
 */
object AudioEffectsBridge {
    private var equalizer: Equalizer? = null
    private var currentPreset: PodEqPreset = PodEqPreset.OFF

    private val _eqSupported = MutableStateFlow(true)
    val eqSupported: StateFlow<Boolean> = _eqSupported.asStateFlow()

    private val _activeDecoderInfo = MutableStateFlow<String?>(null)
    val activeDecoderInfo: StateFlow<String?> = _activeDecoderInfo.asStateFlow()

    fun attachAudioSession(sessionId: Int) {
        if (sessionId == C.AUDIO_SESSION_ID_UNSET || sessionId <= 0) return
        releaseEqualizer()
        runCatching {
            val eq = Equalizer(0, sessionId)
            equalizer = eq
            _eqSupported.value = true
            applyPreset(currentPreset)
        }.onFailure {
            _eqSupported.value = false
        }
    }

    fun applyPreset(preset: PodEqPreset) {
        currentPreset = preset
        val eq = equalizer ?: return
        runCatching {
            if (preset == PodEqPreset.OFF) {
                eq.enabled = false
                return@runCatching
            }
            val bands = eq.numberOfBands.toInt()
            val range = eq.bandLevelRange
            val minMb = range[0].toInt()
            val maxMb = range[1].toInt()
            val curve = eqCurveFor(preset)
            for (band in 0 until bands) {
                val fraction = if (bands == 1) 0f else band.toFloat() / (bands - 1).toFloat()
                val idx = (fraction * (curve.size - 1)).toInt().coerceIn(0, curve.lastIndex)
                val targetMb = (curve[idx] * 100f).toInt().coerceIn(minMb, maxMb)
                eq.setBandLevel(band.toShort(), targetMb.toShort())
            }
            eq.enabled = true
        }
    }

    fun setDecoderInfo(info: String?) {
        _activeDecoderInfo.value = info
    }

    fun releaseEqualizer() {
        runCatching { equalizer?.release() }
        equalizer = null
    }

    /** 5-band contour values expressed in approximate dB offsets. */
    private fun eqCurveFor(preset: PodEqPreset): FloatArray = when (preset) {
        PodEqPreset.OFF -> floatArrayOf(0f, 0f, 0f, 0f, 0f)
        PodEqPreset.ACOUSTIC -> floatArrayOf(3f, 2f, 0.5f, 2f, 3f)
        PodEqPreset.BASS_BOOSTER -> floatArrayOf(6f, 4f, 1f, 0f, 0f)
        PodEqPreset.CLASSICAL -> floatArrayOf(3.5f, 1.5f, 0f, 2f, 3.5f)
        PodEqPreset.ELECTRONIC -> floatArrayOf(4.5f, 2f, -1f, 2f, 4.5f)
        PodEqPreset.HIP_HOP -> floatArrayOf(5f, 3f, 0f, 1f, 2.5f)
        PodEqPreset.JAZZ -> floatArrayOf(2.5f, 1.5f, 0.5f, 1.5f, 3f)
        PodEqPreset.POP -> floatArrayOf(-1f, 2f, 4f, 2f, -0.5f)
        PodEqPreset.ROCK -> floatArrayOf(4f, 2f, -1f, 2.5f, 4f)
        PodEqPreset.VOCAL_BOOSTER -> floatArrayOf(-2f, 0.5f, 4f, 3f, 0.5f)
    }
}

/**
 * Foreground MediaSessionService backed by ExoPlayer + Jellyfin FFmpeg decoder fallback.
 * Supports MP3, FLAC, OGG (Vorbis/Opus), WAV, M4A/AAC, ALAC, WMA, AC3/EAC3, AMR, MKA, WebM
 * seamlessly across Android 8 (API 26) through Android 17 (API 37).
 */
class PlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()

        val renderersFactory = DefaultRenderersFactory(this).apply {
            // Use hardware/platform decoder when present; fall back seamlessly to FFmpeg for
            // ALAC, WMA, FLAC/Opus on older Android 8 phones, AC3/EAC3, etc.
            setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
        }

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val extractorsFactory = DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)

        val mediaSourceFactory = DefaultMediaSourceFactory(
            FlacRepairDataSourceFactory(this),
            extractorsFactory
        )

        val player = ExoPlayer.Builder(this, renderersFactory)
            .setMediaSourceFactory(mediaSourceFactory)
            .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()

        player.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                AudioEffectsBridge.attachAudioSession(audioSessionId)
            }
        })

        player.addAnalyticsListener(object : AnalyticsListener {
            override fun onAudioInputFormatChanged(
                eventTime: AnalyticsListener.EventTime,
                format: Format,
                decoderReuseEvaluation: androidx.media3.exoplayer.DecoderReuseEvaluation?
            ) {
                val sampleRateKhz = if (format.sampleRate > 0) "%.1f kHz".format(format.sampleRate / 1000f) else null
                val bitrateKbps = if (format.bitrate > 0) "${format.bitrate / 1000} kbps" else null
                val bits = when (format.pcmEncoding) {
                    C.ENCODING_PCM_24BIT -> "24-bit"
                    C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT -> "32-bit"
                    C.ENCODING_PCM_16BIT -> "16-bit"
                    else -> null
                }
                val summary = listOfNotNull(bits, sampleRateKhz, bitrateKbps).joinToString(" · ")
                AudioEffectsBridge.setDecoderInfo(summary.ifBlank { null })
            }
        })

        val sessionActivityIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(sessionActivityIntent)
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0 ||
            player.playbackState == Player.STATE_ENDED
        ) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        AudioEffectsBridge.releaseEqualizer()
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        super.onDestroy()
    }
}
