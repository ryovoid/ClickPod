package com.clickpod.player.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.SubcomposeAsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.clickpod.player.ui.theme.LocalClickPodPalette

/**
 * Album artwork with authentic iPod glossy border and optional mirror reflection underneath.
 */
@Composable
fun AlbumArtwork(
    artUri: String?,
    contentDescription: String,
    modifier: Modifier = Modifier,
    showReflection: Boolean = false,
    reflectionHeight: Dp = 26.dp
) {
    val palette = LocalClickPodPalette.current
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .border(0.75.dp, if (palette.isDark) Color(0x44FFFFFF) else Color(0x33000000))
                .background(
                    Brush.linearGradient(
                        colors = if (palette.isDark) {
                            listOf(Color(0xFF282D38), Color(0xFF14171E))
                        } else {
                            listOf(Color(0xFFDDE3EC), Color(0xFFB8C2D1))
                        }
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            ArtworkContent(artUri = artUri, contentDescription = contentDescription)
        }

        if (showReflection) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(reflectionHeight)
                    .clipToBounds()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .graphicsLayer {
                            scaleY = -1f
                            alpha = 0.28f
                        }
                ) {
                    ArtworkContent(artUri = artUri, contentDescription = "")
                }
                // Fade reflection smoothly into the LCD screen floor
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    palette.screenBgBottom
                                )
                            )
                        )
                )
            }
        }
    }
}

@Composable
private fun ArtworkContent(artUri: String?, contentDescription: String) {
    val palette = LocalClickPodPalette.current
    if (artUri.isNullOrBlank()) {
        FallbackArtworkGlyph(tint = palette.secondaryText.copy(alpha = 0.72f))
    } else {
        SubcomposeAsyncImage(
            model = ImageRequest.Builder(LocalContext.current)
                .data(artUri)
                .crossfade(true)
                .build(),
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
            loading = {
                FallbackArtworkGlyph(tint = palette.secondaryText.copy(alpha = 0.45f))
            },
            error = {
                FallbackArtworkGlyph(tint = palette.secondaryText.copy(alpha = 0.72f))
            }
        )
    }
}

@Composable
private fun FallbackArtworkGlyph(tint: Color) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Icon(
            imageVector = Icons.Filled.MusicNote,
            contentDescription = null,
            tint = tint,
            modifier = Modifier
                .size(44.dp)
                .alpha(0.85f)
        )
    }
}
