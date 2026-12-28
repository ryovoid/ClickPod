package com.clickpod.player.ui.screens

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.clickpod.player.data.SearchEngine
import com.clickpod.player.data.SearchResultItem
import com.clickpod.player.data.SearchResultType
import com.clickpod.player.model.SearchFocus
import com.clickpod.player.model.SearchMode
import com.clickpod.player.ui.theme.LocalClickPodPalette
import kotlin.math.abs

/**
 * Dual-mode Search screen:
 *  - [SearchMode.CLASSIC]: Authentic iPod Classic horizontal alphabet ribbon driven by the Click Wheel.
 *  - [SearchMode.NORMAL]: Standard keyboard text input with touch-scrollable (and wheel-navigable) results.
 */
@Composable
fun SearchScreen(
    searchMode: SearchMode,
    query: String,
    fastScrollLetter: Char?,
    results: List<SearchResultItem>,
    focus: SearchFocus,
    pickerIndex: Int,
    selectedResultIndex: Int,
    activeSongUri: String?,
    totalSongs: Int,
    totalAlbums: Int,
    totalArtists: Int,
    onQueryChange: (String) -> Unit,
    onClearQuery: () -> Unit,
    onResultClick: (SearchResultItem) -> Unit,
    modifier: Modifier = Modifier
) {
    if (searchMode == SearchMode.CLASSIC) {
        ClassicWheelSearchContent(
            query = query,
            fastScrollLetter = fastScrollLetter,
            results = results,
            focus = focus,
            pickerIndex = pickerIndex,
            selectedResultIndex = selectedResultIndex,
            activeSongUri = activeSongUri,
            totalSongs = totalSongs,
            totalAlbums = totalAlbums,
            totalArtists = totalArtists,
            onResultClick = onResultClick,
            modifier = modifier
        )
    } else {
        NormalKeyboardSearchContent(
            query = query,
            results = results,
            selectedResultIndex = selectedResultIndex,
            activeSongUri = activeSongUri,
            totalSongs = totalSongs,
            totalAlbums = totalAlbums,
            totalArtists = totalArtists,
            onQueryChange = onQueryChange,
            onClearQuery = onClearQuery,
            onResultClick = onResultClick,
            modifier = modifier
        )
    }
}

@Composable
private fun ClassicWheelSearchContent(
    query: String,
    fastScrollLetter: Char?,
    results: List<SearchResultItem>,
    focus: SearchFocus,
    pickerIndex: Int,
    selectedResultIndex: Int,
    activeSongUri: String?,
    totalSongs: Int,
    totalAlbums: Int,
    totalArtists: Int,
    onResultClick: (SearchResultItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalClickPodPalette.current
    val cursorTransition = rememberInfiniteTransition(label = "searchCursor")
    val cursorAlpha by cursorTransition.animateFloat(
        initialValue = 1f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 520),
            repeatMode = RepeatMode.Reverse
        ),
        label = "searchCursorAlpha"
    )

    Column(modifier = modifier.fillMaxSize()) {
        // Query bar shows strictly letters/digits entered with the Center button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .background(palette.previewSurface)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Search,
                contentDescription = "Search",
                tint = palette.selectionTop,
                modifier = Modifier.size(15.dp)
            )
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (query.isEmpty()) {
                    if (focus == SearchFocus.PICKER) {
                        Box(
                            modifier = Modifier
                                .width(1.6.dp)
                                .height(15.dp)
                                .alpha(cursorAlpha)
                                .background(palette.selectionTop)
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                    }
                    Text(
                        text = "Press ● to enter letter…",
                        color = palette.secondaryText.copy(alpha = 0.78f),
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                } else {
                    Text(
                        text = query.uppercase(),
                        color = palette.primaryText,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.6.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (focus == SearchFocus.PICKER) {
                        Box(
                            modifier = Modifier
                                .padding(start = 1.dp)
                                .width(1.6.dp)
                                .height(15.dp)
                                .alpha(cursorAlpha)
                                .background(palette.selectionTop)
                        )
                    }
                }
            }

            if (query.isNotBlank()) {
                val countText = if (results.size == 1) "1 match" else "${results.size}"
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(
                            if (results.isNotEmpty()) palette.selectionTop.copy(alpha = 0.18f)
                            else palette.dividerColor
                        )
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = countText,
                        color = if (results.isNotEmpty()) palette.selectionTop else palette.secondaryText,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.75.dp)
                .background(palette.dividerColor)
        )

        // Matching results list (updates as soon as ● enters a letter; directly tappable)
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            SearchResultsList(
                query = query,
                results = results,
                selectedIndex = selectedResultIndex,
                highlightSelection = focus == SearchFocus.RESULTS,
                activeSongUri = activeSongUri,
                emptyBlankTitle = "$totalSongs songs · $totalAlbums albums · $totalArtists artists",
                emptyBlankSubtitle = "Rotate wheel to A–Z or 0–9\nPress ● to enter · |◄◄ to delete",
                emptyNoMatchSubtitle = "Press |◄◄ to delete a letter",
                onResultClick = onResultClick,
                modifier = Modifier.fillMaxSize()
            )

            // Crisp classic alphabet overlay badge shown briefly as you rotate through letters
            if (focus == SearchFocus.PICKER && fastScrollLetter != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(58.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(palette.badgeBg.copy(alpha = 0.84f))
                        .border(1.dp, Color.White.copy(alpha = 0.24f), RoundedCornerShape(11.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = fastScrollLetter.toString(),
                        color = palette.badgeText,
                        fontSize = 30.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Compact hardware control guide strip
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(16.dp)
                .background(palette.statusBarBottom.copy(alpha = 0.65f)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = if (focus == SearchFocus.PICKER) {
                    "● Enter  ·  |◄◄ Del  ·  ►►| Results"
                } else {
                    "● Open / Play  ·  MENU Edit Search"
                },
                color = palette.secondaryText,
                fontSize = 8.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        // Classic iPod rotary ribbon (strictly A–Z and 0–9)
        ClassicAlphabetRibbon(
            selectedIndex = pickerIndex,
            isFocused = focus == SearchFocus.PICKER
        )
    }
}

@Composable
private fun ClassicAlphabetRibbon(
    selectedIndex: Int,
    isFocused: Boolean
) {
    val palette = LocalClickPodPalette.current
    val keys = SearchEngine.CLASSIC_PICKER_KEYS
    val safeIndex = SearchEngine.wrapPickerIndex(selectedIndex, 0)
    val visibleOffsets = -5..5

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .background(
                Brush.verticalGradient(
                    colors = listOf(palette.statusBarTop, palette.statusBarBottom)
                )
            )
            .border(width = 0.5.dp, color = palette.statusBarDivider)
            .alpha(if (isFocused) 1f else 0.45f),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            visibleOffsets.forEach { offset ->
                val idx = SearchEngine.wrapPickerIndex(safeIndex, offset)
                val key = keys[idx]
                val dist = abs(offset)
                val isCenter = offset == 0
                val itemAlpha = when (dist) {
                    0 -> 1f
                    1 -> 0.85f
                    2 -> 0.62f
                    3 -> 0.42f
                    4 -> 0.28f
                    else -> 0.16f
                }

                Box(
                    modifier = if (isCenter) {
                        Modifier
                            .width(32.dp)
                            .height(30.dp)
                            .clip(RoundedCornerShape(7.dp))
                            .background(
                                if (isFocused) {
                                    Brush.verticalGradient(
                                        colors = listOf(palette.selectionTop, palette.selectionBottom)
                                    )
                                } else {
                                    Brush.verticalGradient(
                                        colors = listOf(palette.dividerColor, palette.previewSurface)
                                    )
                                }
                            )
                            .border(
                                width = 0.9.dp,
                                color = if (isFocused) palette.selectionBorder else palette.secondaryText.copy(alpha = 0.35f),
                                shape = RoundedCornerShape(7.dp)
                            )
                    } else {
                        Modifier
                            .width(22.dp)
                            .height(28.dp)
                    },
                    contentAlignment = Alignment.Center
                ) {
                    val tint = if (isCenter && isFocused) {
                        palette.selectionText
                    } else {
                        palette.statusBarText.copy(alpha = itemAlpha)
                    }
                    Text(
                        text = key,
                        color = tint,
                        fontSize = when (dist) {
                            0 -> 15.sp
                            1 -> 12.5.sp
                            2 -> 11.5.sp
                            else -> 10.sp
                        },
                        fontWeight = if (isCenter) FontWeight.ExtraBold else FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun NormalKeyboardSearchContent(
    query: String,
    results: List<SearchResultItem>,
    selectedResultIndex: Int,
    activeSongUri: String?,
    totalSongs: Int,
    totalAlbums: Int,
    totalArtists: Int,
    onQueryChange: (String) -> Unit,
    onClearQuery: () -> Unit,
    onResultClick: (SearchResultItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalClickPodPalette.current
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current

    LaunchedEffect(Unit) {
        runCatching {
            focusRequester.requestFocus()
            keyboardController?.show()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            keyboardController?.hide()
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(palette.previewSurface)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(30.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(palette.screenBgTop)
                    .border(0.9.dp, palette.selectionTop.copy(alpha = 0.65f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Search,
                    contentDescription = "Search",
                    tint = palette.selectionTop,
                    modifier = Modifier.size(15.dp)
                )

                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (query.isEmpty()) {
                        Text(
                            text = "Search songs, artists, albums",
                            color = palette.secondaryText.copy(alpha = 0.72f),
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        textStyle = TextStyle(
                            color = palette.primaryText,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        cursorBrush = SolidColor(palette.selectionTop),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = { keyboardController?.hide() },
                            onDone = { keyboardController?.hide() }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester)
                    )
                }

                if (query.isNotEmpty()) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Clear search",
                        tint = palette.secondaryText,
                        modifier = Modifier
                            .size(16.dp)
                            .clickable(onClick = onClearQuery)
                    )
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.75.dp)
                .background(palette.dividerColor)
        )

        SearchResultsList(
            query = query,
            results = results,
            selectedIndex = selectedResultIndex,
            highlightSelection = results.isNotEmpty(),
            activeSongUri = activeSongUri,
            emptyBlankTitle = "Search Your Library",
            emptyBlankSubtitle = "$totalSongs songs · $totalAlbums albums · $totalArtists artists",
            emptyNoMatchSubtitle = "Try a different song, artist, or album name",
            onResultClick = { item ->
                keyboardController?.hide()
                onResultClick(item)
            },
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun SearchResultsList(
    query: String,
    results: List<SearchResultItem>,
    selectedIndex: Int,
    highlightSelection: Boolean,
    activeSongUri: String?,
    emptyBlankTitle: String,
    emptyBlankSubtitle: String,
    emptyNoMatchSubtitle: String,
    onResultClick: (SearchResultItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalClickPodPalette.current
    val safeSelected = selectedIndex.coerceIn(0, (results.size - 1).coerceAtLeast(0))
    val listState = rememberLazyListState()

    LaunchedEffect(query, results.size, safeSelected, highlightSelection) {
        if (highlightSelection && results.isNotEmpty()) {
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
        } else if (results.isNotEmpty()) {
            listState.scrollToItem(0)
        }
    }

    Box(modifier = modifier.fillMaxWidth()) {
        when {
            query.isBlank() -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = emptyBlankTitle,
                        color = palette.primaryText.copy(alpha = 0.82f),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = emptyBlankSubtitle,
                        color = palette.secondaryText,
                        fontSize = 10.sp,
                        textAlign = TextAlign.Center,
                        lineHeight = 14.sp
                    )
                }
            }
            results.isEmpty() -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = "No Matches for \"${query.trim()}\"",
                        color = palette.primaryText,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = emptyNoMatchSubtitle,
                        color = palette.secondaryText,
                        fontSize = 10.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }
            else -> {
                LazyColumn(
                    state = listState,
                    userScrollEnabled = true,
                    modifier = Modifier.fillMaxSize()
                ) {
                    itemsIndexed(results, key = { _, item -> item.key }) { index, item ->
                        SearchResultRow(
                            item = item,
                            isSelected = highlightSelection && index == safeSelected,
                            isPlayingHere = item.song?.contentUri == activeSongUri && activeSongUri != null,
                            onClick = { onResultClick(item) }
                        )
                    }
                }

                if (results.size > 5) {
                    val thumbFrac = (5f / results.size).coerceIn(0.14f, 0.8f)
                    val scrollFrac = safeSelected.toFloat() / (results.size - 1).coerceAtLeast(1)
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
        }
    }
}

@Composable
private fun SearchResultRow(
    item: SearchResultItem,
    isSelected: Boolean,
    isPlayingHere: Boolean,
    onClick: (() -> Unit)?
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
    val rowClickModifier = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier
    val primaryColor = if (isSelected) palette.selectionText else palette.primaryText
    val secondaryColor = if (isSelected) Color.White.copy(alpha = 0.82f) else palette.secondaryText
    val icon = when (item.type) {
        SearchResultType.ARTIST -> Icons.Filled.Person
        SearchResultType.ALBUM -> Icons.Filled.Album
        SearchResultType.SONG -> Icons.Filled.MusicNote
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(31.dp)
                .then(bgModifier)
                .then(rowClickModifier)
                .padding(horizontal = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = item.type.label,
                tint = if (isSelected) Color.White else palette.selectionTop.copy(alpha = 0.85f),
                modifier = Modifier.size(14.dp)
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = item.title,
                    color = primaryColor,
                    fontSize = 11.5.sp,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 13.sp
                )
                Text(
                    text = item.subtitle,
                    color = secondaryColor,
                    fontSize = 9.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 10.sp
                )
            }

            if (isPlayingHere) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                    contentDescription = "Currently playing",
                    tint = if (isSelected) Color.White else palette.selectionTop,
                    modifier = Modifier.size(13.dp)
                )
            } else if (item.type != SearchResultType.SONG) {
                Icon(
                    imageVector = Icons.Filled.ChevronRight,
                    contentDescription = null,
                    tint = if (isSelected) Color.White else palette.secondaryText.copy(alpha = 0.7f),
                    modifier = Modifier.size(15.dp)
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
