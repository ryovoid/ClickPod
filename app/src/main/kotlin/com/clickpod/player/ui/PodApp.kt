package com.clickpod.player.ui

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.BatteryManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.clickpod.player.data.SearchEngine
import com.clickpod.player.model.PodDestination
import com.clickpod.player.model.SearchMode
import com.clickpod.player.model.SleepTimerOption
import com.clickpod.player.model.WheelButton
import com.clickpod.player.ui.components.ClickWheel
import com.clickpod.player.ui.components.PodChassis
import com.clickpod.player.ui.components.PodStatusBar
import com.clickpod.player.ui.screens.AboutScreen
import com.clickpod.player.ui.screens.CoverFlowScreen
import com.clickpod.player.ui.screens.MenuListScreen
import com.clickpod.player.ui.screens.NowPlayingScreen
import com.clickpod.player.ui.screens.PermissionPromptScreen
import com.clickpod.player.ui.screens.ScanningScreen
import com.clickpod.player.ui.screens.SearchScreen
import com.clickpod.player.ui.screens.SleepStandbyScreen
import com.clickpod.player.ui.theme.ClickPodTheme
import com.clickpod.player.ui.theme.LocalClickPodPalette
import com.clickpod.player.viewmodel.PodViewModel

@Composable
fun PodApp(viewModel: PodViewModel = viewModel()) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsState()

    val requiredAudioPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }

    val permissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val audioGranted = grants[requiredAudioPermission] == true ||
            ContextCompat.checkSelfPermission(context, requiredAudioPermission) == PackageManager.PERMISSION_GRANTED
        viewModel.updateAudioPermission(audioGranted)
    }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            viewModel.addSafFolder(uri.toString())
        }
    }

    // Bind Click Wheel Center triggers for onboarding permission & Settings -> Add Music Folder
    LaunchedEffect(requiredAudioPermission) {
        viewModel.bindSystemLaunchers(
            onRequestAudioPermission = {
                val perms = buildList {
                    add(requiredAudioPermission)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        add(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
                permissionsLauncher.launch(perms.toTypedArray())
            },
            onOpenFolderPicker = {
                folderPickerLauncher.launch(null)
            }
        )
        val granted = ContextCompat.checkSelfPermission(context, requiredAudioPermission) ==
            PackageManager.PERMISSION_GRANTED
        viewModel.updateAudioPermission(granted)
    }

    // Live Android battery percentage & charging status for the iPod status bar
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent == null) return
                val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
                val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                val percent = if (level >= 0 && scale > 0) (level * 100) / scale else 100
                val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                    status == BatteryManager.BATTERY_STATUS_FULL
                viewModel.updateBattery(percent, charging)
            }
        }
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        val sticky = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            context.registerReceiver(receiver, filter)
        }
        sticky?.let { receiver.onReceive(context, it) }
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }

    // Track foreground lifecycle for fast, battery-friendly auto-detection of downloaded music
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> viewModel.setForegroundActive(true)
                Lifecycle.Event.ON_PAUSE -> viewModel.setForegroundActive(false)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.setForegroundActive(false)
        }
    }

    // Map Android system Back gesture/button to iPod MENU back when inside a submenu
    BackHandler(enabled = state.navStack.size > 1 || state.coverFlowFlippedAlbum != null) {
        viewModel.onWheelButtonTap(WheelButton.MENU)
    }

    ClickPodTheme(
        themeMode = state.settings.themeMode,
        accentColor = state.settings.accentColor
    ) {
        val palette = LocalClickPodPalette.current
        PodChassis(
            isHoldLocked = state.isHoldLocked,
            onToggleHold = { viewModel.toggleHoldSwitch() },
            backlightDimAlpha = state.settings.backlightLevel.dimAlpha,
            expandScreenForIme = state.currentDestination is PodDestination.Search &&
                state.settings.searchMode == SearchMode.NORMAL,
            screenContent = {
                Box(modifier = Modifier.fillMaxSize()) {
                    if (state.isSleeping) {
                        SleepStandbyScreen(playback = state.playback)
                    } else {
                        Column(modifier = Modifier.fillMaxSize()) {
                            PodStatusBar(
                                title = if (!state.hasAudioPermission) "ClickPod" else state.currentDestination.title,
                                isPlaying = state.playback.isPlaying,
                                hasActiveTrack = state.playback.currentSong != null,
                                isHoldLocked = state.isHoldLocked,
                                hasSleepTimer = state.playback.sleepTimerOption != SleepTimerOption.OFF,
                                batteryPercent = state.batteryPercent,
                                isCharging = state.isCharging,
                                holdPulseToken = state.holdPulseToken
                            )

                            Box(modifier = Modifier.weight(1f)) {
                                when {
                                    !state.hasAudioPermission -> PermissionPromptScreen()
                                    state.isScanning && state.songs.isEmpty() -> ScanningScreen()
                                    else -> {
                                        val dir = state.navDirection
                                        AnimatedContent(
                                            targetState = state.currentEntry.destination,
                                            transitionSpec = {
                                                if (dir >= 0) {
                                                    (slideInHorizontally { it } + fadeIn()) togetherWith
                                                        (slideOutHorizontally { -it / 3 } + fadeOut())
                                                } else {
                                                    (slideInHorizontally { -it / 3 } + fadeIn()) togetherWith
                                                        (slideOutHorizontally { it } + fadeOut())
                                                }
                                            },
                                            label = "podScreenNav"
                                        ) { dest ->
                                            val fallbackArts = remember(state.albums, state.songs) {
                                                buildList {
                                                    state.albums.forEach { album ->
                                                        album.albumArtUri?.let(::add)
                                                    }
                                                    state.songs.forEach { song ->
                                                        song.albumArtUri?.let(::add)
                                                    }
                                                }.distinct().take(50)
                                            }
                                            when (dest) {
                                                is PodDestination.NowPlaying -> NowPlayingScreen(
                                                    playback = state.playback,
                                                    wheelMode = state.nowPlayingWheelMode,
                                                    showVolumeOverlay = state.showVolumeOverlay,
                                                    lyricsText = state.lyricsText,
                                                    lyricsScrollIndex = state.lyricsScrollIndex
                                                )
                                                is PodDestination.CoverFlow -> CoverFlowScreen(
                                                    albums = state.albums,
                                                    selectedAlbumIndex = state.coverFlowIndex,
                                                    flippedAlbum = state.coverFlowFlippedAlbum,
                                                    selectedTrackIndex = state.coverFlowTrackIndex
                                                )
                                                is PodDestination.Search -> {
                                                    val searchResults = remember(
                                                        state.searchQuery,
                                                        state.artists,
                                                        state.albums,
                                                        state.songs
                                                    ) {
                                                        SearchEngine.search(
                                                            query = state.searchQuery,
                                                            artists = state.artists,
                                                            albums = state.albums,
                                                            songs = state.songs
                                                        )
                                                    }
                                                    SearchScreen(
                                                        searchMode = state.settings.searchMode,
                                                        query = state.searchQuery,
                                                        fastScrollLetter = state.fastScrollLetter,
                                                        results = searchResults,
                                                        focus = state.searchFocus,
                                                        pickerIndex = state.searchPickerIndex,
                                                        selectedResultIndex = state.searchResultIndex,
                                                        activeSongUri = state.playback.currentSong?.contentUri,
                                                        totalSongs = state.songs.size,
                                                        totalAlbums = state.albums.size,
                                                        totalArtists = state.artists.size,
                                                        onQueryChange = { viewModel.onSearchQueryChanged(it) },
                                                        onClearQuery = { viewModel.onSearchClear() },
                                                        onResultClick = { viewModel.onSearchResultClick(it) }
                                                    )
                                                }
                                                is PodDestination.About -> AboutScreen(
                                                    songs = state.songs,
                                                    albumCount = state.albums.size,
                                                    artistCount = state.artists.size,
                                                    folderCount = state.settings.safFolderUris.size
                                                )
                                                is PodDestination.Settings -> MenuListScreen(
                                                    items = viewModel.buildMenuItems(state, dest),
                                                    selectedIndex = state.navStack.lastOrNull { it.destination == dest }?.selectedIndex ?: 0,
                                                    layoutMode = state.settings.layoutMode,
                                                    allowSplitScreen = false,
                                                    fastScrollLetter = null,
                                                    playback = state.playback,
                                                    previewFallbackArtUris = fallbackArts
                                                )
                                                else -> {
                                                    val items = viewModel.buildMenuItems(state, dest)
                                                    val selIndex = state.navStack.lastOrNull { it.destination == dest }?.selectedIndex ?: 0
                                                    val allowSplit = dest is PodDestination.Home ||
                                                        dest is PodDestination.Music ||
                                                        dest is PodDestination.Albums ||
                                                        dest is PodDestination.Artists ||
                                                        dest is PodDestination.Songs
                                                    val emptyText = when (dest) {
                                                        is PodDestination.Songs -> "No audio files found.\nAdd music or open Settings → Add Music Folder."
                                                        is PodDestination.PlaylistSongs ->
                                                            if (dest.playlistId == "on_the_go") "Hold Center (●) on any song\nto add it to On-The-Go."
                                                            else "No matching songs yet."
                                                        else -> "No Items"
                                                    }
                                                    MenuListScreen(
                                                        items = items,
                                                        selectedIndex = selIndex,
                                                        layoutMode = state.settings.layoutMode,
                                                        allowSplitScreen = allowSplit,
                                                        fastScrollLetter = state.fastScrollLetter,
                                                        playback = state.playback,
                                                        previewFallbackArtUris = fallbackArts,
                                                        emptyMessage = emptyText,
                                                        listLetterHint = state.listLetterHint,
                                                        useSongDeckSlideshow = dest is PodDestination.Songs
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Fleeting iPod-style toast pill inside the LCD screen
                    state.toastMessage?.let { msg ->
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 14.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(palette.badgeBg)
                                .border(0.75.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(8.dp))
                                .padding(horizontal = 12.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = msg,
                                color = palette.badgeText,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            },
            wheelContent = {
                ClickWheel(
                    degreesPerTick = state.settings.wheelSpeed.degreesPerTick,
                    isHoldLocked = state.isHoldLocked,
                    onRotate = { steps, isFast -> viewModel.onWheelRotate(steps, isFast) },
                    onButtonTap = { btn -> viewModel.onWheelButtonTap(btn) },
                    onMenuHold = { viewModel.onMenuHold() },
                    onCenterHold = { viewModel.onCenterHold() },
                    onPlayPauseHold = { viewModel.onPlayPauseHold() },
                    onSeekHoldStep = { dir -> viewModel.onSeekHoldStep(dir) },
                    onSeekHoldEnd = { viewModel.onSeekHoldEnd() },
                    onLockedInteraction = { viewModel.onLockedWheelTouch() }
                )
            }
        )
    }
}
