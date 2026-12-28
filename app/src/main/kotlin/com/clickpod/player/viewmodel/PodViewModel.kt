package com.clickpod.player.viewmodel

import android.app.Application
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.clickpod.player.audio.AudioEffectsBridge
import com.clickpod.player.audio.ClickFeedback
import com.clickpod.player.audio.FlacHeaderHelper
import com.clickpod.player.audio.PlayerController
import com.clickpod.player.data.LyricsParser
import com.clickpod.player.data.MusicRepository
import com.clickpod.player.data.SearchEngine
import com.clickpod.player.data.SearchResultItem
import com.clickpod.player.data.SearchResultType
import com.clickpod.player.data.UserLibraryStore
import com.clickpod.player.model.BacklightLevel
import com.clickpod.player.model.ClickerMode
import com.clickpod.player.model.MenuRowAction
import com.clickpod.player.model.MenuRowItem
import com.clickpod.player.model.NowPlayingWheelMode
import com.clickpod.player.model.PodAccentColor
import com.clickpod.player.model.PodDestination
import com.clickpod.player.model.PodEqPreset
import com.clickpod.player.model.PodLayoutMode
import com.clickpod.player.model.PodNavEntry
import com.clickpod.player.model.PodRepeatMode
import com.clickpod.player.model.PodSettings
import com.clickpod.player.model.PodThemeMode
import com.clickpod.player.model.PodUiState
import com.clickpod.player.model.SearchFocus
import com.clickpod.player.model.SearchMode
import com.clickpod.player.model.SleepTimerOption
import com.clickpod.player.model.Song
import com.clickpod.player.model.WheelButton
import com.clickpod.player.model.WheelSpeed
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class PodViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val store = UserLibraryStore(appContext)
    private val repository = MusicRepository(appContext)
    private val feedback = ClickFeedback(appContext)

    private val _uiState = MutableStateFlow(PodUiState())
    val uiState: StateFlow<PodUiState> = _uiState.asStateFlow()

    private val playerController = PlayerController(
        context = appContext,
        onPlaybackEvent = { syncPlaybackSnapshot() },
        onSongChanged = { song -> handleSongChanged(song) }
    )

    private var cachedMeta = emptyMap<String, com.clickpod.player.model.UserSongMeta>()
    private var fastScrollJob: Job? = null
    private var letterHintJob: Job? = null
    private var volumeOverlayJob: Job? = null
    private var toastJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var seekHoldCount = 0
    private var lyricsJob: Job? = null
    private var scanJob: Job? = null
    private var observerDebounceJob: Job? = null
    private var autoPollJob: Job? = null
    private var pendingRescan = false
    private var pendingRescanSilent = true
    private var hasCompletedInitialScan = false
    private var lastMediaSignature: MusicRepository.MediaStoreSignature? = null
    private var isForegroundActive = false
    private var mediaObserverRegistered = false
    private var pendingPermissionRequest: (() -> Unit)? = null
    private var pendingFolderPicker: (() -> Unit)? = null

    private val mediaStoreObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean, uri: Uri?) {
            scheduleSilentRescan(debounceMs = MEDIA_OBSERVER_DEBOUNCE_MS)
        }
    }

    init {
        viewModelScope.launch {
            val saved = store.getSnapshot()
            cachedMeta = saved.songMeta
            _uiState.update {
                it.copy(
                    settings = saved.settings,
                    onTheGoIds = saved.onTheGoIds,
                    playback = it.playback.copy(
                        shuffleEnabled = saved.settings.shuffleEnabled,
                        repeatMode = saved.settings.repeatMode
                    )
                )
            }
            AudioEffectsBridge.applyPreset(saved.settings.eqPreset)
            if (_uiState.value.hasAudioPermission) {
                scanLibrary()
            }
        }

        viewModelScope.launch {
            playerController.connect()
            syncPlaybackSnapshot()
        }

        viewModelScope.launch {
            AudioEffectsBridge.eqSupported.collect { supported ->
                _uiState.update { it.copy(eqSupported = supported) }
            }
        }

        viewModelScope.launch {
            AudioEffectsBridge.activeDecoderInfo.collect { info ->
                _uiState.update { it.copy(playback = it.playback.copy(activeDecoderInfo = info)) }
            }
        }

        // Poll position cleanly while playing
        viewModelScope.launch {
            while (true) {
                if (_uiState.value.playback.isPlaying) {
                    syncPlaybackSnapshot()
                }
                delay(350L)
            }
        }
    }

    fun bindSystemLaunchers(
        onRequestAudioPermission: () -> Unit,
        onOpenFolderPicker: () -> Unit
    ) {
        pendingPermissionRequest = onRequestAudioPermission
        pendingFolderPicker = onOpenFolderPicker
    }

    fun updateAudioPermission(granted: Boolean) {
        val wasGranted = _uiState.value.hasAudioPermission
        _uiState.update { it.copy(hasAudioPermission = granted) }
        if (granted) {
            registerMediaObserver()
            if (isForegroundActive) startForegroundLibraryPoll()
            if (!wasGranted) {
                scanLibrary()
            }
        } else {
            unregisterMediaObserver()
            stopForegroundLibraryPoll()
        }
    }

    fun setForegroundActive(active: Boolean) {
        isForegroundActive = active
        if (active && _uiState.value.hasAudioPermission) {
            registerMediaObserver()
            startForegroundLibraryPoll()
            if (hasCompletedInitialScan) {
                scheduleSilentRescan(debounceMs = 400L)
            }
        } else {
            stopForegroundLibraryPoll()
        }
    }

    private fun registerMediaObserver() {
        if (mediaObserverRegistered) return
        runCatching {
            appContext.contentResolver.registerContentObserver(
                MusicRepository.audioCollectionUri(),
                true,
                mediaStoreObserver
            )
            mediaObserverRegistered = true
        }
    }

    private fun unregisterMediaObserver() {
        if (!mediaObserverRegistered) return
        runCatching {
            appContext.contentResolver.unregisterContentObserver(mediaStoreObserver)
        }
        mediaObserverRegistered = false
    }

    private fun startForegroundLibraryPoll() {
        if (autoPollJob?.isActive == true) return
        autoPollJob = viewModelScope.launch {
            while (isForegroundActive && _uiState.value.hasAudioPermission) {
                delay(AUTO_POLL_INTERVAL_MS)
                if (!hasCompletedInitialScan) continue
                val currentSig = repository.computeMediaStoreSignature()
                if (lastMediaSignature != null && currentSig != lastMediaSignature) {
                    scanLibrary(silent = true)
                }
            }
        }
    }

    private fun stopForegroundLibraryPoll() {
        autoPollJob?.cancel()
        autoPollJob = null
    }

    private fun scheduleSilentRescan(debounceMs: Long) {
        if (!_uiState.value.hasAudioPermission) return
        observerDebounceJob?.cancel()
        observerDebounceJob = viewModelScope.launch {
            delay(debounceMs)
            scanLibrary(silent = true)
        }
    }

    fun updateBattery(percent: Int, isCharging: Boolean) {
        _uiState.update {
            it.copy(
                batteryPercent = percent.coerceIn(0, 100),
                isCharging = isCharging
            )
        }
    }

    fun toggleHoldSwitch() {
        val nextLocked = !_uiState.value.isHoldLocked
        feedback.buttonClick(
            clickerMode = _uiState.value.settings.clickerMode,
            hapticsEnabled = _uiState.value.settings.hapticsEnabled
        )
        _uiState.update { it.copy(isHoldLocked = nextLocked) }
        showToast(if (nextLocked) "Hold Locked" else "Hold Off")
    }

    fun onLockedWheelTouch() {
        feedback.holdLockedPulse(_uiState.value.settings.hapticsEnabled)
        _uiState.update { it.copy(holdPulseToken = it.holdPulseToken + 1) }
    }

    fun addSafFolder(treeUri: String) {
        viewModelScope.launch {
            store.addSafFolder(treeUri)
            val updated = _uiState.value.settings.safFolderUris.let {
                if (treeUri in it) it else it + treeUri
            }
            _uiState.update { it.copy(settings = it.settings.copy(safFolderUris = updated)) }
            showToast("Folder Added")
            scanLibrary()
        }
    }

    fun scanLibrary(silent: Boolean = false) {
        if (scanJob?.isActive == true) {
            pendingRescan = true
            pendingRescanSilent = pendingRescanSilent && silent
            return
        }
        scanJob = viewModelScope.launch {
            if (!silent) {
                _uiState.update { it.copy(isScanning = true) }
            }
            val latest = store.getSnapshot()
            cachedMeta = latest.songMeta
            val signature = repository.computeMediaStoreSignature()
            val songs = repository.scanLibrary(
                safFolderUris = latest.settings.safFolderUris,
                metaMap = latest.songMeta,
                includeRecordings = latest.settings.showRecordings
            )
            lastMediaSignature = signature

            val prevSongs = _uiState.value.songs
            val changed = !hasCompletedInitialScan || songs != prevSongs
            val prevUris = prevSongs.mapTo(HashSet()) { it.contentUri }
            val addedCount = songs.count { it.contentUri !in prevUris }
            val wasInitial = !hasCompletedInitialScan
            hasCompletedInitialScan = true

            if (changed) {
                val albums = MusicRepository.buildAlbums(songs)
                val artists = MusicRepository.buildArtists(albums, songs)
                val genres = MusicRepository.buildGenres(songs)
                _uiState.update { state ->
                    val clampedCover = state.coverFlowIndex.coerceIn(0, (albums.size - 1).coerceAtLeast(0))
                    state.copy(
                        isScanning = false,
                        songs = songs,
                        albums = albums,
                        artists = artists,
                        genres = genres,
                        coverFlowIndex = clampedCover
                    )
                }
                if (silent && !wasInitial && addedCount > 0) {
                    showToast(if (addedCount == 1) "1 new song added" else "$addedCount new songs added")
                }
            } else if (!silent) {
                _uiState.update { it.copy(isScanning = false) }
            }

            if (pendingRescan) {
                val runSilent = pendingRescanSilent
                pendingRescan = false
                pendingRescanSilent = true
                scanJob = null
                scanLibrary(silent = runSilent)
            }
        }
    }

    // ---- Pure Click Wheel Input Handlers ----

    fun onWheelRotate(rawSteps: Int, isFastSpin: Boolean) {
        if (rawSteps == 0) return
        val state = _uiState.value
        if (state.isSleeping || !state.hasAudioPermission) return

        feedback.wheelTick(
            clickerMode = state.settings.clickerMode,
            hapticsEnabled = state.settings.hapticsEnabled,
            isPlaying = state.playback.isPlaying
        )

        when (state.currentDestination) {
            is PodDestination.NowPlaying -> handleNowPlayingWheel(rawSteps)
            is PodDestination.CoverFlow -> handleCoverFlowWheel(rawSteps)
            is PodDestination.Search -> handleSearchWheel(rawSteps)
            is PodDestination.About -> Unit
            is PodDestination.Settings -> moveMenuSelection(rawSteps, settingsRows(state.settings).size, null)
            else -> {
                val items = buildMenuItems(state)
                val initials = alphabetInitialsFor(state.currentDestination, items)
                if (initials != null && isFastSpin && items.size >= 8) {
                    val current = state.currentEntry.selectedIndex.coerceIn(0, items.lastIndex)
                    val direction = if (rawSteps > 0) 1 else -1
                    val targetIdx = SearchEngine.findNextLetterIndex(initials, current, direction)
                    jumpMenuToIndex(targetIdx, initials[targetIdx])
                } else {
                    moveMenuSelection(rawSteps, items.size, initials)
                }
            }
        }
    }

    fun onWheelButtonTap(button: WheelButton) {
        val state = _uiState.value
        feedback.buttonClick(
            clickerMode = state.settings.clickerMode,
            hapticsEnabled = state.settings.hapticsEnabled,
            isPlaying = state.playback.isPlaying
        )

        // Pressing any button wakes OLED standby screen
        if (state.isSleeping) {
            _uiState.update { it.copy(isSleeping = false) }
            return
        }

        // Onboarding permission screen responds purely to Center button
        if (!state.hasAudioPermission) {
            if (button == WheelButton.CENTER) {
                pendingPermissionRequest?.invoke()
            }
            return
        }

        when (button) {
            WheelButton.PLAY_PAUSE -> playerController.togglePlayPause()
            WheelButton.NEXT -> {
                if (state.currentDestination is PodDestination.Search &&
                    state.settings.searchMode == SearchMode.CLASSIC &&
                    state.searchFocus == SearchFocus.PICKER
                ) {
                    jumpToSearchResults()
                } else {
                    playerController.skipNext()
                }
            }
            WheelButton.PREV -> {
                if (state.currentDestination is PodDestination.Search &&
                    state.settings.searchMode == SearchMode.CLASSIC &&
                    state.searchFocus == SearchFocus.PICKER
                ) {
                    backspaceSearchQuery()
                } else {
                    playerController.skipPreviousOrRestart()
                }
            }
            WheelButton.MENU -> handleMenuTap()
            WheelButton.CENTER -> handleCenterTap()
        }
    }

    fun onMenuHold() {
        val state = _uiState.value
        if (state.isSleeping) {
            _uiState.update { it.copy(isSleeping = false) }
            return
        }
        feedback.buttonClick(state.settings.clickerMode, state.settings.hapticsEnabled)
        _uiState.update {
            it.copy(
                navStack = listOf(PodNavEntry(PodDestination.Home, 0)),
                navDirection = -1,
                coverFlowFlippedAlbum = null,
                fastScrollLetter = null,
                listLetterHint = null,
                searchQuery = "",
                searchFocus = SearchFocus.PICKER,
                searchPickerIndex = 0,
                searchResultIndex = 0
            )
        }
    }

    fun onCenterHold() {
        val state = _uiState.value
        if (state.isSleeping || !state.hasAudioPermission) return
        if (state.currentDestination is PodDestination.Search &&
            state.settings.searchMode == SearchMode.CLASSIC &&
            state.searchFocus == SearchFocus.PICKER
        ) {
            return
        }
        val targetSong: Song? = when (state.currentDestination) {
            is PodDestination.NowPlaying -> state.playback.currentSong
            is PodDestination.CoverFlow -> state.coverFlowFlippedAlbum?.songs?.getOrNull(state.coverFlowTrackIndex)
            is PodDestination.Search -> searchResults(state).getOrNull(state.searchResultIndex)?.song
            else -> buildMenuItems(state).getOrNull(state.currentEntry.selectedIndex)?.song
        }
        if (targetSong != null) {
            feedback.buttonClick(state.settings.clickerMode, state.settings.hapticsEnabled)
            viewModelScope.launch {
                val added = store.toggleOnTheGo(targetSong.id)
                val updatedIds = if (added) {
                    (_uiState.value.onTheGoIds + targetSong.id).distinct()
                } else {
                    _uiState.value.onTheGoIds - targetSong.id
                }
                _uiState.update { it.copy(onTheGoIds = updatedIds) }
                showToast(if (added) "Added to On-The-Go" else "Removed from On-The-Go")
            }
        }
    }

    fun onPlayPauseHold() {
        val state = _uiState.value
        feedback.buttonClick(state.settings.clickerMode, state.settings.hapticsEnabled)
        _uiState.update { it.copy(isSleeping = !it.isSleeping) }
    }

    fun onSeekHoldStep(direction: Int) {
        val state = _uiState.value
        if (state.isSleeping) return
        if (state.currentDestination is PodDestination.Search &&
            state.settings.searchMode == SearchMode.CLASSIC &&
            state.searchFocus == SearchFocus.PICKER
        ) {
            if (direction < 0) backspaceSearchQuery()
            return
        }
        if (state.playback.currentSong == null) return
        seekHoldCount++
        val magnitudeMs = when {
            seekHoldCount > 12 -> 10_000L
            seekHoldCount > 5 -> 5_000L
            else -> 2_500L
        }
        val ok = playerController.seekBy(direction * magnitudeMs)
        if (!ok && seekHoldCount == 1) {
            showToast("Cannot seek this audio file")
        }
    }

    fun onSeekHoldEnd() {
        seekHoldCount = 0
    }

    private fun handleMenuTap() {
        val state = _uiState.value
        if (state.currentDestination is PodDestination.Search &&
            state.settings.searchMode == SearchMode.CLASSIC &&
            state.searchFocus == SearchFocus.RESULTS
        ) {
            _uiState.update { it.copy(searchFocus = SearchFocus.PICKER) }
            return
        }
        if (state.currentDestination is PodDestination.CoverFlow && state.coverFlowFlippedAlbum != null) {
            _uiState.update { it.copy(coverFlowFlippedAlbum = null, coverFlowTrackIndex = 0) }
            return
        }
        if (state.navStack.size > 1) {
            _uiState.update {
                it.copy(
                    navStack = it.navStack.dropLast(1),
                    navDirection = -1,
                    fastScrollLetter = null,
                    listLetterHint = null,
                    showVolumeOverlay = false
                )
            }
        }
    }

    private fun handleCenterTap() {
        val state = _uiState.value
        when (state.currentDestination) {
            is PodDestination.NowPlaying -> cycleNowPlayingWheelMode()
            is PodDestination.CoverFlow -> {
                val flipped = state.coverFlowFlippedAlbum
                if (flipped != null) {
                    val idx = state.coverFlowTrackIndex.coerceIn(0, (flipped.songs.size - 1).coerceAtLeast(0))
                    if (flipped.songs.isNotEmpty()) {
                        startPlayback(flipped.songs, idx)
                        pushDestination(PodDestination.NowPlaying)
                    }
                } else {
                    val album = state.albums.getOrNull(state.coverFlowIndex)
                    if (album != null) {
                        _uiState.update { it.copy(coverFlowFlippedAlbum = album, coverFlowTrackIndex = 0) }
                    }
                }
            }
            is PodDestination.Search -> handleSearchCenterTap()
            is PodDestination.Settings -> activateSettingsRow(state.currentEntry.selectedIndex)
            is PodDestination.About -> handleMenuTap()
            else -> {
                val items = buildMenuItems(state)
                val selected = items.getOrNull(state.currentEntry.selectedIndex) ?: return
                executeMenuItem(selected, items)
            }
        }
    }

    private fun handleNowPlayingWheel(steps: Int) {
        val state = _uiState.value
        val song = state.playback.currentSong ?: return
        when (state.nowPlayingWheelMode) {
            NowPlayingWheelMode.VOLUME -> {
                playerController.adjustVolumeSteps(steps.coerceIn(-2, 2))
                triggerVolumeOverlay()
            }
            NowPlayingWheelMode.SCRUB -> {
                val scrubMs = (steps * 2_500L)
                if (!playerController.seekBy(scrubMs)) {
                    showToast("Cannot seek this audio file")
                }
            }
            NowPlayingWheelMode.RATING -> {
                val delta = if (steps > 0) 1 else -1
                val nextRating = (song.rating + delta).coerceIn(0, 5)
                if (nextRating != song.rating) {
                    updateSongRating(song, nextRating)
                }
            }
            NowPlayingWheelMode.LYRICS -> {
                val lineCount = state.lyricsText?.lines()?.size ?: 1
                val next = (state.lyricsScrollIndex + steps).coerceIn(0, (lineCount - 1).coerceAtLeast(0))
                _uiState.update { it.copy(lyricsScrollIndex = next) }
            }
        }
    }

    private fun cycleNowPlayingWheelMode() {
        val next = when (_uiState.value.nowPlayingWheelMode) {
            NowPlayingWheelMode.VOLUME -> NowPlayingWheelMode.SCRUB
            NowPlayingWheelMode.SCRUB -> NowPlayingWheelMode.RATING
            NowPlayingWheelMode.RATING -> NowPlayingWheelMode.LYRICS
            NowPlayingWheelMode.LYRICS -> NowPlayingWheelMode.VOLUME
        }
        _uiState.update {
            it.copy(
                nowPlayingWheelMode = next,
                showVolumeOverlay = next == NowPlayingWheelMode.VOLUME,
                lyricsScrollIndex = 0
            )
        }
        if (next == NowPlayingWheelMode.VOLUME) {
            triggerVolumeOverlay()
        } else {
            volumeOverlayJob?.cancel()
        }
        if (next == NowPlayingWheelMode.LYRICS) {
            _uiState.value.playback.currentSong?.let { loadLyricsFor(it) }
        }
    }

    private fun triggerVolumeOverlay() {
        volumeOverlayJob?.cancel()
        _uiState.update { it.copy(showVolumeOverlay = true) }
        volumeOverlayJob = viewModelScope.launch {
            delay(2_400L)
            _uiState.update { it.copy(showVolumeOverlay = false) }
        }
    }

    private fun handleCoverFlowWheel(steps: Int) {
        val state = _uiState.value
        val flipped = state.coverFlowFlippedAlbum
        if (flipped != null) {
            val next = (state.coverFlowTrackIndex + steps).coerceIn(0, (flipped.songs.size - 1).coerceAtLeast(0))
            _uiState.update { it.copy(coverFlowTrackIndex = next) }
        } else {
            val step = steps.coerceIn(-2, 2)
            val next = (state.coverFlowIndex + step).coerceIn(0, (state.albums.size - 1).coerceAtLeast(0))
            _uiState.update { it.copy(coverFlowIndex = next) }
        }
    }

    private fun alphabetInitialsFor(dest: PodDestination, items: List<MenuRowItem>): List<Char>? {
        if (items.isEmpty()) return null
        return when (dest) {
            is PodDestination.Songs, is PodDestination.GenreSongs ->
                items.map { it.song?.sortInitial ?: initialOf(it.title) }
            is PodDestination.Artists, is PodDestination.Albums, is PodDestination.Genres ->
                items.map { initialOf(it.title) }
            else -> null
        }
    }

    private fun initialOf(text: String): Char {
        val ch = text.trim().firstOrNull()?.uppercaseChar() ?: '#'
        return if (ch in 'A'..'Z') ch else '#'
    }

    private fun jumpMenuToIndex(targetIndex: Int, letter: Char) {
        _uiState.update { state ->
            val updatedTop = state.currentEntry.copy(selectedIndex = targetIndex)
            state.copy(
                navStack = state.navStack.dropLast(1) + updatedTop,
                fastScrollLetter = letter,
                listLetterHint = null
            )
        }
        letterHintJob?.cancel()
        flashFastScrollLetter(letter, durationMs = 850L)
    }

    private fun flashFastScrollLetter(letter: Char, durationMs: Long = 600L) {
        fastScrollJob?.cancel()
        _uiState.update { it.copy(fastScrollLetter = letter) }
        fastScrollJob = viewModelScope.launch {
            delay(durationMs)
            _uiState.update { it.copy(fastScrollLetter = null) }
        }
    }

    private fun moveMenuSelection(steps: Int, count: Int, initials: List<Char>?) {
        if (count <= 0) return
        val current = _uiState.value.currentEntry.selectedIndex
        val next = (current + steps).coerceIn(0, count - 1)
        val letter = initials?.getOrNull(next)

        _uiState.update { state ->
            val updatedTop = state.currentEntry.copy(selectedIndex = next)
            state.copy(
                navStack = state.navStack.dropLast(1) + updatedTop,
                listLetterHint = letter
            )
        }

        if (letter != null) {
            letterHintJob?.cancel()
            letterHintJob = viewModelScope.launch {
                delay(900L)
                _uiState.update { it.copy(listLetterHint = null) }
            }
        }
    }

    private fun executeMenuItem(item: MenuRowItem, currentList: List<MenuRowItem>) {
        when (item.action) {
            MenuRowAction.OPEN_MUSIC -> pushDestination(PodDestination.Music)
            MenuRowAction.OPEN_COVER_FLOW -> {
                _uiState.update { it.copy(coverFlowFlippedAlbum = null, coverFlowTrackIndex = 0) }
                pushDestination(PodDestination.CoverFlow)
            }
            MenuRowAction.OPEN_PLAYLISTS -> pushDestination(PodDestination.Playlists)
            MenuRowAction.OPEN_ARTISTS -> pushDestination(PodDestination.Artists)
            MenuRowAction.OPEN_ALBUMS -> pushDestination(PodDestination.Albums)
            MenuRowAction.OPEN_SONGS -> pushDestination(PodDestination.Songs)
            MenuRowAction.OPEN_GENRES -> pushDestination(PodDestination.Genres)
            MenuRowAction.OPEN_NOW_PLAYING -> pushDestination(PodDestination.NowPlaying)
            MenuRowAction.OPEN_SEARCH -> {
                _uiState.update {
                    it.copy(
                        searchQuery = "",
                        searchFocus = SearchFocus.PICKER,
                        searchPickerIndex = 0,
                        searchResultIndex = 0,
                        fastScrollLetter = null
                    )
                }
                pushDestination(PodDestination.Search)
            }
            MenuRowAction.OPEN_SETTINGS -> pushDestination(PodDestination.Settings)
            MenuRowAction.SHUFFLE_ALL -> {
                val all = _uiState.value.songs
                if (all.isNotEmpty()) {
                    val shuffled = all.shuffled()
                    updateSetting { it.copy(shuffleEnabled = true) }
                    playerController.setShuffle(true)
                    startPlayback(shuffled, 0)
                    pushDestination(PodDestination.NowPlaying)
                } else {
                    showToast("No Songs Found")
                }
            }
            MenuRowAction.OPEN_ON_THE_GO -> pushDestination(PodDestination.PlaylistSongs("on_the_go", "On-The-Go"))
            MenuRowAction.OPEN_TOP_RATED -> pushDestination(PodDestination.PlaylistSongs("top_rated", "Top Rated"))
            MenuRowAction.OPEN_MOST_PLAYED -> pushDestination(PodDestination.PlaylistSongs("most_played", "Most Played"))
            MenuRowAction.OPEN_RECENTLY_PLAYED -> pushDestination(PodDestination.PlaylistSongs("recent_played", "Recently Played"))
            MenuRowAction.OPEN_RECENTLY_ADDED -> pushDestination(PodDestination.PlaylistSongs("recent_added", "Recently Added"))
            MenuRowAction.OPEN_ARTIST -> pushDestination(PodDestination.ArtistAlbums(item.refName))
            MenuRowAction.OPEN_ALBUM -> pushDestination(PodDestination.AlbumSongs(item.refName, item.title))
            MenuRowAction.OPEN_GENRE -> pushDestination(PodDestination.GenreSongs(item.refName))
            MenuRowAction.PLAY_SONG -> {
                val songList = currentList.mapNotNull { it.song }
                val idx = songList.indexOfFirst { it.contentUri == item.song?.contentUri }.coerceAtLeast(0)
                if (songList.isNotEmpty()) {
                    startPlayback(songList, idx)
                    pushDestination(PodDestination.NowPlaying)
                }
            }
            MenuRowAction.CLEAR_ON_THE_GO -> {
                viewModelScope.launch {
                    store.clearOnTheGo()
                    _uiState.update { it.copy(onTheGoIds = emptyList()) }
                    showToast("On-The-Go Cleared")
                }
            }
        }
    }

    private enum class SettingsRowId {
        THEME,
        ACCENT,
        LAYOUT,
        CLICKER,
        HAPTICS,
        WHEEL_SPEED,
        SEARCH_MODE,
        EQ,
        SHUFFLE,
        REPEAT,
        SLEEP_TIMER,
        BACKLIGHT,
        RECORDINGS,
        ADD_FOLDER,
        RESCAN,
        ABOUT
    }

    private fun activateSettingsRow(index: Int) {
        val settings = _uiState.value.settings
        val rowId = SettingsRowId.entries.getOrNull(index) ?: return
        when (rowId) {
            SettingsRowId.THEME -> updateSetting { it.copy(themeMode = nextEnum(settings.themeMode)) }
            SettingsRowId.ACCENT -> updateSetting { it.copy(accentColor = nextEnum(settings.accentColor)) }
            SettingsRowId.LAYOUT -> updateSetting { it.copy(layoutMode = nextEnum(settings.layoutMode)) }
            SettingsRowId.CLICKER -> updateSetting { it.copy(clickerMode = nextEnum(settings.clickerMode)) }
            SettingsRowId.HAPTICS -> updateSetting { it.copy(hapticsEnabled = !settings.hapticsEnabled) }
            SettingsRowId.WHEEL_SPEED -> updateSetting { it.copy(wheelSpeed = nextEnum(settings.wheelSpeed)) }
            SettingsRowId.SEARCH_MODE -> {
                val nextMode = nextEnum(settings.searchMode)
                updateSetting { it.copy(searchMode = nextMode) }
                _uiState.update {
                    it.copy(
                        searchFocus = SearchFocus.PICKER,
                        searchResultIndex = 0
                    )
                }
                showToast("Search: ${nextMode.label}")
            }
            SettingsRowId.EQ -> {
                val nextEq = nextEnum(settings.eqPreset)
                updateSetting { it.copy(eqPreset = nextEq) }
                AudioEffectsBridge.applyPreset(nextEq)
            }
            SettingsRowId.SHUFFLE -> {
                val nextShuffle = !settings.shuffleEnabled
                updateSetting { it.copy(shuffleEnabled = nextShuffle) }
                playerController.setShuffle(nextShuffle)
            }
            SettingsRowId.REPEAT -> {
                val nextRepeat = nextEnum(settings.repeatMode)
                updateSetting { it.copy(repeatMode = nextRepeat) }
                playerController.setRepeatMode(nextRepeat)
            }
            SettingsRowId.SLEEP_TIMER -> cycleSleepTimer()
            SettingsRowId.BACKLIGHT -> updateSetting { it.copy(backlightLevel = nextEnum(settings.backlightLevel)) }
            SettingsRowId.RECORDINGS -> {
                val nextShow = !settings.showRecordings
                updateSetting { it.copy(showRecordings = nextShow) }
                scanLibrary()
                showToast(if (nextShow) "Recordings: Shown" else "Recordings: Hidden")
            }
            SettingsRowId.ADD_FOLDER -> pendingFolderPicker?.invoke()
            SettingsRowId.RESCAN -> {
                scanLibrary()
                showToast("Rescanning Library…")
            }
            SettingsRowId.ABOUT -> pushDestination(PodDestination.About)
        }
    }

    private fun updateSetting(transform: (PodSettings) -> PodSettings) {
        val updated = transform(_uiState.value.settings)
        _uiState.update {
            it.copy(
                settings = updated,
                playback = it.playback.copy(
                    shuffleEnabled = updated.shuffleEnabled,
                    repeatMode = updated.repeatMode
                )
            )
        }
        viewModelScope.launch { store.updateSettings(transform) }
    }

    private fun cycleSleepTimer() {
        val next = nextEnum(_uiState.value.playback.sleepTimerOption)
        sleepTimerJob?.cancel()
        if (next == SleepTimerOption.OFF) {
            _uiState.update {
                it.copy(
                    playback = it.playback.copy(
                        sleepTimerOption = SleepTimerOption.OFF,
                        sleepTimerRemainingSec = 0
                    )
                )
            }
            showToast("Sleep Timer Off")
            return
        }
        val totalSec = next.minutes * 60
        _uiState.update {
            it.copy(
                playback = it.playback.copy(
                    sleepTimerOption = next,
                    sleepTimerRemainingSec = totalSec
                )
            )
        }
        showToast("Sleep in ${next.label}")
        sleepTimerJob = viewModelScope.launch {
            var remaining = totalSec
            while (remaining > 0) {
                delay(1_000L)
                remaining--
                _uiState.update {
                    it.copy(playback = it.playback.copy(sleepTimerRemainingSec = remaining))
                }
            }
            playerController.pause()
            _uiState.update {
                it.copy(
                    isSleeping = true,
                    playback = it.playback.copy(
                        sleepTimerOption = SleepTimerOption.OFF,
                        sleepTimerRemainingSec = 0
                    )
                )
            }
        }
    }

    private fun startPlayback(queue: List<Song>, index: Int) {
        val settings = _uiState.value.settings
        playerController.setQueueAndPlay(
            queue = queue,
            startIndex = index,
            shuffle = settings.shuffleEnabled,
            repeatMode = settings.repeatMode
        )
        _uiState.update {
            it.copy(
                nowPlayingWheelMode = NowPlayingWheelMode.VOLUME,
                showVolumeOverlay = false,
                lyricsScrollIndex = 0
            )
        }
        syncPlaybackSnapshot()
    }

    private fun handleSongChanged(song: Song?) {
        if (song == null) {
            _uiState.update { it.copy(lyricsText = null) }
            return
        }
        loadLyricsFor(song)
        if (song.durationMs <= 0L) {
            viewModelScope.launch {
                val resolvedMs = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    FlacHeaderHelper.resolveBestDurationMs(appContext, Uri.parse(song.contentUri))
                }
                if (resolvedMs > 0L) {
                    val fixedSong = song.copy(durationMs = resolvedMs)
                    playerController.setResolvedDuration(song.contentUri, resolvedMs)
                    playerController.updateQueueSong(fixedSong)
                    _uiState.update { state ->
                        state.copy(
                            songs = state.songs.map { if (it.contentUri == song.contentUri) fixedSong else it },
                            playback = if (state.playback.currentSong?.contentUri == song.contentUri) {
                                state.playback.copy(
                                    currentSong = fixedSong,
                                    durationMs = if (state.playback.durationMs > 0L) state.playback.durationMs else resolvedMs
                                )
                            } else state.playback
                        )
                    }
                }
            }
        }
        viewModelScope.launch {
            store.recordPlay(song.contentUri)
            val updatedSong = song.copy(
                playCount = song.playCount + 1,
                lastPlayedMs = System.currentTimeMillis()
            )
            playerController.updateQueueSong(updatedSong)
            _uiState.update { state ->
                state.copy(
                    songs = state.songs.map { if (it.contentUri == song.contentUri) updatedSong else it },
                    playback = if (state.playback.currentSong?.contentUri == song.contentUri) {
                        state.playback.copy(currentSong = updatedSong)
                    } else state.playback
                )
            }
        }
    }

    private fun updateSongRating(song: Song, rating: Int) {
        val updatedSong = song.copy(rating = rating)
        playerController.updateQueueSong(updatedSong)
        _uiState.update { state ->
            state.copy(
                songs = state.songs.map { if (it.contentUri == song.contentUri) updatedSong else it },
                playback = state.playback.copy(currentSong = updatedSong)
            )
        }
        viewModelScope.launch { store.setRating(song.contentUri, rating) }
    }

    private fun loadLyricsFor(song: Song) {
        lyricsJob?.cancel()
        lyricsJob = viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val loaded = LyricsParser.loadLyrics(appContext, song)
            _uiState.update { it.copy(lyricsText = loaded, lyricsScrollIndex = 0) }
        }
    }

    private fun syncPlaybackSnapshot() {
        val snap = playerController.getSnapshot()
        _uiState.update { state ->
            state.copy(
                playback = state.playback.copy(
                    currentSong = snap.currentSong ?: state.playback.currentSong,
                    queue = playerController.getQueue(),
                    queueIndex = snap.queueIndex,
                    isPlaying = snap.isPlaying,
                    positionMs = snap.positionMs,
                    durationMs = snap.durationMs,
                    volumeFraction = snap.volumeFraction
                )
            )
        }
    }

    private fun pushDestination(destination: PodDestination) {
        _uiState.update { state ->
            // Avoid pushing duplicate NowPlaying screens
            if (state.currentDestination == destination) return@update state
            state.copy(
                navStack = state.navStack + PodNavEntry(destination, 0),
                navDirection = 1,
                fastScrollLetter = null,
                listLetterHint = null
            )
        }
    }

    private fun showToast(message: String) {
        toastJob?.cancel()
        _uiState.update { it.copy(toastMessage = message) }
        toastJob = viewModelScope.launch {
            delay(1_600L)
            _uiState.update { it.copy(toastMessage = null) }
        }
    }

    fun buildMenuItems(
        state: PodUiState,
        dest: PodDestination = state.currentDestination
    ): List<MenuRowItem> {
        val activeUri = state.playback.currentSong?.contentUri
        return when (dest) {
            is PodDestination.Home -> buildList {
                add(MenuRowItem("Music", subtitle = "${state.songs.size} songs", previewKey = "music", action = MenuRowAction.OPEN_MUSIC))
                add(MenuRowItem("Cover Flow", subtitle = "${state.albums.size} albums", previewKey = "coverflow", previewArtUri = state.albums.firstOrNull()?.albumArtUri, action = MenuRowAction.OPEN_COVER_FLOW))
                add(MenuRowItem("Playlists", subtitle = "On-The-Go & Smart", previewKey = "playlists", action = MenuRowAction.OPEN_PLAYLISTS))
                add(MenuRowItem("Artists", subtitle = "${state.artists.size} artists", previewKey = "artists", previewArtUri = state.albums.firstOrNull()?.albumArtUri, action = MenuRowAction.OPEN_ARTISTS))
                add(MenuRowItem("Albums", subtitle = "${state.albums.size} albums", previewKey = "albums", previewArtUri = state.albums.firstOrNull()?.albumArtUri, action = MenuRowAction.OPEN_ALBUMS))
                add(MenuRowItem("Songs", subtitle = "${state.songs.size} songs", previewKey = "songs", previewArtUri = state.songs.firstOrNull()?.albumArtUri, action = MenuRowAction.OPEN_SONGS))
                add(MenuRowItem("Genres", subtitle = "${state.genres.size} genres", previewKey = "genres", action = MenuRowAction.OPEN_GENRES))
                if (state.playback.currentSong != null) {
                    add(MenuRowItem("Now Playing", previewKey = "nowplaying", previewArtUri = state.playback.currentSong.albumArtUri, action = MenuRowAction.OPEN_NOW_PLAYING))
                }
                add(MenuRowItem("Shuffle Songs", showChevron = false, previewKey = "shuffle", action = MenuRowAction.SHUFFLE_ALL))
                add(MenuRowItem("Search", subtitle = state.settings.searchMode.label, previewKey = "search", action = MenuRowAction.OPEN_SEARCH))
                add(MenuRowItem("Settings", previewKey = "settings", action = MenuRowAction.OPEN_SETTINGS))
            }

            is PodDestination.Music -> listOf(
                MenuRowItem("Cover Flow", subtitle = "${state.albums.size} albums", previewKey = "m_cf", previewArtUri = state.albums.firstOrNull()?.albumArtUri, action = MenuRowAction.OPEN_COVER_FLOW),
                MenuRowItem("Playlists", previewKey = "m_pl", action = MenuRowAction.OPEN_PLAYLISTS),
                MenuRowItem("Artists", subtitle = "${state.artists.size} artists", previewKey = "m_ar", action = MenuRowAction.OPEN_ARTISTS),
                MenuRowItem("Albums", subtitle = "${state.albums.size} albums", previewKey = "m_al", action = MenuRowAction.OPEN_ALBUMS),
                MenuRowItem("Songs", subtitle = "${state.songs.size} songs", previewKey = "m_so", action = MenuRowAction.OPEN_SONGS),
                MenuRowItem("Genres", subtitle = "${state.genres.size} genres", previewKey = "m_ge", action = MenuRowAction.OPEN_GENRES),
                MenuRowItem("Shuffle Songs", showChevron = false, previewKey = "m_sh", action = MenuRowAction.SHUFFLE_ALL),
                MenuRowItem("Search", subtitle = state.settings.searchMode.label, previewKey = "m_sr", action = MenuRowAction.OPEN_SEARCH)
            )

            is PodDestination.Playlists -> listOf(
                MenuRowItem("On-The-Go", subtitle = "${state.onTheGoIds.size} songs", previewKey = "pl_otg", action = MenuRowAction.OPEN_ON_THE_GO),
                MenuRowItem("Top Rated", subtitle = "3★ and above", previewKey = "pl_tr", action = MenuRowAction.OPEN_TOP_RATED),
                MenuRowItem("Most Played", previewKey = "pl_mp", action = MenuRowAction.OPEN_MOST_PLAYED),
                MenuRowItem("Recently Played", previewKey = "pl_rp", action = MenuRowAction.OPEN_RECENTLY_PLAYED),
                MenuRowItem("Recently Added", previewKey = "pl_ra", action = MenuRowAction.OPEN_RECENTLY_ADDED)
            )

            is PodDestination.PlaylistSongs -> {
                val list = when (dest.playlistId) {
                    "on_the_go" -> {
                        val map = state.songs.associateBy { it.id }
                        state.onTheGoIds.mapNotNull { map[it] }
                    }
                    "top_rated" -> state.songs.filter { it.rating >= 3 }.sortedByDescending { it.rating }
                    "most_played" -> state.songs.filter { it.playCount > 0 }.sortedByDescending { it.playCount }
                    "recent_played" -> state.songs.filter { it.lastPlayedMs > 0L }.sortedByDescending { it.lastPlayedMs }
                    "recent_added" -> state.songs.sortedByDescending { it.dateAddedSec }.take(50)
                    else -> emptyList()
                }
                buildList {
                    list.forEach { song ->
                        add(songRow(song, activeUri))
                    }
                    if (dest.playlistId == "on_the_go" && list.isNotEmpty()) {
                        add(MenuRowItem("Clear On-The-Go", showChevron = false, previewKey = "clear_otg", action = MenuRowAction.CLEAR_ON_THE_GO))
                    }
                }
            }

            is PodDestination.Artists -> state.artists.map { artist ->
                MenuRowItem(
                    title = artist.name,
                    subtitle = "${artist.albums.size} albums · ${artist.songs.size} songs",
                    previewKey = "ar_${artist.name}",
                    previewArtUri = artist.albums.firstNotNullOfOrNull { it.albumArtUri },
                    action = MenuRowAction.OPEN_ARTIST,
                    refName = artist.name
                )
            }

            is PodDestination.ArtistAlbums -> {
                val artist = state.artists.firstOrNull { it.name == dest.artistName }
                artist?.albums.orEmpty().map { album ->
                    MenuRowItem(
                        title = album.name,
                        subtitle = "${album.songs.size} songs",
                        previewKey = "al_${album.key}",
                        previewArtUri = album.albumArtUri,
                        action = MenuRowAction.OPEN_ALBUM,
                        refName = album.key
                    )
                }
            }

            is PodDestination.Albums -> state.albums.map { album ->
                MenuRowItem(
                    title = album.name,
                    subtitle = album.artist,
                    previewKey = "al_${album.key}",
                    previewArtUri = album.albumArtUri,
                    action = MenuRowAction.OPEN_ALBUM,
                    refName = album.key
                )
            }

            is PodDestination.AlbumSongs -> {
                val album = state.albums.firstOrNull { it.key == dest.albumKey }
                album?.songs.orEmpty().map { song -> songRow(song, activeUri) }
            }

            is PodDestination.Songs -> state.songs.map { song -> songRow(song, activeUri) }

            is PodDestination.Genres -> state.genres.map { genre ->
                val sampleArt = state.songs.firstOrNull { it.genre == genre && it.albumArtUri != null }?.albumArtUri
                MenuRowItem(
                    title = genre,
                    subtitle = "${state.songs.count { it.genre == genre }} songs",
                    previewKey = "ge_$genre",
                    previewArtUri = sampleArt,
                    action = MenuRowAction.OPEN_GENRE,
                    refName = genre
                )
            }

            is PodDestination.GenreSongs -> state.songs
                .filter { it.genre == dest.genreName }
                .map { song -> songRow(song, activeUri) }

            is PodDestination.Settings -> settingsRows(state.settings)
            else -> emptyList()
        }
    }

    private fun settingsRows(s: PodSettings): List<MenuRowItem> {
        val sleepLabel = _uiState.value.playback.sleepTimerOption.label
        val eqLabel = if (_uiState.value.eqSupported) s.eqPreset.label else "N/A"
        return listOf(
            MenuRowItem("Theme", trailingValue = s.themeMode.label, showChevron = false, action = MenuRowAction.OPEN_SETTINGS),
            MenuRowItem("Accent", trailingValue = s.accentColor.label, showChevron = false, action = MenuRowAction.OPEN_SETTINGS),
            MenuRowItem("Layout", trailingValue = s.layoutMode.label, showChevron = false, action = MenuRowAction.OPEN_SETTINGS),
            MenuRowItem("Clicker", trailingValue = s.clickerMode.label, showChevron = false, action = MenuRowAction.OPEN_SETTINGS),
            MenuRowItem("Haptics", trailingValue = if (s.hapticsEnabled) "On" else "Off", showChevron = false, action = MenuRowAction.OPEN_SETTINGS),
            MenuRowItem("Wheel Speed", trailingValue = s.wheelSpeed.label, showChevron = false, action = MenuRowAction.OPEN_SETTINGS),
            MenuRowItem("Search", trailingValue = s.searchMode.label, showChevron = false, action = MenuRowAction.OPEN_SETTINGS),
            MenuRowItem("EQ", trailingValue = eqLabel, showChevron = false, action = MenuRowAction.OPEN_SETTINGS),
            MenuRowItem("Shuffle", trailingValue = if (s.shuffleEnabled) "Songs" else "Off", showChevron = false, action = MenuRowAction.OPEN_SETTINGS),
            MenuRowItem("Repeat", trailingValue = s.repeatMode.label, showChevron = false, action = MenuRowAction.OPEN_SETTINGS),
            MenuRowItem("Sleep Timer", trailingValue = sleepLabel, showChevron = false, action = MenuRowAction.OPEN_SETTINGS),
            MenuRowItem("Backlight", trailingValue = s.backlightLevel.label, showChevron = false, action = MenuRowAction.OPEN_SETTINGS),
            MenuRowItem("Recordings", trailingValue = if (s.showRecordings) "On" else "Off", showChevron = false, action = MenuRowAction.OPEN_SETTINGS),
            MenuRowItem("Add Music Folder", showChevron = true, action = MenuRowAction.OPEN_SETTINGS),
            MenuRowItem("Rescan Library", showChevron = true, action = MenuRowAction.OPEN_SETTINGS),
            MenuRowItem("About", showChevron = true, action = MenuRowAction.OPEN_SETTINGS)
        )
    }

    private fun songRow(song: Song, activeUri: String?) = MenuRowItem(
        title = song.title,
        subtitle = song.artist,
        showChevron = false,
        isPlayingHere = song.contentUri == activeUri,
        previewKey = "song_${song.contentUri}",
        previewArtUri = song.albumArtUri,
        action = MenuRowAction.PLAY_SONG,
        song = song
    )

    fun onSearchQueryChanged(newQuery: String) {
        _uiState.update {
            it.copy(
                searchQuery = newQuery.take(SearchEngine.MAX_QUERY_LENGTH),
                searchResultIndex = 0
            )
        }
    }

    fun onSearchClear() {
        _uiState.update { it.copy(searchQuery = "", searchResultIndex = 0) }
    }

    fun onSearchResultClick(item: SearchResultItem) {
        val state = _uiState.value
        feedback.buttonClick(state.settings.clickerMode, state.settings.hapticsEnabled)
        val results = searchResults(state)
        val clickedIdx = results.indexOfFirst { it.key == item.key }.coerceAtLeast(0)
        _uiState.update { it.copy(searchResultIndex = clickedIdx) }
        activateSearchResult(item, results)
    }

    private fun searchResults(state: PodUiState): List<SearchResultItem> =
        SearchEngine.search(
            query = state.searchQuery,
            artists = state.artists,
            albums = state.albums,
            songs = state.songs
        )

    private fun handleSearchWheel(steps: Int) {
        val state = _uiState.value
        if (state.settings.searchMode == SearchMode.CLASSIC && state.searchFocus == SearchFocus.PICKER) {
            val delta = steps.coerceIn(-3, 3)
            val nextIdx = SearchEngine.wrapPickerIndex(state.searchPickerIndex, delta)
            val nextKey = SearchEngine.CLASSIC_PICKER_KEYS[nextIdx]
            _uiState.update { it.copy(searchPickerIndex = nextIdx) }
            flashFastScrollLetter(nextKey.first(), durationMs = 550L)
        } else {
            val results = searchResults(state)
            if (results.isEmpty()) return
            val nextIdx = (state.searchResultIndex + steps).coerceIn(0, results.lastIndex)
            _uiState.update { it.copy(searchResultIndex = nextIdx) }
        }
    }

    private fun handleSearchCenterTap() {
        val state = _uiState.value
        if (state.settings.searchMode == SearchMode.CLASSIC && state.searchFocus == SearchFocus.PICKER) {
            val key = SearchEngine.CLASSIC_PICKER_KEYS.getOrNull(state.searchPickerIndex) ?: return
            val updatedQuery = SearchEngine.applyClassicKey(state.searchQuery, key)
            _uiState.update {
                it.copy(
                    searchQuery = updatedQuery,
                    searchResultIndex = 0,
                    fastScrollLetter = null
                )
            }
        } else {
            val results = searchResults(state)
            val item = results.getOrNull(state.searchResultIndex) ?: return
            activateSearchResult(item, results)
        }
    }

    private fun jumpToSearchResults() {
        val state = _uiState.value
        val results = searchResults(state)
        if (results.isNotEmpty()) {
            _uiState.update {
                it.copy(
                    searchFocus = SearchFocus.RESULTS,
                    searchResultIndex = 0,
                    fastScrollLetter = null
                )
            }
        } else {
            showToast(if (state.searchQuery.isBlank()) "Press ● to Enter a Letter" else "No Matches")
        }
    }

    private fun backspaceSearchQuery() {
        _uiState.update { state ->
            if (state.searchQuery.isEmpty()) state
            else state.copy(
                searchQuery = state.searchQuery.dropLast(1),
                searchResultIndex = 0,
                fastScrollLetter = null
            )
        }
    }

    private fun activateSearchResult(item: SearchResultItem, allResults: List<SearchResultItem>) {
        when (item.type) {
            SearchResultType.ARTIST -> item.artist?.let { pushDestination(PodDestination.ArtistAlbums(it.name)) }
            SearchResultType.ALBUM -> item.album?.let { pushDestination(PodDestination.AlbumSongs(it.key, it.name)) }
            SearchResultType.SONG -> {
                val songList = allResults.mapNotNull { it.song }
                val idx = songList.indexOfFirst { it.contentUri == item.song?.contentUri }.coerceAtLeast(0)
                if (songList.isNotEmpty()) {
                    startPlayback(songList, idx)
                    pushDestination(PodDestination.NowPlaying)
                }
            }
        }
    }

    private inline fun <reified T : Enum<T>> nextEnum(current: T): T {
        val values = enumValues<T>()
        return values[(current.ordinal + 1) % values.size]
    }

    override fun onCleared() {
        unregisterMediaObserver()
        stopForegroundLibraryPoll()
        observerDebounceJob?.cancel()
        feedback.release()
        playerController.release()
        super.onCleared()
    }

    private companion object {
        const val MEDIA_OBSERVER_DEBOUNCE_MS = 1_200L
        const val AUTO_POLL_INTERVAL_MS = 5_000L
    }
}
