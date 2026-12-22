package com.clickpod.player.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.clickpod.player.model.AlbumGroup
import com.clickpod.player.model.AudioFormatHelper
import com.clickpod.player.ui.components.AlbumArtwork
import com.clickpod.player.ui.theme.LocalClickPodPalette
import kotlin.math.abs

/**
 * Iconic iPod Classic 3D Cover Flow carousel.
 * Spin wheel to browse angled albums; press Center to flip into the album's track list.
 */
@Composable
fun CoverFlowScreen(
    albums: List<AlbumGroup>,
    selectedAlbumIndex: Int,
    flippedAlbum: AlbumGroup?,
    selectedTrackIndex: Int,
    modifier: Modifier = Modifier
) {
    val palette = LocalClickPodPalette.current
    val density = LocalDensity.current.density

    if (albums.isEmpty()) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = "No Albums Found",
                color = palette.secondaryText,
                fontSize = 13.sp
            )
        }
        return
    }

    val safeIndex = selectedAlbumIndex.coerceIn(0, albums.lastIndex)
    val activeAlbum = albums[safeIndex]

    AnimatedContent(
        targetState = flippedAlbum,
        transitionSpec = { fadeIn() togetherWith fadeOut() },
        label = "coverFlowFlip",
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = if (palette.isDark) {
                        listOf(Color(0xFF0A0B0E), Color(0xFF14171D), Color(0xFF090A0D))
                    } else {
                        listOf(Color(0xFF1A1D24), Color(0xFF2B303A), Color(0xFF14161B))
                    }
                )
            )
    ) { albumCard ->
        if (albumCard != null) {
            // Flipped back-of-album tracklist view
            val listState = rememberLazyListState()
            val safeTrack = selectedTrackIndex.coerceIn(0, (albumCard.songs.size - 1).coerceAtLeast(0))
            LaunchedEffect(safeTrack) {
                if (albumCard.songs.isNotEmpty()) listState.scrollToItem((safeTrack - 2).coerceAtLeast(0))
            }
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(10.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(8.dp))
                        .background(palette.screenBgBottom)
                        .border(1.dp, palette.dividerColor, RoundedCornerShape(8.dp))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(palette.statusBarBottom)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = albumCard.name,
                                color = palette.statusBarText,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = albumCard.artist,
                                color = palette.secondaryText,
                                fontSize = 10.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = "MENU: Flip",
                            color = palette.secondaryText,
                            fontSize = 9.sp
                        )
                    }
                    LazyColumn(
                        state = listState,
                        userScrollEnabled = false,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        itemsIndexed(albumCard.songs) { idx, song ->
                            val selected = idx == safeTrack
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(27.dp)
                                    .background(
                                        if (selected) {
                                            Brush.verticalGradient(listOf(palette.selectionTop, palette.selectionBottom))
                                        } else {
                                            Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent))
                                        }
                                    )
                                    .padding(horizontal = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "${idx + 1}. ${song.title}",
                                    color = if (selected) Color.White else palette.primaryText,
                                    fontSize = 11.5.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = AudioFormatHelper.formatDuration(song.durationMs),
                                    color = if (selected) Color.White.copy(alpha = 0.85f) else palette.secondaryText,
                                    fontSize = 10.sp
                                )
                            }
                        }
                    }
                }
            }
        } else {
            // Front 3D perspective carousel
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Spacer(modifier = Modifier.height(6.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    val rangeStart = (safeIndex - 3).coerceAtLeast(0)
                    val rangeEnd = (safeIndex + 3).coerceAtMost(albums.lastIndex)
                    for (i in rangeStart..rangeEnd) {
                        val delta = i - safeIndex
                        val absDelta = abs(delta)
                        val rotY = when {
                            delta == 0 -> 0f
                            delta < 0 -> 58f
                            else -> -58f
                        }
                        val tx = when {
                            delta == 0 -> 0f
                            delta < 0 -> (-68f - (absDelta - 1) * 26f) * density
                            else -> (68f + (absDelta - 1) * 26f) * density
                        }
                        val scale = if (delta == 0) 1.0f else (0.82f - absDelta * 0.04f).coerceAtLeast(0.65f)
                        val alpha = (1f - absDelta * 0.2f).coerceAtLeast(0.32f)

                        Box(
                            modifier = Modifier
                                .size(116.dp)
                                .zIndex(10f - absDelta)
                                .graphicsLayer {
                                    translationX = tx
                                    rotationY = rotY
                                    scaleX = scale
                                    scaleY = scale
                                    this.alpha = alpha
                                    cameraDistance = 12f * density
                                }
                        ) {
                            AlbumArtwork(
                                artUri = albums[i].albumArtUri,
                                contentDescription = albums[i].name,
                                showReflection = true,
                                reflectionHeight = 20.dp,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = activeAlbum.name,
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = activeAlbum.artist,
                        color = Color(0xFFB5BCC8),
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "${safeIndex + 1} of ${albums.size}  ·  Center: Tracks",
                        color = Color(0xFF7D8594),
                        fontSize = 9.5.sp
                    )
                }
            }
        }
    }
}
