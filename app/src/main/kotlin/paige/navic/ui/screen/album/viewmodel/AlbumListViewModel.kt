/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.ui.screen.album.viewmodel

import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.lifecycle.viewModelScope
import androidx.paging.cachedIn
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import paige.navic.database.dao.LetterCount
import paige.navic.domain.manager.session.SessionManager
import paige.navic.domain.manager.session.SessionState
import paige.navic.domain.manager.session.connectivity.ReachabilityFlow
import paige.navic.domain.manager.ui.SnackBarManager
import paige.navic.domain.model.DomainAlbum
import paige.navic.domain.model.DomainAlbumListType
import paige.navic.domain.model.DomainFilter
import paige.navic.domain.model.settings.OfflineFilterMode
import paige.navic.domain.model.toBitmask
import paige.navic.domain.model.toDomainFilters
import paige.navic.domain.model.withOfflineMode
import paige.navic.domain.repository.AlbumRepository
import paige.navic.preferences.PreferenceManager
import paige.navic.ui.viewmodel.SelectableViewModel

class AlbumListViewModel(
	initialListType: DomainAlbumListType? = null,
	initialFilters: Set<DomainFilter>? = null,
	private val viewKey: String,
	private val repository: AlbumRepository,
	private val sessionManager: SessionManager,
	private val preferenceManager: PreferenceManager,
	private val reachability: ReachabilityFlow,
	snackBarManager: SnackBarManager
) : SelectableViewModel<DomainAlbum>(snackBarManager) {
	private val defaultSort = initialListType ?: preferenceManager.albumSortType

	val listType: StateFlow<DomainAlbumListType>
		field = MutableStateFlow(
			preferenceManager.viewValue(
				"$viewKey.sort",
				defaultSort,
				DomainAlbumListType.serializer()
			)
		)

	val selectedReversed: StateFlow<Boolean>
		field = MutableStateFlow(
			preferenceManager.viewBoolean("$viewKey.reversed", preferenceManager.albumSortReversed)
		)

	private var userFilters = preferenceManager.viewInt(
		"$viewKey.filters",
		(initialFilters ?: preferenceManager.albumFilters.toDomainFilters()).toBitmask()
	).toDomainFilters()

	val selectedFilters: StateFlow<Set<DomainFilter>>
		field = MutableStateFlow(userFilters)

	val letterCounts: StateFlow<List<LetterCount>>
		field = MutableStateFlow(emptyList())

	val gridState = LazyGridState()

	private var letterCountsJob: Job? = null

	init {
		launch {
			sessionManager.sessionState.collect {
				if (it is SessionState.Authenticated) refreshAlbums(
					false
				)
			}
		}
		launch {
			reachability.offlineFilterMode.collect { mode ->
				selectedFilters.value = userFilters.withOfflineMode(mode)
				refreshAlbums(false)
			}
		}
	}

	fun refreshAlbums(fullRefresh: Boolean) = launch {
		items = repository.getAlbums(
			fullRefresh && reachability.isReachable.value,
			listType.value,
			selectedReversed.value,
			selectedFilters.value
		).cachedIn(viewModelScope)
		letterCountsJob?.cancel()
		letterCountsJob = viewModelScope.launch {
			repository.getAlbumLetterCounts(selectedReversed.value, selectedFilters.value).collect {
				letterCounts.value = it
			}
		}
	}

	fun starAlbum(albumId: String, isStarred: Boolean) {
		launch {
			if (isStarred) repository.starAlbum(albumId) else repository.unstarAlbum(albumId)
			refreshAlbums(false)
		}
	}

	fun setRating(albumId: String, newRating: Int) {
		launch {
			repository.rateAlbum(albumId, newRating)
			refreshAlbums(false)
		}
	}

	fun setListType(newListType: DomainAlbumListType) {
		listType.value = newListType
		preferenceManager.setViewValue(
			"$viewKey.sort",
			newListType,
			DomainAlbumListType.serializer()
		)
		refreshAlbums(false)
	}

	fun setReversed(reversed: Boolean) {
		selectedReversed.value = reversed
		preferenceManager.setViewBoolean("$viewKey.reversed", reversed)
		refreshAlbums(false)
	}

	fun toggleFilter(filter: DomainFilter) {
		if (filter == DomainFilter.Downloaded &&
			reachability.offlineFilterMode.value != OfflineFilterMode.Online
		) {
			reachability.setOfflineFullLibrary(
				reachability.offlineFilterMode.value == OfflineFilterMode.DownloadsOnly
			)
			return
		}

		val newFilters = if (userFilters.contains(filter)) {
			userFilters - filter
		} else {
			userFilters + filter
		}
		userFilters = newFilters
		selectedFilters.value = newFilters.withOfflineMode(reachability.offlineFilterMode.value)
		preferenceManager.setViewInt("$viewKey.filters", newFilters.toBitmask())
		refreshAlbums(false)
	}
}
