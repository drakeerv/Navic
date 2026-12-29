/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.ui.screen.lyrics.viewmodel

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import paige.navic.domain.model.lyrics.LyricsCandidate
import paige.navic.domain.model.lyrics.LyricsResult
import paige.navic.domain.model.state.UiState
import paige.navic.domain.repository.LyricsRepository

@Immutable
data class LyricsSourceProvider(
	val key: String,
	val enabled: Boolean
)

@Immutable
data class LyricsSourcePickerState(
	val providers: List<LyricsSourceProvider> = emptyList(),
	val selectedProviderKey: String? = null,
	val candidatesByProvider: Map<String, List<LyricsCandidate>> = emptyMap(),
	val loadingProviders: Set<String> = emptySet(),
	val isRefetchingAll: Boolean = false
)

class LyricsScreenViewModel(
	private val songId: String?,
	private val repository: LyricsRepository
) : ViewModel() {
	val lyricsState: StateFlow<UiState<LyricsResult?>>
		field = MutableStateFlow<UiState<LyricsResult?>>(UiState.Loading())

	val sourcePickerState: StateFlow<LyricsSourcePickerState>
		field = MutableStateFlow(LyricsSourcePickerState())

	init {
		refreshResults(forceRefresh = false)
	}

	fun refreshResults(forceRefresh: Boolean = false) {
		viewModelScope.launch {
			if (songId == null) {
				lyricsState.value = UiState.Success(null)
				return@launch
			}
			val previous = (lyricsState.value as? UiState.Success)?.data
			if (!forceRefresh || previous == null) {
				lyricsState.value = UiState.Loading()
			}
			try {
				val result = repository.fetchLyrics(songId, forceRefresh = forceRefresh)
				if (result != null || !forceRefresh || previous == null) {
					lyricsState.value = UiState.Success(result)
				}
				syncCachedCandidates()
			} catch (e: Exception) {
				if (previous == null) {
					lyricsState.value = UiState.Error(e)
				}
			}
		}
	}

	fun openSourcePicker() {
		if (songId == null) return
		val providers = buildProviderList()
		val cached = repository.getCachedCandidates(songId)
		val activeProvider = lyricsState.value.data?.providerName

		val initialProvider = when {
			activeProvider != null && providers.any { it.key == activeProvider } -> activeProvider
			else -> providers.firstOrNull { !cached[it.key].isNullOrEmpty() }?.key
				?: providers.firstOrNull { it.enabled }?.key
				?: providers.firstOrNull()?.key
		}

		sourcePickerState.update {
			it.copy(
				providers = providers,
				selectedProviderKey = initialProvider,
				candidatesByProvider = cached
			)
		}

		if (initialProvider != null && initialProvider !in cached) {
			loadProvider(initialProvider, forceRefresh = false)
		}
	}

	fun selectProviderTab(providerKey: String) {
		sourcePickerState.update { it.copy(selectedProviderKey = providerKey) }
		val state = sourcePickerState.value
		if (providerKey !in state.candidatesByProvider && providerKey !in state.loadingProviders) {
			loadProvider(providerKey, forceRefresh = false)
		}
	}

	fun refreshProvider(providerKey: String) {
		loadProvider(providerKey, forceRefresh = true)
	}

	fun refetchAll() {
		if (songId == null) return
		viewModelScope.launch {
			sourcePickerState.update { it.copy(isRefetchingAll = true) }
			try {
				val result = repository.fetchLyrics(songId, forceRefresh = true)
				if (result != null) {
					lyricsState.value = UiState.Success(result)
				}
				val cached = repository.getCachedCandidates(songId)
				val providers = buildProviderList()
				val nextSelected = result?.providerName?.takeIf { key ->
					providers.any { it.key == key }
				} ?: sourcePickerState.value.selectedProviderKey
				sourcePickerState.update {
					it.copy(
						providers = providers,
						selectedProviderKey = nextSelected,
						candidatesByProvider = cached,
						isRefetchingAll = false
					)
				}
			} catch (_: Exception) {
				sourcePickerState.update { it.copy(isRefetchingAll = false) }
			}
		}
	}

	fun selectCandidate(candidate: LyricsCandidate) {
		if (songId == null) return
		viewModelScope.launch {
			val result = repository.selectCandidate(songId, candidate)
			lyricsState.value = UiState.Success(result)
		}
	}

	private fun loadProvider(providerKey: String, forceRefresh: Boolean) {
		if (songId == null) return
		viewModelScope.launch {
			sourcePickerState.update {
				it.copy(loadingProviders = it.loadingProviders + providerKey)
			}
			try {
				val candidates = repository.fetchProviderCandidates(
					songId = songId,
					providerKey = providerKey,
					forceRefresh = forceRefresh
				)
				sourcePickerState.update {
					it.copy(
						candidatesByProvider = it.candidatesByProvider + (providerKey to candidates),
						loadingProviders = it.loadingProviders - providerKey
					)
				}
			} catch (_: Exception) {
				sourcePickerState.update {
					it.copy(loadingProviders = it.loadingProviders - providerKey)
				}
			}
		}
	}

	private fun syncCachedCandidates() {
		if (songId == null) return
		val cached = repository.getCachedCandidates(songId)
		if (cached.isNotEmpty()) {
			sourcePickerState.update { it.copy(candidatesByProvider = cached) }
		}
	}

	private fun buildProviderList(): List<LyricsSourceProvider> = buildList {
		if (repository.isLocalSession()) {
			add(LyricsSourceProvider(key = LyricsRepository.PROVIDER_LOCAL_FILE, enabled = true))
			add(LyricsSourceProvider(key = LyricsRepository.PROVIDER_EMBEDDED, enabled = true))
		}
		repository.getConfiguredProviders().forEach { provider ->
			add(LyricsSourceProvider(key = provider.id.name, enabled = provider.enabled))
		}
	}
}
