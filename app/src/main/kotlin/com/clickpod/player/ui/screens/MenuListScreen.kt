package com.clickpod.player.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.ViewCarousel
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.clickpod.player.model.AudioFormatHelper
import com.clickpod.player.model.MenuRowAction
import com.clickpod.player.model.MenuRowItem
import com.clickpod.player.model.PlaybackUiState
import com.clickpod.player.model.PodLayoutMode
import com.clickpod.player.ui.components.AlbumArtwork
import com.clickpod.player.ui.components.ArtworkSlideshowPane
import com.clickpod.player.ui.components.SongDeckSlideshowPane
import com.clickpod.player.ui.theme.LocalClickPodPalette

/**
 * Classic iPod menu list screen supporting both:
 *  - Split-Screen (6th/7th Gen iPod Classic: menu on left, live preview pane on right)
 *  - Full-Screen (5th Gen Video / Mini style)
 * Strictly driven by the Click Wheel (userScrollEnabled = false).
 */
@Composable
fun MenuListScreen(
    items: List<MenuRowItem>,
    selectedIndex: Int,
    layoutMode: PodLayoutMode,
    allowSplitScreen: Boolean,
    fastScrollLetter: Char?,
    playback: PlaybackUiState,
    previewFallbackArtUris: List<String>,
    emptyMessage: String = "No Items",
    listLetterHint: Char? = null,
    useSongDeckSlideshow: Boolean = false,
    modifier: Modifier = Modifier
) {
    val palette = LocalClickPodPalette.current
    val safeSelected = selectedIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0))
    val listState = rememberLazyListState()

    LaunchedEffect(safeSelected, items.size) {
        if (items.isNotEmpty()) {
            val visible = listState.layoutInfo.visibleItemsInfo
            val first = visible.firstOrNull()?.index ?: 0
            val last = visible.lastOrNull()?.index ?: 0
            when {
                safeSelected < first -> listState.scrollToItem(safeSelected)
                safeSelected > last - 1 && visible.isNotEmpty() -> {
                    val visibleCount = (last - first).coerceAtLeast(1)
                    listState.scrollToItem((safeSelected - visibleCount + 1).coerceAtLeast(0))
                }
            }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        if (items.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = emptyMessage,
                    color = palette.secondaryText,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(20.dp)
                )
            }
        } else {
            val useSplit = allowSplitScreen && layoutMode == PodLayoutMode.SPLIT_SCREEN
            Row(modifier = Modifier.fillMaxSize()) {
                // Left list pane (or full width in Full-Screen mode)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                ) {
                    LazyColumn(
                        state = listState,
                        userScrollEnabled = false,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        itemsIndexed(items) { index, item ->
                            PodMenuRow(
                                item = item,
                                isSelected = index == safeSelected
                            )
                        }
                    }

                    // Thin classic right-edge scrollbar track when list overflows
                    if (items.size > 7) {
                        val thumbFrac = (7f / items.size).coerceIn(0.12f, 0.8f)
                        val scrollFrac = safeSelected.toFloat() / (items.size - 1).coerceAtLeast(1)
                        BoxWithConstraints(
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .fillMaxHeight()
                                .width(3.dp)
                                .background(palette.dividerColor.copy(alpha = 0.45f))
                        ) {
                            val travelHeight = maxHeight * (1f - thumbFrac)
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .fillMaxHeight(thumbFrac)
                                    .align(Alignment.TopCenter)
                                    .padding(top = travelHeight * scrollFrac)
                                    .background(palette.secondaryText.copy(alpha = 0.65f))
                            )
                        }
                    }
                }

                // Right animated preview pane (Classic 6th/7th Gen split-screen)
                if (useSplit) {
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .fillMaxHeight()
                            .background(palette.dividerColor)
                    )
                    SplitPreviewPane(
                        selectedItem = items[safeSelected],
                        playback = playback,
                        fallbackArtUris = previewFallbackArtUris,
                        deckSongs = if (useSongDeckSlideshow) items.mapNotNull { it.song } else emptyList(),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )
                }
            }
        }

        // Compact top-right corner letter pill while browsing alphabetical lists
        if (fastScrollLetter == null && listLetterHint != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 6.dp, end = 8.dp)
                    .size(26.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(palette.badgeBg.copy(alpha = 0.88f))
                    .border(0.75.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(6.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = listLetterHint.toString(),
                    color = palette.badgeText,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        // Iconic centered A–Z fast-scroll overlay badge
        fastScrollLetter?.let { letter ->
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(72.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.badgeBg)
                    .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = letter.toString(),
                    color = palette.badgeText,
                    fontSize = 36.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun PodMenuRow(
    item: MenuRowItem,
    isSelected: Boolean
) {
    val palette = LocalClickPodPalette.current
    val bgModifier = if (isSelected) {
        Modifier.background(
            Brush.verticalGradient(
                colors = listOf(palette.selectionTop, palette.selectionBottom)
            )
        )
    } else {
        Modifier.background(Color.Transparent)
    }
    val textColor = if (isSelected) palette.selectionText else palette.primaryText
    val secondaryColor = if (isSelected) Color.White.copy(alpha = 0.85f) else palette.secondaryText

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(31.dp)
                .then(bgModifier)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = item.title,
                    color = textColor,
                    fontSize = 13.sp,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (item.isPlayingHere) {
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                        contentDescription = "Currently playing",
                        tint = if (isSelected) Color.White else palette.selectionTop,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }

            if (item.trailingValue != null) {
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = item.trailingValue,
                    color = secondaryColor,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            } else if (item.showChevron) {
                Icon(
                    imageVector = Icons.Filled.ChevronRight,
                    contentDescription = null,
                    tint = if (isSelected) Color.White else palette.secondaryText.copy(alpha = 0.7f),
                    modifier = Modifier.size(17.dp)
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.5.dp)
                .background(if (isSelected) palette.selectionBorder.copy(alpha = 0.5f) else palette.dividerColor)
        )
    }
}

@Composable
private fun SplitPreviewPane(
    selectedItem: MenuRowItem,
    playback: PlaybackUiState,
    fallbackArtUris: List<String>,
    deckSongs: List<com.clickpod.player.model.Song> = emptyList(),
    modifier: Modifier = Modifier
) {
    val palette = LocalClickPodPalette.current
    if (deckSongs.isNotEmpty()) {
        SongDeckSlideshowPane(
            songs = deckSongs,
            activeSong = selectedItem.song,
            modifier = modifier
        )
        return
    }
    val slideshowUris = when (selectedItem.action) {
        MenuRowAction.OPEN_MUSIC,
        MenuRowAction.OPEN_COVER_FLOW,
        MenuRowAction.OPEN_ARTISTS,
        MenuRowAction.OPEN_ALBUMS,
        MenuRowAction.OPEN_SONGS -> fallbackArtUris
        MenuRowAction.OPEN_ALBUM,
        MenuRowAction.OPEN_ARTIST -> listOfNotNull(selectedItem.previewArtUri)
        else -> emptyList()
    }
    val useFullBleedSlideshow = slideshowUris.isNotEmpty()
    val transitionKey = if (
        selectedItem.action == MenuRowAction.OPEN_MUSIC ||
        selectedItem.action == MenuRowAction.OPEN_COVER_FLOW ||
        selectedItem.action == MenuRowAction.OPEN_ARTISTS ||
        selectedItem.action == MenuRowAction.OPEN_ALBUMS ||
        selectedItem.action == MenuRowAction.OPEN_SONGS
    ) {
        "library_slideshow"
    } else {
        selectedItem.previewKey
    }

    Box(
        modifier = modifier
            .background(palette.previewSurface)
            .then(if (useFullBleedSlideshow) Modifier else Modifier.padding(12.dp)),
        contentAlignment = Alignment.Center
    ) {
        AnimatedContent(
            targetState = transitionKey,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "splitPreview"
        ) { targetKey ->
            if (targetKey == "library_slideshow" && fallbackArtUris.isNotEmpty()) {
                ArtworkSlideshowPane(
                    artUris = fallbackArtUris,
                    modifier = Modifier.fillMaxSize(),
                    emptyContent = {
                        IconPreviewCard(Icons.Filled.MusicNote, selectedItem.subtitle ?: "ClickPod")
                    }
                )
            } else if (
                (selectedItem.action == MenuRowAction.OPEN_ALBUM ||
                    selectedItem.action == MenuRowAction.OPEN_ARTIST) &&
                !selectedItem.previewArtUri.isNullOrBlank()
            ) {
                ArtworkSlideshowPane(
                    artUris = listOf(selectedItem.previewArtUri),
                    modifier = Modifier.fillMaxSize(),
                    emptyContent = {
                        IconPreviewCard(
                            if (selectedItem.action == MenuRowAction.OPEN_ARTIST) Icons.Filled.Person else Icons.Filled.Album,
                            selectedItem.subtitle ?: selectedItem.title
                        )
                    }
                )
            } else {
                val previewArt = selectedItem.previewArtUri
                    ?: playback.currentSong?.albumArtUri
                    ?: fallbackArtUris.firstOrNull()

                when (selectedItem.action) {
                    MenuRowAction.OPEN_NOW_PLAYING -> {
                        val song = playback.currentSong
                        if (song != null) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                AlbumArtwork(
                                    artUri = song.albumArtUri,
                                    contentDescription = song.album,
                                    showReflection = true,
                                    reflectionHeight = 16.dp,
                                    modifier = Modifier.size(92.dp)
                                )
                                Text(
                                    text = song.title,
                                    color = palette.primaryText,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = "${song.artist} · ${song.formatLabel}",
                                    color = palette.secondaryText,
                                    fontSize = 9.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        } else {
                            IconPreviewCard(Icons.Filled.MusicNote, "Nothing Playing")
                        }
                    }

                    MenuRowAction.OPEN_SETTINGS -> IconPreviewCard(Icons.Filled.Settings, "Dark Charcoal\nAudio & Wheel")
                    MenuRowAction.OPEN_SEARCH -> IconPreviewCard(
                        Icons.Filled.Search,
                        selectedItem.subtitle?.let { "Search Library\n$it" } ?: "Search Library"
                    )
                    MenuRowAction.SHUFFLE_ALL -> IconPreviewCard(Icons.Filled.Shuffle, "Shuffle All Songs")
                    MenuRowAction.OPEN_COVER_FLOW -> ArtworkShowcase(previewArt, Icons.Filled.ViewCarousel, "Cover Flow")
                    MenuRowAction.OPEN_PLAYLISTS -> IconPreviewCard(Icons.AutoMirrored.Filled.QueueMusic, "Smart & On-The-Go")
                    MenuRowAction.OPEN_GENRES -> IconPreviewCard(Icons.Filled.LibraryMusic, "Browse Genres")
                    MenuRowAction.OPEN_ARTISTS, MenuRowAction.OPEN_ARTIST ->
                        ArtworkShowcase(previewArt, Icons.Filled.Person, selectedItem.subtitle ?: selectedItem.title)
                    MenuRowAction.OPEN_ALBUMS, MenuRowAction.OPEN_ALBUM ->
                        ArtworkShowcase(previewArt, Icons.Filled.Album, selectedItem.subtitle ?: selectedItem.title)
                    MenuRowAction.PLAY_SONG -> {
                        val song = selectedItem.song
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            AlbumArtwork(
                                artUri = song?.albumArtUri,
                                contentDescription = song?.album.orEmpty(),
                                showReflection = true,
                                reflectionHeight = 16.dp,
                                modifier = Modifier.size(96.dp)
                            )
                            if (song != null) {
                                Text(
                                    text = song.artist,
                                    color = palette.primaryText,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${song.formatLabel} · ${AudioFormatHelper.formatDuration(song.durationMs)}",
                                    color = palette.secondaryText,
                                    fontSize = 9.5.sp,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                    else -> ArtworkShowcase(previewArt, Icons.Filled.MusicNote, selectedItem.subtitle ?: "ClickPod")
                }
            }
        }
    }
}

@Composable
private fun ArtworkShowcase(
    artUri: String?,
    fallbackIcon: ImageVector,
    caption: String
) {
    val palette = LocalClickPodPalette.current
    if (!artUri.isNullOrBlank()) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            AlbumArtwork(
                artUri = artUri,
                contentDescription = caption,
                showReflection = true,
                reflectionHeight = 18.dp,
                modifier = Modifier.size(100.dp)
            )
            Text(
                text = caption,
                color = palette.secondaryText,
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    } else {
        IconPreviewCard(fallbackIcon, caption)
    }
}

@Composable
private fun IconPreviewCard(icon: ImageVector, caption: String) {
    val palette = LocalClickPodPalette.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = caption,
            tint = palette.selectionTop.copy(alpha = 0.88f),
            modifier = Modifier.size(58.dp)
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = caption,
            color = palette.secondaryText,
            fontSize = 10.5.sp,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}
