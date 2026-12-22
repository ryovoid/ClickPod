package com.clickpod.player

import com.clickpod.player.data.LyricsParser
import com.clickpod.player.model.AudioFormatHelper
import com.clickpod.player.model.WheelButton
import com.clickpod.player.ui.components.WheelMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ClickPodUnitTests {

    @Test
    fun wheelMath_shortestAngleDelta_handlesWrapAround() {
        assertEquals(4f, WheelMath.shortestAngleDelta(358f, 2f), 0.001f)
        assertEquals(-4f, WheelMath.shortestAngleDelta(2f, 358f), 0.001f)
        assertEquals(90f, WheelMath.shortestAngleDelta(270f, 0f), 0.001f)
        assertEquals(-90f, WheelMath.shortestAngleDelta(0f, 270f), 0.001f)
    }

    @Test
    fun wheelMath_hitTestZone_identifiesAllFiveButtons() {
        val r = 100f
        assertEquals(WheelButton.CENTER, WheelMath.hitTestZone(0f, 0f, r))
        assertEquals(WheelButton.CENTER, WheelMath.hitTestZone(20f, -15f, r))
        assertEquals(WheelButton.MENU, WheelMath.hitTestZone(0f, -75f, r))
        assertEquals(WheelButton.PLAY_PAUSE, WheelMath.hitTestZone(0f, 75f, r))
        assertEquals(WheelButton.PREV, WheelMath.hitTestZone(-75f, 0f, r))
        assertEquals(WheelButton.NEXT, WheelMath.hitTestZone(75f, 0f, r))
        assertEquals(null, WheelMath.hitTestZone(150f, 0f, r))
    }

    @Test
    fun audioFormatHelper_detectsExpectedFormats() {
        assertEquals("FLAC", AudioFormatHelper.detectFormatLabel("audio/flac", "track.flac"))
        assertEquals("OGG", AudioFormatHelper.detectFormatLabel("audio/ogg", "track.ogg"))
        assertEquals("OPUS", AudioFormatHelper.detectFormatLabel(null, "podcast.opus"))
        assertEquals("WAV", AudioFormatHelper.detectFormatLabel("audio/x-wav", "master.wav"))
        assertEquals("MP3", AudioFormatHelper.detectFormatLabel("audio/mpeg", "song.mp3"))
        assertEquals("ALAC", AudioFormatHelper.detectFormatLabel(null, "lossless.alac"))
        assertEquals("WMA", AudioFormatHelper.detectFormatLabel("audio/x-ms-wma", "old.wma"))
        assertTrue(AudioFormatHelper.isSupportedAudio(null, "demo.flac"))
        assertTrue(AudioFormatHelper.isSupportedAudio(null, "demo.ogg"))
        assertTrue(AudioFormatHelper.isSupportedAudio(null, "demo.wav"))
        assertFalse(AudioFormatHelper.isSupportedAudio("image/jpeg", "cover.jpg"))
    }

    @Test
    fun audioFormatHelper_formatsDurationProperly() {
        assertEquals("0:00", AudioFormatHelper.formatDuration(0L))
        assertEquals("3:07", AudioFormatHelper.formatDuration(187_000L))
        assertEquals("1:02:05", AudioFormatHelper.formatDuration(3_725_000L))
    }

    @Test
    fun lyricsParser_stripsLrcMetadataAndTimestamps() {
        val raw = """
            [ar:Test Artist]
            [ti:Test Song]
            [00:12.40]Hello old friend
            [01:05.00]Spinning the click wheel
        """.trimIndent()
        val expected = "Hello old friend\nSpinning the click wheel"
        assertEquals(expected, LyricsParser.stripLrcTimestamps(raw))
    }
}
