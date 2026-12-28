package com.clickpod.player

import com.clickpod.player.audio.FlacHeaderHelper
import com.clickpod.player.data.LyricsParser
import com.clickpod.player.data.MusicRepository
import com.clickpod.player.data.RecordingFilter
import com.clickpod.player.data.SearchEngine
import com.clickpod.player.data.SearchResultType
import com.clickpod.player.model.AudioFormatHelper
import com.clickpod.player.model.Song
import com.clickpod.player.model.WheelButton
import com.clickpod.player.ui.components.WheelMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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

    @Test
    fun recordingFilter_catchesOemCallAndVoiceRecordings_keepsRealMusic() {
        // Recordings across OEMs and Android 12+ flag
        assertTrue(RecordingFilter.isCallOrVoiceRecording(true, "Music/", null, "Music", "Album", "track.m4a"))
        assertTrue(RecordingFilter.isCallOrVoiceRecording(false, "Recordings/Call recordings/", null, "Call recordings", "Call recordings", "Mom.m4a"))
        assertTrue(RecordingFilter.isCallOrVoiceRecording(false, "MIUI/sound_recorder/call_rec/", null, "call_rec", "call_rec", "001.mp3"))
        assertTrue(RecordingFilter.isCallOrVoiceRecording(false, "Voice Recorder/", null, "Voice Recorder", "Voice Recorder", "memo.m4a"))
        assertTrue(RecordingFilter.isCallOrVoiceRecording(false, "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Voice Notes/202651/", null, "202651", "202651", "PTT-20261222-WA0001.opus"))
        assertTrue(RecordingFilter.isCallOrVoiceRecording(false, null, "/storage/emulated/0/Music/REC_20261222_1020.wav", "Music", "Music", "REC_20261222_1020.wav"))

        // Real songs must NOT be filtered
        assertFalse(RecordingFilter.isCallOrVoiceRecording(false, "Download/", "/storage/emulated/0/Download/GOLDKID$ - Interlinked.flac", "Download", "Download", "GOLDKID$ - Interlinked.flac"))
        assertFalse(RecordingFilter.isCallOrVoiceRecording(false, "Music/Pop/", null, "Pop", "Kiss", "Call Me Maybe.mp3"))
        assertFalse(RecordingFilter.isCallOrVoiceRecording(false, "Music/Indie/", null, "Indie", "Live", "Recording Session.flac"))
        assertFalse(RecordingFilter.isCallOrVoiceRecording(false, "Music/", null, "Music", "Vinyl", "Record Store Day.mp3"))

        // System alerts always filtered
        assertTrue(RecordingFilter.isSystemAlertSound(false, true, false, "Music/", null))
        assertTrue(RecordingFilter.isSystemAlertSound(false, false, false, "Ringtones/", null))
    }

    @Test
    fun flacHeaderHelper_parsesPatchesAndEstimatesTotalSamples() {
        // Synthesize minimal 42-byte fLaC + STREAMINFO: 44100 Hz, 2 ch, 16-bit, fixed blockSize 4096, totalSamples = 0
        val header = ByteArray(42)
        header[0] = 'f'.code.toByte(); header[1] = 'L'.code.toByte()
        header[2] = 'a'.code.toByte(); header[3] = 'C'.code.toByte()
        header[4] = 0x80.toByte() // last=1, type=0 (STREAMINFO)
        header[7] = 34 // length = 34
        // minBlockSize = 4096 (0x1000), maxBlockSize = 4096 (0x1000)
        header[8] = 0x10; header[9] = 0x00
        header[10] = 0x10; header[11] = 0x00
        // 44100 = 0x0AC44 -> bytes 18..20 = 0x0A, 0xC4, 0x4_ ; ch-1=1 (001) ; bps-1=15 (01111)
        // byte20 = 0x40 | (1 << 1) | 0 = 0x42
        // byte21 = (15 << 4) | 0 = 0xF0
        header[18] = 0x0A
        header[19] = 0xC4.toByte()
        header[20] = 0x42
        header[21] = 0xF0.toByte()

        val info = FlacHeaderHelper.parseStreamInfo(header)
        assertNotNull(info)
        assertEquals(44100, info!!.sampleRate)
        assertEquals(2, info.channels)
        assertEquals(16, info.bitsPerSample)
        assertEquals(0L, info.totalSamples)
        assertTrue(info.isFixedBlockSize)

        // Patch totalSamples to 7_938_000 (180 seconds at 44100 Hz) and verify round-trip
        val patched = FlacHeaderHelper.buildPatchedTotalSampleBytes(header[21], 7_938_000L)
        System.arraycopy(patched, 0, header, 21, 5)
        val roundTrip = FlacHeaderHelper.parseStreamInfo(header)
        assertNotNull(roundTrip)
        assertEquals(16, roundTrip!!.bitsPerSample)
        assertEquals(7_938_000L, roundTrip.totalSamples)

        // Synthesize a valid fixed-blocksize FLAC frame header at frame #100 (4096 samples/frame -> 101*4096 = 413696 samples)
        // Sync: FF F8 | blockSize=4096 (0xC) + sr=44100 (0x9) => 0xC9 | stereo (0x1) + 16-bit (0x4) + res=0 => 0x18
        // UTF-8 coded frame #100 = 0x64
        val tail = ByteArray(16)
        tail[3] = 0xFF.toByte()
        tail[4] = 0xF8.toByte()
        tail[5] = 0xC9.toByte()
        tail[6] = 0x18
        tail[7] = 0x64
        tail[8] = FlacHeaderHelper.crc8(tail, 3, 8).toByte()

        val estimated = FlacHeaderHelper.estimateTotalSamplesFromTail(info, tail)
        assertEquals(413_696L, estimated)
    }

    @Test
    fun searchEngine_classicPicker_containsOnlyAlphanumericAndWraps() {
        val keys = SearchEngine.CLASSIC_PICKER_KEYS
        assertEquals(36, keys.size)
        assertEquals("A", keys.first())
        assertEquals("9", keys.last())
        assertTrue(keys.all { it.length == 1 && (it[0] in 'A'..'Z' || it[0] in '0'..'9') })

        val lastIdx = keys.lastIndex
        assertEquals(0, SearchEngine.wrapPickerIndex(0, 0))
        assertEquals(lastIdx, SearchEngine.wrapPickerIndex(0, -1))
        assertEquals(0, SearchEngine.wrapPickerIndex(lastIdx, 1))

        var query = ""
        query = SearchEngine.applyClassicKey(query, "D")
        query = SearchEngine.applyClassicKey(query, "A")
        query = SearchEngine.applyClassicKey(query, "F")
        query = SearchEngine.applyClassicKey(query, "5")
        assertEquals("DAF5", query)
        assertEquals(SearchEngine.MAX_QUERY_LENGTH, SearchEngine.applyClassicKey("A".repeat(SearchEngine.MAX_QUERY_LENGTH), "B").length)
    }

    @Test
    fun searchEngine_ranksAndGroupsArtistsAlbumsSongs() {
        val songs = listOf(
            sampleSong(1, "Midnight City", "M83", "Hurry Up"),
            sampleSong(2, "The Midnight Echo", "Aurora", "Night Tales"),
            sampleSong(3, "Starlight", "Muse", "Black Holes"),
            sampleSong(4, "Supermassive Black Hole", "Muse", "Black Holes"),
            sampleSong(5, "In the Middle of Nowhere", "Echoes", "Midnight Run")
        )
        val albums = MusicRepository.buildAlbums(songs)
        val artists = MusicRepository.buildArtists(albums, songs)

        assertTrue(SearchEngine.search("   ", artists, albums, songs).isEmpty())

        val midnight = SearchEngine.search("midnight", artists, albums, songs)
        assertEquals(SearchResultType.ALBUM, midnight.first().type)
        assertEquals("Midnight Run", midnight.first().title)
        val midnightSongs = midnight.filter { it.type == SearchResultType.SONG }.map { it.title }
        assertEquals(listOf("Midnight City", "The Midnight Echo", "In the Middle of Nowhere"), midnightSongs)

        val multiToken = SearchEngine.search("muse star", artists, albums, songs)
        assertEquals(1, multiToken.size)
        assertEquals("Starlight", multiToken.first().title)
        assertEquals(SearchResultType.SONG, multiToken.first().type)

        val artistMatch = SearchEngine.search("mu", artists, albums, songs)
        assertEquals(SearchResultType.ARTIST, artistMatch.first().type)
        assertEquals("Muse", artistMatch.first().title)
    }

    @Test
    fun searchEngine_singleCharMatchesStartingPrefixOnly() {
        val songs = listOf(
            sampleSong(1, "Starlight", "Muse", "Black Holes"),
            sampleSong(2, "Shivers", "Ed Sheeran", "Equals"),
            sampleSong(3, "Kiss", "Prince", "Parade"),
            sampleSong(4, "The Scientist", "Coldplay", "Rush")
        )
        val albums = MusicRepository.buildAlbums(songs)
        val artists = MusicRepository.buildArtists(albums, songs)

        val singleS = SearchEngine.search("s", artists, albums, songs)
        assertEquals(listOf("Shivers", "Starlight"), singleS.map { it.title })
    }

    @Test
    fun searchEngine_findNextLetterIndex_jumpsForwardAndBackwardByGroup() {
        val initials = listOf('A', 'A', 'B', 'M', 'M', 'M', 'S', 'S', 'Z')
        // Forward jumps to the first entry of the next initial
        assertEquals(2, SearchEngine.findNextLetterIndex(initials, 0, +1))
        assertEquals(2, SearchEngine.findNextLetterIndex(initials, 1, +1))
        assertEquals(3, SearchEngine.findNextLetterIndex(initials, 2, +1))
        assertEquals(6, SearchEngine.findNextLetterIndex(initials, 4, +1))
        assertEquals(8, SearchEngine.findNextLetterIndex(initials, 8, +1))

        // Backward jumps to the first entry of the previous initial
        assertEquals(0, SearchEngine.findNextLetterIndex(initials, 0, -1))
        assertEquals(0, SearchEngine.findNextLetterIndex(initials, 2, -1))
        assertEquals(3, SearchEngine.findNextLetterIndex(initials, 6, -1))
        assertEquals(6, SearchEngine.findNextLetterIndex(initials, 8, -1))
    }

    private fun sampleSong(id: Long, title: String, artist: String, album: String) = Song(
        id = id,
        contentUri = "content://test/$id",
        title = title,
        artist = artist,
        album = album,
        albumId = id,
        genre = "Electronic",
        durationMs = 180_000L,
        trackNumber = 1,
        year = 2024,
        dateAddedSec = id,
        sizeBytes = 5_000_000L,
        mimeType = "audio/mpeg",
        formatLabel = "MP3",
        bitrateKbps = 320,
        sampleRateHz = 44100,
        albumArtUri = null,
        filePath = null
    )
}
