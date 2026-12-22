package com.clickpod.player.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.clickpod.player.model.AudioFormatHelper
import com.clickpod.player.model.NowPlayingWheelMode
import com.clickpod.player.model.PlaybackUiState
import com.clickpod.player.model.PodRepeatMode
import com.clickpod.player.ui.components.AlbumArtwork
import com.clickpod.player.ui.theme.LocalClickPodPalette

/**
 * Iconic iPod Classic Now Playing screen with:
 *  - Album artwork + mirror reflection on left, scrolling marquee title/artist/album + codec badge on right
 *  - Center-button cycle through Volume / Diamond Scrubber / 5-Star Rating / Embedded Lyrics
 */
@Composable
fun NowPlayingScreen(
    playback: PlaybackUiState,
    wheelMode: NowPlayingWheelMode,
    showVolumeOverlay: Boolean,
    lyricsText: String?,
    lyricsScrollIndex: Int,
    modifier: Modifier = Modifier
) {
    val palette = LocalClickPodPalette.current
    val song = playback.currentSong

    if (song == null) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = "No Track Selected",
                color = palette.secondaryText,
                fontSize = 13.sp
            )
        }
        return
    }

    val hasKnownDuration = playback.durationMs > 0L
    val progress = if (hasKnownDuration) {
        (playback.positionMs.toFloat() / playback.durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f
    val remaining = if (hasKnownDuration) {
        (playback.durationMs - playback.positionMs).coerceAtLeast(0L)
    } else -1L

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top micro-metadata bar: Track index, format pill, Shuffle/Repeat icons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (playback.queueIndex >= 0 && playback.queue.isNotEmpty()) {
                        "${playback.queueIndex + 1} of ${playback.queue.size}"
                    } else "1 of 1",
                    color = palette.secondaryText,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // Format badge (FLAC, MP3, WAV, OGG, ALAC, OPUS, WMA…)
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(3.dp))
                            .border(0.75.dp, palette.selectionTop.copy(alpha = 0.65f), RoundedCornerShape(3.dp))
                            .background(palette.selectionTop.copy(alpha = 0.14f))
                            .padding(horizontal = 4.dp, vertical = 1.dp)
                    ) {
                        Text(
                            text = song.formatLabel,
                            color = palette.selectionTop,
                            fontSize = 8.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.5.sp
                        )
                    }

                    if (playback.shuffleEnabled) {
                        Icon(
                            imageVector = Icons.Filled.Shuffle,
                            contentDescription = "Shuffle on",
                            tint = palette.selectionTop,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                    when (playback.repeatMode) {
                        PodRepeatMode.ALL -> Icon(
                            imageVector = Icons.Filled.Repeat,
                            contentDescription = "Repeat all",
                            tint = palette.selectionTop,
                            modifier = Modifier.size(13.dp)
                        )
                        PodRepeatMode.ONE -> Icon(
                            imageVector = Icons.Filled.RepeatOne,
                            contentDescription = "Repeat one",
                            tint = palette.selectionTop,
                            modifier = Modifier.size(13.dp)
                        )
                        PodRepeatMode.OFF -> Unit
                    }
                }
            }

            // Middle hero: Artwork (left) + Track info (right)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                AlbumArtwork(
                    artUri = song.albumArtUri,
                    contentDescription = song.album,
                    showReflection = true,
                    reflectionHeight = 20.dp,
                    modifier = Modifier.size(106.dp)
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = song.title,
                        color = palette.primaryText,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        modifier = Modifier.basicMarquee()
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = song.artist,
                        color = palette.secondaryText,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = song.album,
                        color = palette.secondaryText.copy(alpha = 0.8f),
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    val techInfo = playback.activeDecoderInfo
                        ?: if (song.bitrateKbps > 0) "${song.bitrateKbps} kbps" else null
                    if (techInfo != null) {
                        Text(
                            text = techInfo,
                            color = palette.secondaryText.copy(alpha = 0.65f),
                            fontSize = 9.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (song.rating > 0 && wheelMode != NowPlayingWheelMode.RATING) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(1.dp)) {
                            repeat(5) { idx ->
                                Icon(
                                    imageVector = if (idx < song.rating) Icons.Filled.Star else Icons.Outlined.StarOutline,
                                    contentDescription = null,
                                    tint = if (idx < song.rating) palette.starFilled else palette.starEmpty,
                                    modifier = Modifier.size(12.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Bottom interactive bar controlled by Center Button Cycle
            AnimatedContent(
                targetState = when {
                    showVolumeOverlay || wheelMode == NowPlayingWheelMode.VOLUME -> "VOL"
                    wheelMode == NowPlayingWheelMode.RATING -> "RATE"
                    wheelMode == NowPlayingWheelMode.SCRUB -> "SCRUB"
                    else -> "LYRICS"
                },
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "nowPlayingBar"
            ) { barMode ->
                when (barMode) {
                    "VOL" -> VolumeBarSection(fraction = playback.volumeFraction)
                    "RATE" -> RatingBarSection(rating = song.rating)
                    "SCRUB" -> ProgressBarSection(
                        progress = progress,
                        elapsedMs = playback.positionMs,
                        remainingMs = remaining,
                        showDiamondScrubber = true
                    )
                    else -> ProgressBarSection(
                        progress = progress,
                        elapsedMs = playback.positionMs,
                        remainingMs = remaining,
                        showDiamondScrubber = false
                    )
                }
            }
        }

        // Full-overlay scrollable Lyrics view when user cycles Center to LYRICS
        if (wheelMode == NowPlayingWheelMode.LYRICS) {
            val scrollState = rememberScrollState()
            val lines = lyricsText?.lines().orEmpty()
            LaunchedEffect(lyricsScrollIndex, lines.size) {
                val maxScroll = scrollState.maxValue
                if (lines.size > 1 && maxScroll > 0) {
                    val target = ((lyricsScrollIndex.toFloat() / (lines.size - 1).coerceAtLeast(1)) * maxScroll).toInt()
                    scrollState.animateScrollTo(target)
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(palette.screenBgBottom.copy(alpha = 0.94f))
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Lyrics",
                            color = palette.selectionTop,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Wheel: Scroll · ●: Next",
                            color = palette.secondaryText,
                            fontSize = 9.sp
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    if (lyricsText.isNullOrBlank()) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                text = "No embedded or .lrc lyrics found\nfor this track.",
                                color = palette.secondaryText,
                                fontSize = 12.sp,
                                textAlign = TextAlign.Center
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(scrollState, enabled = false)
                        ) {
                            Text(
                                text = lyricsText,
                                color = palette.primaryText,
                                fontSize = 12.sp,
                                lineHeight = 18.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(modifier = Modifier.height(36.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProgressBarSection(
    progress: Float,
    elapsedMs: Long,
    remainingMs: Long,
    showDiamondScrubber: Boolean
) {
    val palette = LocalClickPodPalette.current
    Column(modifier = Modifier.fillMaxWidth()) {
        // Bar
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(14.dp)
        ) {
            val barH = 8.dp.toPx()
            val top = (size.height - barH) / 2f
            drawRoundRect(
                color = palette.progressTrack,
                topLeft = Offset(0f, top),
                size = Size(size.width, barH),
                cornerRadius = CornerRadius(3.dp.toPx())
            )
            val fillW = (size.width * progress).coerceIn(0f, size.width)
            if (fillW > 0f) {
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(palette.progressFillTop, palette.progressFillBottom),
                        startY = top,
                        endY = top + barH
                    ),
                    topLeft = Offset(0f, top),
                    size = Size(fillW, barH),
                    cornerRadius = CornerRadius(3.dp.toPx())
                )
            }
            if (showDiamondScrubber) {
                val cx = fillW.coerceIn(6.dp.toPx(), size.width - 6.dp.toPx())
                val cy = size.height / 2f
                val r = 6.dp.toPx()
                val diamond = Path().apply {
                    moveTo(cx, cy - r)
                    lineTo(cx + r, cy)
                    lineTo(cx, cy + r)
                    lineTo(cx - r, cy)
                    close()
                }
                drawPath(diamond, color = Color.White)
            }
        }

        Spacer(modifier = Modifier.height(2.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = AudioFormatHelper.formatDuration(elapsedMs),
                color = palette.primaryText,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = if (showDiamondScrubber) "◆ Scrub  (●: Rate)" else "",
                color = palette.selectionTop,
                fontSize = 9.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = if (remainingMs >= 0L) "-${AudioFormatHelper.formatDuration(remainingMs)}" else "--:--",
                color = palette.primaryText,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun VolumeBarSection(fraction: Float) {
    val palette = LocalClickPodPalette.current
    val clamped = fraction.coerceIn(0f, 1f)
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.VolumeDown,
                contentDescription = null,
                tint = palette.secondaryText,
                modifier = Modifier.size(16.dp)
            )
            Canvas(
                modifier = Modifier
                    .weight(1f)
                    .height(10.dp)
            ) {
                drawRoundRect(
                    color = palette.progressTrack,
                    topLeft = Offset.Zero,
                    size = size,
                    cornerRadius = CornerRadius(4.dp.toPx())
                )
                val fillW = size.width * clamped
                if (fillW > 0f) {
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(palette.progressFillTop, palette.progressFillBottom)
                        ),
                        topLeft = Offset.Zero,
                        size = Size(fillW, size.height),
                        cornerRadius = CornerRadius(4.dp.toPx())
                    )
                }
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                contentDescription = null,
                tint = palette.secondaryText,
                modifier = Modifier.size(16.dp)
            )
        }
        Spacer(modifier = Modifier.height(2.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Volume ${(clamped * 100).toInt()}%",
                color = palette.secondaryText,
                fontSize = 9.5.sp
            )
            Text(
                text = "●: Scrub",
                color = palette.selectionTop,
                fontSize = 9.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun RatingBarSection(rating: Int) {
    val palette = LocalClickPodPalette.current
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(5) { idx ->
                val filled = idx < rating
                Icon(
                    imageVector = if (filled) Icons.Filled.Star else Icons.Outlined.StarOutline,
                    contentDescription = "Star ${idx + 1}",
                    tint = if (filled) palette.starFilled else palette.starEmpty,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = "Spin Wheel to Rate  ·  ●: Lyrics",
            color = palette.selectionTop,
            fontSize = 9.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}
