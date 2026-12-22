package com.clickpod.player.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.clickpod.player.model.ClickerMode
import java.io.File
import java.io.FileOutputStream
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Provides zero-latency classic iPod Click Wheel feedback:
 *  - Procedurally synthesized 4ms damped piezo "tick" WAV loaded into SoundPool.
 *  - Crisp mechanical haptic detent using VibrationEffect across Android 8 (API 26) to Android 17 (API 37).
 */
class ClickFeedback(context: Context) {

    private val appContext = context.applicationContext
    private var soundPool: SoundPool? = null
    private var tickSoundId: Int = 0
    private var buttonSoundId: Int = 0
    private var tickLoaded = false
    private var buttonLoaded = false

    private val vibrator: Vibrator? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            appContext.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }.getOrNull()

    init {
        initSoundPool()
    }

    private fun initSoundPool() {
        runCatching {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            val pool = SoundPool.Builder()
                .setMaxStreams(4)
                .setAudioAttributes(attrs)
                .build()
            pool.setOnLoadCompleteListener { _, sampleId, status ->
                if (status == 0) {
                    if (sampleId == tickSoundId) tickLoaded = true
                    if (sampleId == buttonSoundId) buttonLoaded = true
                }
            }

            val tickFile = ensureClickWav(
                name = "pod_tick.wav",
                freqHz = 2850.0,
                durationMs = 5,
                decayRate = 950.0,
                amplitude = 0.55
            )
            val buttonFile = ensureClickWav(
                name = "pod_press.wav",
                freqHz = 1850.0,
                durationMs = 9,
                decayRate = 580.0,
                amplitude = 0.72
            )

            tickSoundId = pool.load(tickFile.absolutePath, 1)
            buttonSoundId = pool.load(buttonFile.absolutePath, 1)
            soundPool = pool
        }
    }

    fun wheelTick(clickerMode: ClickerMode, hapticsEnabled: Boolean) {
        if (clickerMode == ClickerMode.SPEAKER && tickLoaded) {
            soundPool?.play(tickSoundId, 0.35f, 0.35f, 1, 0, 1.0f)
        }
        if (hapticsEnabled) {
            vibrateTick(isStrong = false)
        }
    }

    fun buttonClick(clickerMode: ClickerMode, hapticsEnabled: Boolean) {
        if (clickerMode == ClickerMode.SPEAKER && buttonLoaded) {
            soundPool?.play(buttonSoundId, 0.42f, 0.42f, 1, 0, 1.0f)
        }
        if (hapticsEnabled) {
            vibrateTick(isStrong = true)
        }
    }

    fun holdLockedPulse(hapticsEnabled: Boolean) {
        if (hapticsEnabled) {
            runCatching {
                val vib = vibrator ?: return
                if (!vib.hasVibrator()) return
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    vib.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_DOUBLE_CLICK))
                } else {
                    vib.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 12, 35, 12), -1))
                }
            }
        }
    }

    private fun vibrateTick(isStrong: Boolean) {
        runCatching {
            val vib = vibrator ?: return
            if (!vib.hasVibrator()) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val effect = if (isStrong) VibrationEffect.EFFECT_CLICK else VibrationEffect.EFFECT_TICK
                vib.vibrate(VibrationEffect.createPredefined(effect))
            } else {
                val duration = if (isStrong) 12L else 7L
                val amplitude = if (isStrong) 120 else 75
                vib.vibrate(VibrationEffect.createOneShot(duration, amplitude))
            }
        }
    }

    private fun ensureClickWav(
        name: String,
        freqHz: Double,
        durationMs: Int,
        decayRate: Double,
        amplitude: Double
    ): File {
        val file = File(appContext.cacheDir, name)
        if (file.exists() && file.length() > 44L) return file

        val sampleRate = 44100
        val numSamples = (sampleRate * durationMs) / 1000
        val dataSize = numSamples * 2
        val pcm = ByteArray(dataSize)

        for (i in 0 until numSamples) {
            val t = i.toDouble() / sampleRate
            // Crisp transient burst + slight second harmonic simulates physical piezo dome click
            val envelope = exp(-decayRate * t)
            val wave = (sin(2.0 * PI * freqHz * t) * 0.72 + sin(2.0 * PI * freqHz * 1.9 * t) * 0.28)
            val sample = (wave * envelope * amplitude * Short.MAX_VALUE)
                .toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            pcm[i * 2] = (sample and 0xFF).toByte()
            pcm[i * 2 + 1] = ((sample shr 8) and 0xFF).toByte()
        }

        FileOutputStream(file).use { out ->
            out.write(buildWavHeader(dataSize, sampleRate, channels = 1, bitsPerSample = 16))
            out.write(pcm)
        }
        return file
    }

    private fun buildWavHeader(
        dataSize: Int,
        sampleRate: Int,
        channels: Int,
        bitsPerSample: Int
    ): ByteArray {
        val byteRate = sampleRate * channels * bitsPerSample / 8
        val blockAlign = channels * bitsPerSample / 8
        val totalDataLen = 36 + dataSize
        return ByteArray(44).also { h ->
            h[0] = 'R'.code.toByte(); h[1] = 'I'.code.toByte(); h[2] = 'F'.code.toByte(); h[3] = 'F'.code.toByte()
            writeIntLE(h, 4, totalDataLen)
            h[8] = 'W'.code.toByte(); h[9] = 'A'.code.toByte(); h[10] = 'V'.code.toByte(); h[11] = 'E'.code.toByte()
            h[12] = 'f'.code.toByte(); h[13] = 'm'.code.toByte(); h[14] = 't'.code.toByte(); h[15] = ' '.code.toByte()
            writeIntLE(h, 16, 16) // PCM chunk size
            writeShortLE(h, 20, 1) // AudioFormat = PCM
            writeShortLE(h, 22, channels)
            writeIntLE(h, 24, sampleRate)
            writeIntLE(h, 28, byteRate)
            writeShortLE(h, 32, blockAlign)
            writeShortLE(h, 34, bitsPerSample)
            h[36] = 'd'.code.toByte(); h[37] = 'a'.code.toByte(); h[38] = 't'.code.toByte(); h[39] = 'a'.code.toByte()
            writeIntLE(h, 40, dataSize)
        }
    }

    private fun writeIntLE(buf: ByteArray, offset: Int, value: Int) {
        buf[offset] = (value and 0xFF).toByte()
        buf[offset + 1] = ((value shr 8) and 0xFF).toByte()
        buf[offset + 2] = ((value shr 16) and 0xFF).toByte()
        buf[offset + 3] = ((value shr 24) and 0xFF).toByte()
    }

    private fun writeShortLE(buf: ByteArray, offset: Int, value: Int) {
        buf[offset] = (value and 0xFF).toByte()
        buf[offset + 1] = ((value shr 8) and 0xFF).toByte()
    }

    fun release() {
        runCatching { soundPool?.release() }
        soundPool = null
        tickLoaded = false
        buttonLoaded = false
    }
}
