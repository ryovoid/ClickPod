package com.clickpod.player.data

import com.clickpod.player.model.AlbumGroup
import com.clickpod.player.model.ArtistGroup
import com.clickpod.player.model.Song

enum class SearchResultType(val label: String) {
    ARTIST("Artist"),
    ALBUM("Album"),
    SONG("Song")
}

data class SearchResultItem(
    val key: String,
    val type: SearchResultType,
    val title: String,
    val subtitle: String,
    val artUri: String? = null,
    val artist: ArtistGroup? = null,
    val album: AlbumGroup? = null,
    val song: Song? = null
)

/**
 * Pure search & ranking engine powering both Classic iPod wheel alphabet search
 * and Normal keyboard search.
 */
object SearchEngine {
    const val MAX_QUERY_LENGTH = 48

    /** Classic rotary picker contains strictly letters (A–Z) and digits (0–9). */
    val CLASSIC_PICKER_KEYS: List<String> = buildList {
        ('A'..'Z').forEach { add(it.toString()) }
        ('0'..'9').forEach { add(it.toString()) }
    }

    private val whitespaceRegex = Regex("""\s+""")

    /** Wraps wheel rotation cleanly around [CLASSIC_PICKER_KEYS]. */
    fun wrapPickerIndex(currentIndex: Int, delta: Int): Int {
        val size = CLASSIC_PICKER_KEYS.size
        return Math.floorMod(currentIndex + delta, size)
    }

    /** Appends a selected letter or digit to [currentQuery] within [MAX_QUERY_LENGTH]. */
    fun applyClassicKey(currentQuery: String, key: String): String =
        (currentQuery + key).take(MAX_QUERY_LENGTH)

    /**
     * Computes the next/previous letter-group boundary index in an alphabetically sorted list.
     * Forward jumps to the first item of the next initial; backward jumps to the first item
     * of the previous initial (classic iPod fast-scroll behavior).
     */
    fun findNextLetterIndex(initials: List<Char>, currentIndex: Int, direction: Int): Int {
        if (initials.isEmpty()) return 0
        val safeCurrent = currentIndex.coerceIn(0, initials.lastIndex)
        val currentChar = initials[safeCurrent]
        if (direction >= 0) {
            for (i in (safeCurrent + 1)..initials.lastIndex) {
                if (initials[i] != currentChar) return i
            }
            return initials.lastIndex
        } else {
            var prevGroupEnd = -1
            for (i in (safeCurrent - 1) downTo 0) {
                if (initials[i] != currentChar) {
                    prevGroupEnd = i
                    break
                }
            }
            if (prevGroupEnd < 0) return 0
            val prevChar = initials[prevGroupEnd]
            var start = prevGroupEnd
            while (start > 0 && initials[start - 1] == prevChar) {
                start--
            }
            return start
        }
    }

    /**
     * Searches artists, albums, and songs case-insensitively.
     * Single-character queries strictly match starting prefixes (so 'S' lists items starting
     * with 'S'). Multi-character queries match prefix -> word-boundary -> substring -> multi-token.
     * Results follow classic iPod ordering (Artists -> Albums -> Songs).
     */
    fun search(
        query: String,
        artists: List<ArtistGroup>,
        albums: List<AlbumGroup>,
        songs: List<Song>
    ): List<SearchResultItem> {
        val normalized = query.trim().lowercase()
        if (normalized.isEmpty()) return emptyList()
        val singleCharPrefixOnly = normalized.length == 1
        val tokens = normalized.split(whitespaceRegex).filter { it.isNotEmpty() }

        val matchedArtists = artists
            .mapNotNull { artist ->
                val rank = matchRank(artist.name, normalized, tokens, singleCharPrefixOnly)
                    ?: return@mapNotNull null
                rank to artist
            }
            .sortedWith(compareBy({ it.first }, { it.second.name.lowercase() }))
            .map { pair ->
                val artist = pair.second
                val albumLabel = if (artist.albums.size == 1) "1 album" else "${artist.albums.size} albums"
                val songLabel = if (artist.songs.size == 1) "1 song" else "${artist.songs.size} songs"
                SearchResultItem(
                    key = "ar_${artist.name.lowercase()}",
                    type = SearchResultType.ARTIST,
                    title = artist.name,
                    subtitle = "Artist · $albumLabel · $songLabel",
                    artUri = artist.albums.firstNotNullOfOrNull { it.albumArtUri },
                    artist = artist
                )
            }

        val matchedAlbums = albums
            .mapNotNull { album ->
                val rank = matchRank(album.name, normalized, tokens, singleCharPrefixOnly)
                    ?: if (!singleCharPrefixOnly && tokens.size > 1 && matchesAllTokens("${album.name} ${album.artist}", tokens)) 3 else null
                if (rank == null) return@mapNotNull null
                rank to album
            }
            .sortedWith(compareBy({ it.first }, { it.second.name.lowercase() }))
            .map { pair ->
                val album = pair.second
                SearchResultItem(
                    key = "al_${album.key}",
                    type = SearchResultType.ALBUM,
                    title = album.name,
                    subtitle = "Album · ${album.artist}",
                    artUri = album.albumArtUri,
                    album = album
                )
            }

        val matchedSongs = songs
            .mapNotNull { song ->
                val rank = matchRank(song.title, normalized, tokens, singleCharPrefixOnly)
                    ?: if (!singleCharPrefixOnly && matchesAllTokens("${song.title} ${song.artist} ${song.album}", tokens)) 3 else null
                if (rank == null) return@mapNotNull null
                rank to song
            }
            .sortedWith(compareBy({ it.first }, { it.second.title.lowercase() }))
            .map { pair ->
                val song = pair.second
                SearchResultItem(
                    key = "so_${song.contentUri}",
                    type = SearchResultType.SONG,
                    title = song.title,
                    subtitle = "${song.artist} · ${song.album}",
                    artUri = song.albumArtUri,
                    song = song
                )
            }

        return matchedArtists + matchedAlbums + matchedSongs
    }

    private fun matchRank(
        rawField: String,
        normalizedQuery: String,
        tokens: List<String>,
        prefixOnly: Boolean
    ): Int? {
        val field = rawField.lowercase()
        if (field.startsWith(normalizedQuery)) return 0
        if (prefixOnly) return null
        return when {
            hasWordPrefix(field, normalizedQuery) -> 1
            field.contains(normalizedQuery) -> 2
            tokens.size > 1 && matchesAllTokens(field, tokens) -> 3
            else -> null
        }
    }

    private fun hasWordPrefix(text: String, prefix: String): Boolean {
        var idx = text.indexOf(prefix)
        while (idx >= 0) {
            if (idx == 0 || !text[idx - 1].isLetterOrDigit()) return true
            idx = text.indexOf(prefix, idx + 1)
        }
        return false
    }

    private fun matchesAllTokens(text: String, tokens: List<String>): Boolean {
        val lower = text.lowercase()
        return tokens.all { lower.contains(it) }
    }
}
