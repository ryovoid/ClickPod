package com.clickpod.player.ui.components

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.core.graphics.scale
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.SingletonImageLoader
import coil3.compose.SubcomposeAsyncImage
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.request.crossfade
import coil3.toBitmap
import com.clickpod.player.model.Song
import com.clickpod.player.ui.theme.LocalClickPodPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.abs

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

private val KenBurnsEasing = CubicBezierEasing(0.35f, 0f, 0.65f, 1f)

/**
 * Full-bleed iPod Classic split-screen artwork slideshow with smooth Ken Burns
 * zoom-in / zoom-out and gentle pan transitions across album posters.
 * Automatically skips broken art URIs when other valid posters exist.
 */
@Composable
fun ArtworkSlideshowPane(
    artUris: List<String>,
    modifier: Modifier = Modifier,
    slideDurationMs: Long = 4_200L,
    emptyContent: @Composable () -> Unit = {}
) {
    val palette = LocalClickPodPalette.current
    val context = LocalContext.current
    val cleanUris = remember(artUris) { artUris.filter { it.isNotBlank() }.distinct() }
    var failedUris by remember(cleanUris) { mutableStateOf(emptySet<String>()) }
    val validUris = remember(cleanUris, failedUris) { cleanUris.filterNot { it in failedUris } }
    var slideStep by remember(cleanUris) { mutableIntStateOf(0) }

    LaunchedEffect(validUris.size, slideDurationMs) {
        if (validUris.isEmpty()) return@LaunchedEffect
        while (true) {
            delay(slideDurationMs)
            slideStep++
        }
    }

    if (validUris.isEmpty()) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(palette.previewSurface),
            contentAlignment = Alignment.Center
        ) {
            emptyContent()
        }
        return
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(palette.previewSurface)
            .clipToBounds()
    ) {
        val widthPx = constraints.maxWidth.coerceAtLeast(1).toFloat()
        val heightPx = constraints.maxHeight.coerceAtLeast(1).toFloat()

        Crossfade(
            targetState = slideStep,
            animationSpec = tween(durationMillis = 1_100),
            label = "albumPosterSlideshow"
        ) { step ->
            val uri = validUris[step % validUris.size]
            val zoomIn = step % 2 == 0
            val pattern = step % 4
            val startScale = if (zoomIn) 1.04f else 1.24f
            val endScale = if (zoomIn) 1.24f else 1.04f
            val startXFrac = when (pattern) {
                0 -> -0.035f
                1 -> 0.035f
                2 -> 0.03f
                else -> -0.03f
            }
            val endXFrac = -startXFrac
            val startYFrac = when (pattern) {
                0 -> -0.025f
                1 -> 0.025f
                2 -> -0.025f
                else -> 0.025f
            }
            val endYFrac = -startYFrac

            // Run slightly longer than slide + crossfade so outgoing posters keep drifting smoothly
            val progress = remember(step, uri) { Animatable(0f) }
            LaunchedEffect(step, uri) {
                progress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(
                        durationMillis = (slideDurationMs + 1_300L).toInt(),
                        easing = KenBurnsEasing
                    )
                )
            }

            SubcomposeAsyncImage(
                model = remember(uri) {
                    ImageRequest.Builder(context)
                        .data(uri)
                        .size(640)
                        .crossfade(false)
                        .build()
                },
                contentDescription = "Album artwork slideshow",
                contentScale = ContentScale.Crop,
                onError = {
                    if (uri !in failedUris) {
                        failedUris = failedUris + uri
                    }
                },
                loading = {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.linearGradient(
                                    colors = if (palette.isDark) {
                                        listOf(Color(0xFF232833), Color(0xFF101319))
                                    } else {
                                        listOf(Color(0xFFDDE3EC), Color(0xFFB8C2D1))
                                    }
                                )
                            )
                    )
                },
                error = {
                    FallbackArtworkGlyph(tint = palette.secondaryText.copy(alpha = 0.6f))
                },
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val t = progress.value
                        val scale = startScale + (endScale - startScale) * t
                        scaleX = scale
                        scaleY = scale
                        translationX = widthPx * (startXFrac + (endXFrac - startXFrac) * t)
                        translationY = heightPx * (startYFrac + (endYFrac - startYFrac) * t)
                    }
            )
        }
    }
}

private data class CoverTones(
    val primary: Color,
    val secondary: Color,
    val deepBase: Color
)

private const val CYCLE_DURATION_MS = 4_400
private const val BREATH_ZOOM_DELTA = 0.075f // 1.00x -> 1.075x -> 1.00x

/** C1-continuous smoothstep: zero velocity at both endpoints (u = 0 and u = 1). */
private fun smoothstep(raw: Float): Float {
    val u = raw.coerceIn(0f, 1f)
    return u * u * (3f - 2f * u)
}

/**
 * Chromatic / Ambient Scrim Backdrop showcase with phase-coupled zoom choreography:
 *
 * A single continuous phase `φ ∈ [0, 1]` drives each cycle:
 *  - Phase 1 (`φ ∈ [0.00, 0.50]`): active cover `k` zooms IN (`1.00 → 1.075`) with smoothstep easing
 *    while silently preloading cover `k + 1` in the background.
 *  - Phase 2 (`φ ∈ [0.50, 1.00]`): zooms OUT (`1.075 → 1.00`) and seamlessly cross-dissolves
 *    from cover `k` into cover `k + 1` strictly during the pull-back (`v ∈ [0.12, 0.88]`),
 *    while the extracted ambient chromatic tones shift into cover `k + 1`'s palette.
 *
 * Supports libraries of any size (1, 10, 50, 100+ covers) and syncs with Click Wheel selection.
 */
@Composable
fun SongDeckSlideshowPane(
    songs: List<Song>,
    activeSong: Song?,
    modifier: Modifier = Modifier,
    slideDurationMs: Long = CYCLE_DURATION_MS.toLong()
) {
    val palette = LocalClickPodPalette.current
    val context = LocalContext.current

    var failedUris by remember(songs) { mutableStateOf(emptySet<String>()) }
    val deck = remember(songs, failedUris) {
        val withArt = songs
            .filter { !it.albumArtUri.isNullOrBlank() && it.albumArtUri !in failedUris }
            .distinctBy { it.albumArtUri }
        withArt.ifEmpty { songs.take(1) }
    }

    var currentIdx by remember { mutableIntStateOf(findDeckIndex(deck, activeSong)) }
    var isFirstEffect by remember { mutableStateOf(true) }
    val cyclePhase = remember { Animatable(0f) }

    val safeCurrentIdx = if (deck.isNotEmpty()) currentIdx.coerceIn(0, deck.lastIndex) else 0
    val currentSong = deck.getOrNull(safeCurrentIdx) ?: activeSong
    val nextIdx = if (deck.size > 1) (safeCurrentIdx + 1) % deck.size else safeCurrentIdx
    val nextSong = deck.getOrNull(nextIdx) ?: currentSong

    // Preload next cover during zoom-in so zoom-out hand-off never stalls or flashes
    val nextPreloadUri = nextSong?.albumArtUri?.takeIf { it.isNotBlank() && it !in failedUris && deck.size > 1 }
    LaunchedEffect(nextPreloadUri) {
        if (nextPreloadUri != null) {
            withContext(Dispatchers.IO) {
                runCatching {
                    val preloadReq = ImageRequest.Builder(context)
                        .data(nextPreloadUri)
                        .size(512)
                        .build()
                    SingletonImageLoader.get(context).execute(preloadReq)
                }
            }
        }
    }

    LaunchedEffect(activeSong?.contentUri, deck.size, slideDurationMs) {
        if (deck.isEmpty()) return@LaunchedEffect

        val targetIdx = findDeckIndex(deck, activeSong)
        if (isFirstEffect) {
            isFirstEffect = false
            currentIdx = targetIdx
            cyclePhase.snapTo(0f)
        } else if (targetIdx != currentIdx.coerceIn(0, deck.lastIndex)) {
            currentIdx = targetIdx
            cyclePhase.snapTo(0f)
        }

        val cycleMs = slideDurationMs.coerceIn(2_400L, 10_000L).toInt()
        while (true) {
            cyclePhase.snapTo(0f)
            cyclePhase.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = cycleMs, easing = LinearEasing)
            )
            if (deck.size > 1) {
                currentIdx = (currentIdx + 1) % deck.size
            }
        }
    }

    val phi = cyclePhase.value
    val isZoomingOut = phi >= 0.5f
    val heroScale = if (!isZoomingOut) {
        val u = phi / 0.5f
        1f + BREATH_ZOOM_DELTA * smoothstep(u)
    } else {
        val v = (phi - 0.5f) / 0.5f
        1f + BREATH_ZOOM_DELTA * (1f - smoothstep(v))
    }

    // Cross-dissolve strictly inside the zoom-out half (v ∈ [0.12, 0.88]) when multiple covers exist
    val revealMix = if (deck.size > 1 && isZoomingOut) {
        val v = (phi - 0.5f) / 0.5f
        smoothstep((v - 0.12f) / 0.76f)
    } else {
        0f
    }

    val currentUri = currentSong?.albumArtUri?.takeIf { it.isNotBlank() && it !in failedUris }
    val nextUri = nextSong?.albumArtUri?.takeIf { it.isNotBlank() && it !in failedUris }
    // Shift ambient chromatic tones right as zoom-out begins so color & cover arrive together
    val toneTargetUri = if (deck.size > 1 && isZoomingOut) nextUri else currentUri

    val fallbackTones = remember(palette.isDark, palette.previewSurface, palette.selectionTop, palette.selectionBottom) {
        if (palette.isDark) {
            CoverTones(
                primary = palette.selectionTop.copy(alpha = 0.45f),
                secondary = palette.selectionBottom.copy(alpha = 0.42f),
                deepBase = palette.previewSurface
            )
        } else {
            CoverTones(
                primary = palette.selectionTop.copy(alpha = 0.28f),
                secondary = palette.selectionBottom.copy(alpha = 0.22f),
                deepBase = palette.previewSurface
            )
        }
    }

    val toneCache = remember(palette.isDark) { LinkedHashMap<String, CoverTones>() }
    var targetTones by remember(fallbackTones) { mutableStateOf(fallbackTones) }

    LaunchedEffect(toneTargetUri, palette.isDark) {
        if (toneTargetUri == null) {
            targetTones = fallbackTones
            return@LaunchedEffect
        }
        val cached = toneCache[toneTargetUri]
        if (cached != null) {
            targetTones = cached
            return@LaunchedEffect
        }
        val extracted = withContext(Dispatchers.IO) {
            runCatching {
                val request = ImageRequest.Builder(context)
                    .data(toneTargetUri)
                    .size(48)
                    .allowHardware(false)
                    .build()
                val result = SingletonImageLoader.get(context).execute(request)
                if (result is SuccessResult) {
                    val bitmap = result.image.toBitmap(24, 24, Bitmap.Config.ARGB_8888)
                    extractCoverTones(bitmap, isDark = palette.isDark)
                } else {
                    null
                }
            }.getOrNull()
        }
        if (extracted != null) {
            if (toneCache.size >= 64) {
                toneCache.keys.firstOrNull()?.let(toneCache::remove)
            }
            toneCache[toneTargetUri] = extracted
            targetTones = extracted
        } else {
            targetTones = fallbackTones
        }
    }

    val primaryColor by animateColorAsState(
        targetValue = targetTones.primary,
        animationSpec = tween(durationMillis = 1_100),
        label = "ambientPrimary"
    )
    val secondaryColor by animateColorAsState(
        targetValue = targetTones.secondary,
        animationSpec = tween(durationMillis = 1_100),
        label = "ambientSecondary"
    )
    val baseColor by animateColorAsState(
        targetValue = targetTones.deepBase,
        animationSpec = tween(durationMillis = 1_100),
        label = "ambientBase"
    )

    val coverShape = RoundedCornerShape(8.dp)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(baseColor)
            .clipToBounds(),
        contentAlignment = Alignment.Center
    ) {
        val widthPx = constraints.maxWidth.coerceAtLeast(1).toFloat()
        val heightPx = constraints.maxHeight.coerceAtLeast(1).toFloat()
        val cardSize = minOf(maxWidth * 0.70f, maxHeight * 0.60f, 134.dp)

        // 1. Heavily downsampled crossfaded photographic backdrop
        Crossfade(
            targetState = toneTargetUri,
            animationSpec = tween(durationMillis = 1_000),
            label = "ambientPhotoLayer"
        ) { bgUri ->
            if (bgUri != null) {
                val blurMod = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    Modifier.blur(26.dp)
                } else {
                    Modifier
                }
                SubcomposeAsyncImage(
                    model = remember(bgUri) {
                        ImageRequest.Builder(context)
                            .data(bgUri)
                            .size(120)
                            .crossfade(false)
                            .build()
                    },
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .then(blurMod)
                        .graphicsLayer {
                            // Subtle sympathetic breath in backdrop
                            val bgScale = 1.40f + (heroScale - 1f) * 0.8f
                            scaleX = bgScale
                            scaleY = bgScale
                            alpha = if (palette.isDark) 0.30f else 0.16f
                        }
                )
            }
        }

        // 2. Dual-pole animated chromatic wash extracted from the active cover
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            primaryColor.copy(alpha = if (palette.isDark) 0.72f else 0.58f),
                            baseColor.copy(alpha = if (palette.isDark) 0.88f else 0.82f)
                        )
                    )
                )
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            secondaryColor.copy(alpha = if (palette.isDark) 0.52f else 0.36f),
                            Color.Transparent
                        ),
                        center = Offset(widthPx * 0.84f, heightPx * 0.82f),
                        radius = maxOf(widthPx, heightPx) * 0.92f
                    )
                )
        )

        // 3. Protective scrim for calm contrast across very bright or dark covers
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    if (palette.isDark) Color.Black.copy(alpha = 0.24f)
                    else Color.White.copy(alpha = 0.18f)
                )
        )

        // 4. Phase-coupled square cover sleeve: zooms IN on song k, zooms OUT while revealing song k + 1
        Box(
            modifier = Modifier
                .size(cardSize)
                .graphicsLayer {
                    scaleX = heroScale
                    scaleY = heroScale
                }
                .shadow(elevation = 14.dp, shape = coverShape, clip = false)
                .clip(coverShape)
                .background(palette.screenFrameColor)
                .border(
                    width = 0.75.dp,
                    color = Color.White.copy(alpha = if (palette.isDark) 0.24f else 0.55f),
                    shape = coverShape
                )
        ) {
            // Outgoing cover k (fades 1 -> 0 during zoom-out)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = 1f - revealMix }
            ) {
                AmbientCoverImage(
                    artUri = currentUri,
                    contentDescription = currentSong?.album.orEmpty(),
                    onError = { bad -> if (bad !in failedUris) failedUris = failedUris + bad }
                )
            }

            // Incoming cover k + 1 (fades 0 -> 1 strictly during zoom-out)
            if (revealMix > 0.001f && deck.size > 1) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = revealMix }
                ) {
                    AmbientCoverImage(
                        artUri = nextUri,
                        contentDescription = nextSong?.album.orEmpty(),
                        onError = { bad -> if (bad !in failedUris) failedUris = failedUris + bad }
                    )
                }
            }
        }
    }
}

private fun extractCoverTones(bitmap: Bitmap, isDark: Boolean): CoverTones {
    val scaled = if (bitmap.width == 24 && bitmap.height == 24) {
        bitmap
    } else {
        bitmap.scale(24, 24, true)
    }
    val pixels = IntArray(scaled.width * scaled.height)
    scaled.getPixels(pixels, 0, scaled.width, 0, 0, scaled.width, scaled.height)
    if (scaled !== bitmap) scaled.recycle()

    val binCount = 12
    val weights = FloatArray(binCount)
    val hueSum = FloatArray(binCount)
    val satSum = FloatArray(binCount)
    val valSum = FloatArray(binCount)
    val count = IntArray(binCount)

    var totalVal = 0f
    var totalPixels = 0
    val hsv = FloatArray(3)

    for (pixel in pixels) {
        val alpha = android.graphics.Color.alpha(pixel)
        if (alpha < 128) continue
        android.graphics.Color.colorToHSV(pixel, hsv)
        val h = hsv[0]
        val s = hsv[1]
        val v = hsv[2]
        totalVal += v
        totalPixels++

        if (v < 0.08f || (v > 0.94f && s < 0.12f) || s < 0.14f) continue
        val bin = ((h / 30f).toInt()).coerceIn(0, binCount - 1)
        val weight = 0.35f + s * 1.4f
        weights[bin] += weight
        hueSum[bin] += h * weight
        satSum[bin] += s * weight
        valSum[bin] += v * weight
        count[bin]++
    }

    var primaryBin = -1
    var bestWeight = 0f
    for (i in 0 until binCount) {
        if (weights[i] > bestWeight) {
            bestWeight = weights[i]
            primaryBin = i
        }
    }

    // Monochrome / B&W cover fallback
    if (primaryBin < 0) {
        val avgV = if (totalPixels > 0) totalVal / totalPixels else 0.4f
        val primary = if (isDark) {
            val g = (avgV * 0.48f).coerceIn(0.18f, 0.36f)
            Color(g, g, g + 0.02f)
        } else {
            val g = (0.68f + avgV * 0.18f).coerceIn(0.68f, 0.86f)
            Color(g, g, g + 0.015f)
        }
        val base = if (isDark) Color(0xFF0E1015) else Color(0xFFE6EAF0)
        return CoverTones(primary = primary, secondary = primary.copy(alpha = 0.8f), deepBase = base)
    }

    var secondaryBin = -1
    var secondWeight = 0f
    for (i in 0 until binCount) {
        val circularDist = minOf(abs(i - primaryBin), binCount - abs(i - primaryBin))
        if (circularDist >= 2 && weights[i] > secondWeight) {
            secondWeight = weights[i]
            secondaryBin = i
        }
    }

    val pHue = hueSum[primaryBin] / weights[primaryBin]
    val pSat = (satSum[primaryBin] / weights[primaryBin])
    val sHue = if (secondaryBin >= 0) hueSum[secondaryBin] / weights[secondaryBin] else (pHue + 38f) % 360f
    val sSat = if (secondaryBin >= 0) satSum[secondaryBin] / weights[secondaryBin] else pSat

    return if (isDark) {
        CoverTones(
            primary = hsvColor(pHue, pSat.coerceIn(0.32f, 0.68f), 0.50f),
            secondary = hsvColor(sHue, sSat.coerceIn(0.30f, 0.65f), 0.46f),
            deepBase = hsvColor(pHue, pSat.coerceIn(0.24f, 0.48f), 0.16f)
        )
    } else {
        CoverTones(
            primary = hsvColor(pHue, pSat.coerceIn(0.20f, 0.44f), 0.84f),
            secondary = hsvColor(sHue, sSat.coerceIn(0.18f, 0.42f), 0.82f),
            deepBase = hsvColor(pHue, pSat.coerceIn(0.08f, 0.20f), 0.94f)
        )
    }
}

private fun hsvColor(hue: Float, sat: Float, value: Float): Color =
    Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, sat, value)))

private fun findDeckIndex(deck: List<Song>, song: Song?): Int {
    if (song == null || deck.isEmpty()) return 0
    val exact = deck.indexOfFirst { it.contentUri == song.contentUri }
    if (exact >= 0) return exact
    val sameArt = deck.indexOfFirst { !it.albumArtUri.isNullOrBlank() && it.albumArtUri == song.albumArtUri }
    return sameArt.coerceAtLeast(0)
}

@Composable
private fun AmbientCoverImage(
    artUri: String?,
    contentDescription: String,
    onError: (String) -> Unit
) {
    val palette = LocalClickPodPalette.current
    val context = LocalContext.current
    if (artUri.isNullOrBlank()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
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
            FallbackArtworkGlyph(tint = palette.secondaryText.copy(alpha = 0.72f))
        }
    } else {
        SubcomposeAsyncImage(
            model = remember(artUri) {
                ImageRequest.Builder(context)
                    .data(artUri)
                    .size(512)
                    .crossfade(false)
                    .build()
            },
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            onError = { onError(artUri) },
            modifier = Modifier.fillMaxSize(),
            loading = {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.linearGradient(
                                colors = if (palette.isDark) {
                                    listOf(Color(0xFF232833), Color(0xFF101319))
                                } else {
                                    listOf(Color(0xFFDDE3EC), Color(0xFFB8C2D1))
                                }
                            )
                        )
                )
            },
            error = {
                FallbackArtworkGlyph(tint = palette.secondaryText.copy(alpha = 0.72f))
            }
        )
    }
}
