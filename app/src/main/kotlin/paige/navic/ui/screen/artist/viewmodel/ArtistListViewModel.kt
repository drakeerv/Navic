/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.ui.screen.artist.viewmodel

import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.lifecycle.viewModelScope
import androidx.paging.cachedIn
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import paige.navic.database.dao.AlbumDao
import paige.navic.database.dao.LetterCount
import paige.navic.database.mapper.toDomainModel
import paige.navic.domain.manager.session.SessionManager
import paige.navic.domain.manager.session.SessionState
import paige.navic.domain.manager.session.connectivity.ReachabilityFlow
import paige.navic.domain.manager.ui.SnackBarManager
import paige.navic.domain.model.DomainArtist
import paige.navic.domain.model.DomainArtistListType
import paige.navic.domain.model.DomainFilter
import paige.navic.domain.model.settings.OfflineFilterMode
import paige.navic.domain.model.toBitmask
import paige.navic.domain.model.toDomainFilters
import paige.navic.domain.model.withOfflineMode
import paige.navic.domain.repository.ArtistRepository
import paige.navic.playback.PlayerRepository
import paige.navic.preferences.PreferenceManager
import paige.navic.ui.viewmodel.SelectableViewModel


class ArtistListViewModel(
	initialListType: DomainArtistListType? = null,
	initialFilters: Set<DomainFilter>? = null,
	private val viewKey: String,
	private val repository: ArtistRepository,
	private val albumDao: AlbumDao,
	private val sessionManager: SessionManager,
	private val preferenceManager: PreferenceManager,
	private val reachability: ReachabilityFlow,
	snackBarManager: SnackBarManager
) : SelectableViewModel<DomainArtist>(snackBarManager) {

	private val defaultSort = initialListType ?: preferenceManager.artistSortType

	val listType: StateFlow<DomainArtistListType>
		field = MutableStateFlow(
			runCatching {
				DomainArtistListType.valueOf(
					preferenceManager.viewString("$viewKey.sort", defaultSort.name)
				)
			}.getOrDefault(defaultSort)
		)

	private var userFilters = preferenceManager.viewInt(
		"$viewKey.filters",
		(initialFilters ?: preferenceManager.artistFilters.toDomainFilters()).toBitmask()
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
				if (it is SessionState.Authenticated) refreshArtists(
					false
				)
			}
		}
		launch {
			reachability.offlineFilterMode.collect { mode ->
				selectedFilters.value = userFilters.withOfflineMode(mode)
				refreshArtists(false)
			}
		}
	}

	fun refreshArtists(fullRefresh: Boolean) = launch {
		items = repository.getArtists(
			fullRefresh && reachability.isReachable.value,
			listType.value,
			selectedFilters.value
		).cachedIn(viewModelScope)
		letterCountsJob?.cancel()
		letterCountsJob = viewModelScope.launch {
			repository.getArtistLetterCounts(selectedFilters.value).collect {
				letterCounts.value = it
			}
		}
	}

	fun starArtist(artistId: String, isStarred: Boolean) {
		launch {
			if (isStarred) repository.starArtist(artistId) else repository.unstarArtist(artistId)
			refreshArtists(false)
		}
	}

	fun addArtistAlbumsToQueue(player: PlayerRepository, artistId: String) {
		viewModelScope.launch {
			val artistAlbums =
				albumDao.getAlbumsByArtist(artistId).firstOrNull() ?: emptyList()
			artistAlbums.map { it.toDomainModel() }.forEach { album ->
				player.appendQueue(album)
			}
		}
	}

	fun playArtistAlbumsNext(player: PlayerRepository, artistId: String) {
		launch {
			val artistAlbums =
				albumDao.getAlbumsByArtist(artistId).firstOrNull() ?: emptyList()
			artistAlbums.map { it.toDomainModel() }.forEach { album ->
				player.playNext(album)
			}
		}
	}

	fun setListType(newListType: DomainArtistListType) {
		listType.value = newListType
		preferenceManager.setViewString("$viewKey.sort", newListType.name)
		refreshArtists(false)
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
		refreshArtists(false)
	}

}
