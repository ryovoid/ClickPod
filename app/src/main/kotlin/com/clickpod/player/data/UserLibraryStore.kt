package com.clickpod.player.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.clickpod.player.model.PersistedLibraryState
import com.clickpod.player.model.PodSettings
import com.clickpod.player.model.UserSongMeta
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

private val Context.clickPodDataStore by preferencesDataStore(name = "clickpod_state")

/**
 * Persists user settings, 5-star ratings, play counts, recently played timestamps,
 * added SAF folder URIs, and the classic On-The-Go playlist using DataStore + JSON.
 */
class UserLibraryStore(private val context: Context) {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val stateKey = stringPreferencesKey("library_state_json")

    val stateFlow: Flow<PersistedLibraryState> = context.clickPodDataStore.data.map { prefs ->
        val raw = prefs[stateKey] ?: return@map PersistedLibraryState()
        runCatching { json.decodeFromString<PersistedLibraryState>(raw) }
            .getOrDefault(PersistedLibraryState())
    }

    suspend fun getSnapshot(): PersistedLibraryState = stateFlow.first()

    suspend fun updateSettings(transform: (PodSettings) -> PodSettings) {
        updateState { it.copy(settings = transform(it.settings)) }
    }

    suspend fun setRating(contentUri: String, rating: Int) {
        val clamped = rating.coerceIn(0, 5)
        updateState { state ->
            val current = state.songMeta[contentUri] ?: UserSongMeta()
            state.copy(
                songMeta = state.songMeta + (contentUri to current.copy(rating = clamped))
            )
        }
    }

    suspend fun recordPlay(contentUri: String, nowMs: Long = System.currentTimeMillis()) {
        updateState { state ->
            val current = state.songMeta[contentUri] ?: UserSongMeta()
            state.copy(
                songMeta = state.songMeta + (
                    contentUri to current.copy(
                        playCount = current.playCount + 1,
                        lastPlayedMs = nowMs
                    )
                )
            )
        }
    }

    suspend fun toggleOnTheGo(songId: Long): Boolean {
        var added = false
        updateState { state ->
            val next = if (songId in state.onTheGoIds) {
                added = false
                state.onTheGoIds - songId
            } else {
                added = true
                state.onTheGoIds + songId
            }
            state.copy(onTheGoIds = next)
        }
        return added
    }

    suspend fun clearOnTheGo() {
        updateState { it.copy(onTheGoIds = emptyList()) }
    }

    suspend fun addSafFolder(treeUri: String) {
        updateSettings { settings ->
            if (treeUri in settings.safFolderUris) settings
            else settings.copy(safFolderUris = settings.safFolderUris + treeUri)
        }
    }

    private suspend fun updateState(transform: (PersistedLibraryState) -> PersistedLibraryState) {
        context.clickPodDataStore.edit { prefs ->
            val current = prefs[stateKey]?.let { raw ->
                runCatching { json.decodeFromString<PersistedLibraryState>(raw) }
                    .getOrDefault(PersistedLibraryState())
            } ?: PersistedLibraryState()
            val updated = transform(current)
            prefs[stateKey] = json.encodeToString(updated)
        }
    }
}
