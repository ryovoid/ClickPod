package com.clickpod.player.data

import android.content.ContentUris
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import com.clickpod.player.model.AlbumGroup
import com.clickpod.player.model.ArtistGroup
import com.clickpod.player.model.AudioFormatHelper
import com.clickpod.player.model.Song
import com.clickpod.player.model.UserSongMeta
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Scans device audio across Android 8 (API 26) through Android 17 (API 37).
 * Intentionally accepts broad audio formats (MP3, FLAC, OGG, OPUS, WAV, M4A/AAC, ALAC, AIFF,
 * WMA, APE, WavPack, MKA, WEBM, AMR) even when MediaStore fails to set IS_MUSIC = 1.
 */
class MusicRepository(private val context: Context) {

    private val albumArtBaseUri = Uri.parse("content://media/external/audio/albumart")

    suspend fun scanLibrary(
        safFolderUris: List<String>,
        metaMap: Map<String, UserSongMeta>,
        includeRecordings: Boolean = false
    ): List<Song> = withContext(Dispatchers.IO) {
        val seenUris = HashSet<String>()
        val result = ArrayList<Song>()

        // 1. MediaStore broad scan
        result += queryMediaStore(seenUris, metaMap, includeRecordings)

        // 2. Optional user-added SAF folders (for FLAC/WAV/WMA stored outside indexed media dirs)
        safFolderUris.forEach { treeUriString ->
            runCatching {
                val treeUri = Uri.parse(treeUriString)
                result += scanSafTree(treeUri, seenUris, metaMap)
            }
        }

        result.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })
    }

    /** Lightweight integer-only MediaStore change signature for zero-jank auto-detection. */
    data class MediaStoreSignature(
        val count: Int,
        val maxId: Long,
        val maxDateAddedSec: Long,
        val maxDateModifiedSec: Long,
        val idChecksum: Long
    )

    suspend fun computeMediaStoreSignature(): MediaStoreSignature = withContext(Dispatchers.IO) {
        val collection = audioCollectionUri()
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.DATE_MODIFIED
        )
        var count = 0
        var maxId = 0L
        var maxAdded = 0L
        var maxModified = 0L
        var checksum = 0L

        runCatching {
            context.contentResolver.query(collection, projection, null, null, null)?.use { cursor ->
                val idCol = cursor.getColumnIndex(MediaStore.Audio.Media._ID)
                val addedCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_ADDED)
                val modCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_MODIFIED)
                while (cursor.moveToNext()) {
                    count++
                    val id = if (idCol >= 0) cursor.getLong(idCol) else 0L
                    val added = if (addedCol >= 0) cursor.getLong(addedCol) else 0L
                    val mod = if (modCol >= 0) cursor.getLong(modCol) else 0L
                    if (id > maxId) maxId = id
                    if (added > maxAdded) maxAdded = added
                    if (mod > maxModified) maxModified = mod
                    checksum = checksum xor (id * 31L + mod)
                }
            }
        }
        MediaStoreSignature(
            count = count,
            maxId = maxId,
            maxDateAddedSec = maxAdded,
            maxDateModifiedSec = maxModified,
            idChecksum = checksum
        )
    }

    private fun queryMediaStore(
        seenUris: MutableSet<String>,
        metaMap: Map<String, UserSongMeta>,
        includeRecordings: Boolean
    ): List<Song> {
        val collection = audioCollectionUri()

        val projection = buildList {
            add(MediaStore.Audio.Media._ID)
            add(MediaStore.Audio.Media.TITLE)
            add(MediaStore.Audio.Media.DISPLAY_NAME)
            add(MediaStore.Audio.Media.ARTIST)
            add(MediaStore.Audio.Media.ALBUM)
            add(MediaStore.Audio.Media.ALBUM_ID)
            add(MediaStore.Audio.Media.DURATION)
            add(MediaStore.Audio.Media.TRACK)
            add(MediaStore.Audio.Media.YEAR)
            add(MediaStore.Audio.Media.DATE_ADDED)
            add(MediaStore.Audio.Media.SIZE)
            add(MediaStore.Audio.Media.MIME_TYPE)
            add(MediaStore.Audio.Media.IS_MUSIC)
            add(MediaStore.Audio.Media.IS_RINGTONE)
            add(MediaStore.Audio.Media.IS_NOTIFICATION)
            add(MediaStore.Audio.Media.IS_ALARM)
            // Keep DATA for OEM recording folder detection across Android 8–17 (read-only)
            @Suppress("DEPRECATION")
            add(MediaStore.Audio.Media.DATA)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Audio.Media.RELATIVE_PATH)
                add(MediaStore.Audio.Media.BUCKET_DISPLAY_NAME)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                add(MediaStore.Audio.Media.GENRE)
                add(MediaStore.Audio.Media.BITRATE)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(MediaStore.Audio.Media.IS_RECORDING)
            }
        }.toTypedArray()

        val songs = ArrayList<Song>()
        runCatching {
            context.contentResolver.query(
                collection,
                projection,
                null,
                null,
                "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val displayCol = cursor.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME)
                val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                val albumIdCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
                val durationCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val trackCol = cursor.getColumnIndex(MediaStore.Audio.Media.TRACK)
                val yearCol = cursor.getColumnIndex(MediaStore.Audio.Media.YEAR)
                val addedCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_ADDED)
                val sizeCol = cursor.getColumnIndex(MediaStore.Audio.Media.SIZE)
                val mimeCol = cursor.getColumnIndex(MediaStore.Audio.Media.MIME_TYPE)
                val isMusicCol = cursor.getColumnIndex(MediaStore.Audio.Media.IS_MUSIC)
                val isRingtoneCol = cursor.getColumnIndex(MediaStore.Audio.Media.IS_RINGTONE)
                val isNotificationCol = cursor.getColumnIndex(MediaStore.Audio.Media.IS_NOTIFICATION)
                val isAlarmCol = cursor.getColumnIndex(MediaStore.Audio.Media.IS_ALARM)
                @Suppress("DEPRECATION")
                val dataCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
                val relPathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH)
                } else -1
                val bucketCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Audio.Media.BUCKET_DISPLAY_NAME)
                } else -1
                val genreCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    cursor.getColumnIndex(MediaStore.Audio.Media.GENRE)
                } else -1
                val bitrateCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    cursor.getColumnIndex(MediaStore.Audio.Media.BITRATE)
                } else -1
                val isRecordingCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    cursor.getColumnIndex(MediaStore.Audio.Media.IS_RECORDING)
                } else -1

                while (cursor.moveToNext()) {
                    val displayName = if (displayCol >= 0) cursor.getString(displayCol) else null
                    val mimeType = if (mimeCol >= 0) cursor.getString(mimeCol) else null
                    val isMusic = if (isMusicCol >= 0) cursor.getInt(isMusicCol) != 0 else false
                    val isRingtone = if (isRingtoneCol >= 0) cursor.getInt(isRingtoneCol) != 0 else false
                    val isNotification = if (isNotificationCol >= 0) cursor.getInt(isNotificationCol) != 0 else false
                    val isAlarm = if (isAlarmCol >= 0) cursor.getInt(isAlarmCol) != 0 else false
                    val isRecordingFlag = if (isRecordingCol >= 0) cursor.getInt(isRecordingCol) != 0 else false
                    val durationMs = cursor.getLong(durationCol).coerceAtLeast(0L)
                    val path = if (dataCol >= 0) cursor.getString(dataCol) else null
                    val relPath = if (relPathCol >= 0) cursor.getString(relPathCol) else null
                    val bucketName = if (bucketCol >= 0) cursor.getString(bucketCol) else null
                    val rawAlbum = cursor.getString(albumCol)?.trim()

                    // Accept music OR any supported audio extension (skips tiny <3s UI clicks)
                    val supported = AudioFormatHelper.isSupportedAudio(mimeType, displayName ?: path)
                    if (!supported) continue
                    if (!isMusic && durationMs in 1L..2_999L) continue
                    if (RecordingFilter.isSystemAlertSound(isRingtone, isNotification, isAlarm, relPath, path)) {
                        continue
                    }

                    // Filter call & phone audio recordings unless Settings -> Recordings is turned On
                    if (!includeRecordings && RecordingFilter.isCallOrVoiceRecording(
                            isRecordingFlag = isRecordingFlag,
                            relativePath = relPath,
                            fullPath = path,
                            bucketName = bucketName,
                            albumName = rawAlbum,
                            displayName = displayName
                        )
                    ) {
                        continue
                    }

                    val id = cursor.getLong(idCol)
                    val contentUri = ContentUris.withAppendedId(collection, id).toString()
                    if (!seenUris.add(contentUri)) continue

                    val rawTitle = cursor.getString(titleCol)?.trim()
                    val title = if (!rawTitle.isNullOrBlank() && rawTitle != "<unknown>") {
                        rawTitle
                    } else {
                        displayName?.substringBeforeLast('.')?.ifBlank { "Track $id" } ?: "Track $id"
                    }

                    val artist = cursor.getString(artistCol)?.trim()
                        ?.takeIf { it.isNotBlank() && it != "<unknown>" } ?: "Unknown Artist"
                    val album = rawAlbum?.takeIf { it.isNotBlank() && it != "<unknown>" } ?: "Unknown Album"
                    val albumId = cursor.getLong(albumIdCol)
                    val trackRaw = if (trackCol >= 0) cursor.getInt(trackCol) else 0
                    val trackNumber = if (trackRaw >= 1000) trackRaw % 1000 else trackRaw
                    val year = if (yearCol >= 0) cursor.getInt(yearCol).coerceAtLeast(0) else 0
                    val addedSec = if (addedCol >= 0) cursor.getLong(addedCol).coerceAtLeast(0L) else 0L
                    val sizeBytes = if (sizeCol >= 0) cursor.getLong(sizeCol).coerceAtLeast(0L) else 0L
                    val genre = if (genreCol >= 0) {
                        cursor.getString(genreCol)?.trim()?.takeIf { it.isNotBlank() } ?: "Unknown Genre"
                    } else "Music"
                    val bitrateBps = if (bitrateCol >= 0) cursor.getInt(bitrateCol).coerceAtLeast(0) else 0
                    val bitrateKbps = if (bitrateBps > 0) {
                        bitrateBps / 1000
                    } else if (durationMs > 0L && sizeBytes > 0L) {
                        ((sizeBytes * 8L) / durationMs).toInt()
                    } else 0

                    val artUri = if (albumId > 0L) {
                        ContentUris.withAppendedId(albumArtBaseUri, albumId).toString()
                    } else null

                    val meta = metaMap[contentUri]
                    songs += Song(
                        id = id,
                        contentUri = contentUri,
                        title = title,
                        artist = artist,
                        album = album,
                        albumId = albumId,
                        genre = genre,
                        durationMs = durationMs,
                        trackNumber = trackNumber,
                        year = year,
                        dateAddedSec = addedSec,
                        sizeBytes = sizeBytes,
                        mimeType = mimeType.orEmpty(),
                        formatLabel = AudioFormatHelper.detectFormatLabel(mimeType, displayName ?: path),
                        bitrateKbps = bitrateKbps,
                        sampleRateHz = 0,
                        albumArtUri = artUri,
                        filePath = path,
                        rating = meta?.rating ?: 0,
                        playCount = meta?.playCount ?: 0,
                        lastPlayedMs = meta?.lastPlayedMs ?: 0L
                    )
                }
            }
        }
        return songs
    }

    private fun scanSafTree(
        treeUri: Uri,
        seenUris: MutableSet<String>,
        metaMap: Map<String, UserSongMeta>
    ): List<Song> {
        val songs = ArrayList<Song>()
        val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val queue = ArrayDeque<String>()
        queue.add(rootDocId)

        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE
        )

        var visitedDirs = 0
        while (queue.isNotEmpty() && visitedDirs < 100 && songs.size < 1000) {
            val dirId = queue.removeFirst()
            visitedDirs++
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, dirId)
            runCatching {
                context.contentResolver.query(childrenUri, projection, null, null, null)?.use { c ->
                    while (c.moveToNext()) {
                        val docId = c.getString(0) ?: continue
                        val name = c.getString(1) ?: continue
                        val mime = c.getString(2)
                        val size = c.getLong(3).coerceAtLeast(0L)

                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                            queue.add(docId)
                            continue
                        }
                        if (!AudioFormatHelper.isSupportedAudio(mime, name)) continue

                        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                        val uriStr = docUri.toString()
                        if (!seenUris.add(uriStr)) continue

                        val extracted = extractSafMetadata(docUri, name, mime, size)
                        val meta = metaMap[uriStr]
                        songs += extracted.copy(
                            rating = meta?.rating ?: 0,
                            playCount = meta?.playCount ?: 0,
                            lastPlayedMs = meta?.lastPlayedMs ?: 0L
                        )
                    }
                }
            }
        }
        return songs
    }

    private fun extractSafMetadata(uri: Uri, name: String, mime: String?, sizeBytes: Long): Song {
        var title = name.substringBeforeLast('.')
        var artist = "Unknown Artist"
        var album = "Folder Audio"
        var genre = "Music"
        var durationMs = 0L
        var track = 0
        var year = 0
        var bitrateKbps = 0
        var sampleRateHz = 0

        val retriever = MediaMetadataRetriever()
        runCatching {
            retriever.setDataSource(context, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                ?.trim()?.takeIf { it.isNotBlank() }?.let { title = it }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                ?.trim()?.takeIf { it.isNotBlank() }?.let { artist = it }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
                ?.trim()?.takeIf { it.isNotBlank() }?.let { album = it }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE)
                ?.trim()?.takeIf { it.isNotBlank() }?.let { genre = it }
            durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
            track = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER)
                ?.substringBefore('/')?.toIntOrNull() ?: 0
            year = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_YEAR)
                ?.take(4)?.toIntOrNull() ?: 0
            val bps = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)
                ?.toIntOrNull() ?: 0
            bitrateKbps = if (bps > 0) bps / 1000 else if (durationMs > 0L) ((sizeBytes * 8L) / durationMs).toInt() else 0
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                sampleRateHz = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_SAMPLERATE)
                    ?.toIntOrNull() ?: 0
            }
        }
        runCatching { retriever.release() }

        return Song(
            id = (uri.toString().hashCode().toLong() and 0x7FFFFFFFL) + 1_000_000_000L,
            contentUri = uri.toString(),
            title = title,
            artist = artist,
            album = album,
            albumId = -1L,
            genre = genre,
            durationMs = durationMs,
            trackNumber = track,
            year = year,
            dateAddedSec = System.currentTimeMillis() / 1000L,
            sizeBytes = sizeBytes,
            mimeType = mime.orEmpty(),
            formatLabel = AudioFormatHelper.detectFormatLabel(mime, name),
            bitrateKbps = bitrateKbps,
            sampleRateHz = sampleRateHz,
            albumArtUri = uri.toString(), // Coil/fallback or MediaMetadataRetriever handles it
            filePath = null
        )
    }

    companion object {
        fun audioCollectionUri(): Uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }

        fun buildAlbums(songs: List<Song>): List<AlbumGroup> {
            return songs
                .groupBy { "${it.album.lowercase()}||${it.artist.lowercase()}" }
                .map { (key, list) ->
                    val sorted = list.sortedWith(compareBy({ if (it.trackNumber > 0) it.trackNumber else 9999 }, { it.title.lowercase() }))
                    val first = sorted.first()
                    AlbumGroup(
                        key = key,
                        name = first.album,
                        artist = first.artist,
                        albumArtUri = sorted.firstNotNullOfOrNull { it.albumArtUri },
                        year = sorted.maxOfOrNull { it.year } ?: 0,
                        songs = sorted
                    )
                }
                .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
        }

        fun buildArtists(albums: List<AlbumGroup>, songs: List<Song>): List<ArtistGroup> {
            val songsByArtist = songs.groupBy { it.artist.lowercase() }
            val albumsByArtist = albums.groupBy { it.artist.lowercase() }
            return songsByArtist.values
                .map { artistSongs ->
                    val name = artistSongs.first().artist
                    val artistAlbums = albumsByArtist[name.lowercase()].orEmpty()
                        .sortedWith(compareBy({ if (it.year > 0) it.year else 9999 }, { it.name.lowercase() }))
                    ArtistGroup(
                        name = name,
                        albums = artistAlbums,
                        songs = artistSongs.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })
                    )
                }
                .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
        }

        fun buildGenres(songs: List<Song>): List<String> {
            return songs.map { it.genre }.distinct().sortedWith(String.CASE_INSENSITIVE_ORDER)
        }
    }
}
