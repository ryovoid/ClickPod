package com.clickpod.player.model

import kotlinx.serialization.Serializable

/**
 * Represents a single local audio track discovered from MediaStore or a SAF folder.
 */
data class Song(
    val id: Long,
    val contentUri: String,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long,
    val genre: String,
    val durationMs: Long,
    val trackNumber: Int,
    val year: Int,
    val dateAddedSec: Long,
    val sizeBytes: Long,
    val mimeType: String,
    val formatLabel: String,
    val bitrateKbps: Int,
    val sampleRateHz: Int,
    val albumArtUri: String?,
    val filePath: String?,
    val rating: Int = 0,
    val playCount: Int = 0,
    val lastPlayedMs: Long = 0L
) {
    val sortInitial: Char
        get() {
            val ch = title.trim().firstOrNull()?.uppercaseChar() ?: '#'
            return if (ch in 'A'..'Z') ch else '#'
        }

    val artistInitial: Char
        get() {
            val ch = artist.trim().firstOrNull()?.uppercaseChar() ?: '#'
            return if (ch in 'A'..'Z') ch else '#'
        }
}

data class AlbumGroup(
    val key: String,
    val name: String,
    val artist: String,
    val albumArtUri: String?,
    val year: Int,
    val songs: List<Song>
) {
    val sortInitial: Char
        get() {
            val ch = name.trim().firstOrNull()?.uppercaseChar() ?: '#'
            return if (ch in 'A'..'Z') ch else '#'
        }
}

data class ArtistGroup(
    val name: String,
    val albums: List<AlbumGroup>,
    val songs: List<Song>
) {
    val sortInitial: Char
        get() {
            val ch = name.trim().firstOrNull()?.uppercaseChar() ?: '#'
            return if (ch in 'A'..'Z') ch else '#'
        }
}

@Serializable
enum class PodThemeMode(val label: String) {
    DARK_CHARCOAL("Dark Charcoal"),
    CLASSIC_SILVER("Classic Silver")
}

@Serializable
enum class PodAccentColor(val label: String) {
    CLASSIC_BLUE("Classic Blue"),
    GRAPHITE("Graphite"),
    AMBER_RETRO("Amber"),
    CRIMSON_U2("Crimson"),
    EMERALD("Emerald")
}

@Serializable
enum class PodLayoutMode(val label: String) {
    SPLIT_SCREEN("Split Screen"),
    FULL_SCREEN("Full Screen")
}

@Serializable
enum class WheelSpeed(val label: String, val degreesPerTick: Float) {
    SLOW("Slow", 18f),
    NORMAL("Normal", 13.5f),
    FAST("Fast", 9.5f)
}

@Serializable
enum class SearchMode(val label: String) {
    CLASSIC("Classic Wheel"),
    NORMAL("Normal")
}

enum class SearchFocus {
    PICKER,
    RESULTS
}

@Serializable
enum class ClickerMode(val label: String) {
    SPEAKER("Speaker"),
    OFF("Off")
}

@Serializable
enum class PodEqPreset(val label: String) {
    OFF("Off"),
    ACOUSTIC("Acoustic"),
    BASS_BOOSTER("Bass Booster"),
    CLASSICAL("Classical"),
    ELECTRONIC("Electronic"),
    HIP_HOP("Hip-Hop"),
    JAZZ("Jazz"),
    POP("Pop"),
    ROCK("Rock"),
    VOCAL_BOOSTER("Vocal Booster")
}

@Serializable
enum class PodRepeatMode(val label: String) {
    OFF("Off"),
    ONE("One"),
    ALL("All")
}

@Serializable
enum class SleepTimerOption(val label: String, val minutes: Int) {
    OFF("Off", 0),
    MIN_15("15 min", 15),
    MIN_30("30 min", 30),
    MIN_60("60 min", 60),
    MIN_90("90 min", 90),
    MIN_120("120 min", 120)
}

@Serializable
enum class BacklightLevel(val label: String, val dimAlpha: Float) {
    HIGH("100%", 0f),
    MEDIUM("75%", 0.22f),
    LOW("50%", 0.42f)
}

@Serializable
data class PodSettings(
    val themeMode: PodThemeMode = PodThemeMode.DARK_CHARCOAL,
    val accentColor: PodAccentColor = PodAccentColor.CLASSIC_BLUE,
    val layoutMode: PodLayoutMode = PodLayoutMode.SPLIT_SCREEN,
    val clickerMode: ClickerMode = ClickerMode.SPEAKER,
    val hapticsEnabled: Boolean = true,
    val wheelSpeed: WheelSpeed = WheelSpeed.NORMAL,
    val searchMode: SearchMode = SearchMode.CLASSIC,
    val eqPreset: PodEqPreset = PodEqPreset.OFF,
    val shuffleEnabled: Boolean = false,
    val repeatMode: PodRepeatMode = PodRepeatMode.OFF,
    val backlightLevel: BacklightLevel = BacklightLevel.HIGH,
    val showRecordings: Boolean = false,
    val safFolderUris: List<String> = emptyList()
)

@Serializable
data class UserSongMeta(
    val rating: Int = 0,
    val playCount: Int = 0,
    val lastPlayedMs: Long = 0L
)

@Serializable
data class PersistedLibraryState(
    val settings: PodSettings = PodSettings(),
    val onTheGoIds: List<Long> = emptyList(),
    val songMeta: Map<String, UserSongMeta> = emptyMap()
)

/**
 * Interactive modes toggled by pressing the Center button while on Now Playing.
 */
enum class NowPlayingWheelMode {
    VOLUME,
    SCRUB,
    RATING,
    LYRICS
}

enum class WheelButton {
    MENU,
    NEXT,
    PLAY_PAUSE,
    PREV,
    CENTER
}

enum class MenuRowAction {
    OPEN_MUSIC,
    OPEN_COVER_FLOW,
    OPEN_PLAYLISTS,
    OPEN_ARTISTS,
    OPEN_ALBUMS,
    OPEN_SONGS,
    OPEN_GENRES,
    OPEN_NOW_PLAYING,
    OPEN_SEARCH,
    SHUFFLE_ALL,
    OPEN_SETTINGS,
    OPEN_ON_THE_GO,
    OPEN_TOP_RATED,
    OPEN_MOST_PLAYED,
    OPEN_RECENTLY_PLAYED,
    OPEN_RECENTLY_ADDED,
    OPEN_ARTIST,
    OPEN_ALBUM,
    OPEN_GENRE,
    PLAY_SONG,
    CLEAR_ON_THE_GO
}

data class MenuRowItem(
    val title: String,
    val subtitle: String? = null,
    val trailingValue: String? = null,
    val showChevron: Boolean = true,
    val isPlayingHere: Boolean = false,
    val previewKey: String = title,
    val previewArtUri: String? = null,
    val action: MenuRowAction,
    val song: Song? = null,
    val refName: String = ""
)

/**
 * Navigation stack entries representing pure iPod Classic screens.
 */
sealed interface PodDestination {
    val title: String

    data object Home : PodDestination {
        override val title = "iPod"
    }

    data object Music : PodDestination {
        override val title = "Music"
    }

    data object Playlists : PodDestination {
        override val title = "Playlists"
    }

    data class PlaylistSongs(val playlistId: String, override val title: String) : PodDestination

    data object Artists : PodDestination {
        override val title = "Artists"
    }

    data class ArtistAlbums(val artistName: String) : PodDestination {
        override val title = artistName
    }

    data object Albums : PodDestination {
        override val title = "Albums"
    }

    data class AlbumSongs(val albumKey: String, override val title: String) : PodDestination

    data object Songs : PodDestination {
        override val title = "Songs"
    }

    data object Genres : PodDestination {
        override val title = "Genres"
    }

    data class GenreSongs(val genreName: String) : PodDestination {
        override val title = genreName
    }

    data object CoverFlow : PodDestination {
        override val title = "Cover Flow"
    }

    data object Search : PodDestination {
        override val title = "Search"
    }

    data object NowPlaying : PodDestination {
        override val title = "Now Playing"
    }

    data object Settings : PodDestination {
        override val title = "Settings"
    }

    data object About : PodDestination {
        override val title = "About"
    }
}

data class PodNavEntry(
    val destination: PodDestination,
    val selectedIndex: Int = 0
)

data class PlaybackUiState(
    val currentSong: Song? = null,
    val queue: List<Song> = emptyList(),
    val queueIndex: Int = -1,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val volumeFraction: Float = 0.5f,
    val shuffleEnabled: Boolean = false,
    val repeatMode: PodRepeatMode = PodRepeatMode.OFF,
    val sleepTimerOption: SleepTimerOption = SleepTimerOption.OFF,
    val sleepTimerRemainingSec: Int = 0,
    val activeDecoderInfo: String? = null
)

data class PodUiState(
    val hasAudioPermission: Boolean = false,
    val isScanning: Boolean = false,
    val songs: List<Song> = emptyList(),
    val albums: List<AlbumGroup> = emptyList(),
    val artists: List<ArtistGroup> = emptyList(),
    val genres: List<String> = emptyList(),
    val onTheGoIds: List<Long> = emptyList(),
    val settings: PodSettings = PodSettings(),
    val navStack: List<PodNavEntry> = listOf(PodNavEntry(PodDestination.Home, 0)),
    val navDirection: Int = 1, // +1 push (slide left), -1 pop (slide right)
    val playback: PlaybackUiState = PlaybackUiState(),
    val nowPlayingWheelMode: NowPlayingWheelMode = NowPlayingWheelMode.SCRUB,
    val showVolumeOverlay: Boolean = false,
    val lyricsText: String? = null,
    val lyricsScrollIndex: Int = 0,
    val coverFlowIndex: Int = 0,
    val coverFlowFlippedAlbum: AlbumGroup? = null,
    val coverFlowTrackIndex: Int = 0,
    val searchQuery: String = "",
    val searchFocus: SearchFocus = SearchFocus.PICKER,
    val searchPickerIndex: Int = 0,
    val searchResultIndex: Int = 0,
    val fastScrollLetter: Char? = null,
    val listLetterHint: Char? = null,
    val isHoldLocked: Boolean = false,
    val holdPulseToken: Int = 0,
    val isSleeping: Boolean = false,
    val toastMessage: String? = null,
    val batteryPercent: Int = 100,
    val isCharging: Boolean = false,
    val eqSupported: Boolean = true
) {
    val currentEntry: PodNavEntry
        get() = navStack.last()

    val currentDestination: PodDestination
        get() = currentEntry.destination
}

object AudioFormatHelper {
    val SUPPORTED_EXTENSIONS = setOf(
        "mp3", "flac", "ogg", "oga", "opus", "wav", "wave",
        "m4a", "aac", "mp4", "alac", "aif", "aiff", "aifc",
        "wma", "ape", "wv", "mka", "webm", "amr", "3gp", "mp2", "caf"
    )

    fun detectFormatLabel(mimeType: String?, fileNameOrPath: String?): String {
        val ext = fileNameOrPath
            ?.substringAfterLast('.', "")
            ?.substringBefore('?')
            ?.lowercase()
            .orEmpty()
        return when {
            ext == "flac" || mimeType?.contains("flac", ignoreCase = true) == true -> "FLAC"
            ext == "alac" || mimeType?.contains("alac", ignoreCase = true) == true -> "ALAC"
            ext == "wav" || ext == "wave" || mimeType?.contains("wav", ignoreCase = true) == true -> "WAV"
            ext == "aif" || ext == "aiff" || ext == "aifc" || mimeType?.contains("aiff", ignoreCase = true) == true -> "AIFF"
            ext == "opus" || mimeType?.contains("opus", ignoreCase = true) == true -> "OPUS"
            ext == "ogg" || ext == "oga" || mimeType?.contains("ogg", ignoreCase = true) == true ||
                mimeType?.contains("vorbis", ignoreCase = true) == true -> "OGG"
            ext == "mp3" || mimeType?.equals("audio/mpeg", ignoreCase = true) == true -> "MP3"
            ext == "m4a" || ext == "aac" || mimeType?.contains("aac", ignoreCase = true) == true ||
                mimeType?.contains("mp4a", ignoreCase = true) == true -> "AAC"
            ext == "wma" || mimeType?.contains("wma", ignoreCase = true) == true ||
                mimeType?.contains("ms-wma", ignoreCase = true) == true -> "WMA"
            ext == "ape" || mimeType?.contains("ape", ignoreCase = true) == true -> "APE"
            ext == "wv" || mimeType?.contains("wavpack", ignoreCase = true) == true -> "WV"
            ext == "mka" || mimeType?.contains("matroska", ignoreCase = true) == true -> "MKA"
            ext == "webm" || mimeType?.contains("webm", ignoreCase = true) == true -> "WEBM"
            ext == "amr" || mimeType?.contains("amr", ignoreCase = true) == true -> "AMR"
            ext.isNotBlank() -> ext.uppercase().take(4)
            else -> "AUDIO"
        }
    }

    fun isSupportedAudio(mimeType: String?, displayNameOrPath: String?): Boolean {
        if (mimeType?.startsWith("audio/", ignoreCase = true) == true) return true
        val ext = displayNameOrPath?.substringAfterLast('.', "")?.lowercase().orEmpty()
        return ext in SUPPORTED_EXTENSIONS
    }

    fun formatDuration(ms: Long): String {
        val totalSec = (ms.coerceAtLeast(0L) / 1000L).toInt()
        val hours = totalSec / 3600
        val minutes = (totalSec % 3600) / 60
        val seconds = totalSec % 60
        return if (hours > 0) {
            "%d:%02d:%02d".format(hours, minutes, seconds)
        } else {
            "%d:%02d".format(minutes, seconds)
        }
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 MB"
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 1024.0) "%.2f GB".format(mb / 1024.0) else "%.1f MB".format(mb)
    }
}
