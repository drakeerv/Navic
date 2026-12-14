/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.ui.screen.playlist.viewmodel

import android.net.Uri
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.lifecycle.viewModelScope
import androidx.paging.cachedIn
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import paige.navic.R
import paige.navic.domain.manager.session.SessionManager
import paige.navic.domain.manager.session.SessionState
import paige.navic.domain.manager.session.connectivity.ReachabilityFlow
import paige.navic.domain.manager.ui.SnackBarManager
import paige.navic.domain.model.DomainFilter
import paige.navic.domain.model.DomainPlaylist
import paige.navic.domain.model.DomainPlaylistListType
import paige.navic.domain.model.settings.OfflineFilterMode
import paige.navic.domain.model.toBitmask
import paige.navic.domain.model.toDomainFilters
import paige.navic.domain.model.withOfflineMode
import paige.navic.domain.repository.PlaylistRepository
import paige.navic.domain.server.ServerType
import paige.navic.domain.server.local.NavicM3uPlaylistPersistence
import paige.navic.preferences.PreferenceManager
import paige.navic.ui.viewmodel.SelectableViewModel


class PlaylistListViewModel(
	initialListType: DomainPlaylistListType? = null,
	initialFilters: Set<DomainFilter>? = null,
	private val viewKey: String,
	private val repository: PlaylistRepository,
	private val sessionManager: SessionManager,
	private val preferenceManager: PreferenceManager,
	private val m3uPlaylistPersistence: NavicM3uPlaylistPersistence,
	private val reachability: ReachabilityFlow,
	private val snackBarManager: SnackBarManager
) : SelectableViewModel<DomainPlaylist>(snackBarManager) {

	private val defaultSort = initialListType ?: preferenceManager.playlistSortType

	val selectedSorting: StateFlow<DomainPlaylistListType>
		field = MutableStateFlow(
			runCatching {
				DomainPlaylistListType.valueOf(
					preferenceManager.viewString("$viewKey.sort", defaultSort.name)
				)
			}.getOrDefault(defaultSort)
		)

	val selectedReversed: StateFlow<Boolean>
		field = MutableStateFlow(
			preferenceManager.viewBoolean(
				"$viewKey.reversed",
				preferenceManager.playlistSortReversed
			)
		)

	private var userFilters = preferenceManager.viewInt(
		"$viewKey.filters",
		(initialFilters ?: preferenceManager.playlistFilters.toDomainFilters()).toBitmask()
	).toDomainFilters()

	val selectedFilters: StateFlow<Set<DomainFilter>>
		field = MutableStateFlow(userFilters)

	val gridState = LazyGridState()
	val canImportM3u: Boolean
		get() = (sessionManager.sessionState.value as? SessionState.Authenticated)
			?.serverInfo?.type == ServerType.LOCAL

	init {
		viewModelScope.launch {
			sessionManager.sessionState.collect {
				if (it is SessionState.Authenticated) refreshPlaylists(
					false
				)
			}
		}
		viewModelScope.launch {
			reachability.offlineFilterMode.collect { mode ->
				selectedFilters.value = userFilters.withOfflineMode(mode)
				refreshPlaylists(false)
			}
		}
	}

	fun refreshPlaylists(fullRefresh: Boolean) = launch {
		items = repository.getPlaylists(
			fullRefresh && reachability.isReachable.value,
			selectedSorting.value,
			selectedReversed.value,
			selectedFilters.value
		).cachedIn(viewModelScope)
	}

	fun importM3u(uri: Uri) = launch {
		check(canImportM3u) { "M3U import is available for the local library" }
		check(m3uPlaylistPersistence.import(uri)) { "Could not read this M3U playlist" }
		snackBarManager.notify(R.string.notice_imported_m3u_playlist)
		refreshPlaylists(false)
	}

	fun setSorting(sorting: DomainPlaylistListType) {
		selectedSorting.value = sorting
		preferenceManager.setViewString("$viewKey.sort", sorting.name)
		refreshPlaylists(false)
	}

	fun setReversed(reversed: Boolean) {
		selectedReversed.value = reversed
		preferenceManager.setViewBoolean("$viewKey.reversed", reversed)
		refreshPlaylists(false)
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
		refreshPlaylists(false)
	}

	fun starPlaylist(playlistId: String, isStarred: Boolean) {
		launch {
			if (isStarred) repository.starPlaylist(playlistId) else repository.unstarPlaylist(
				playlistId
			)
			refreshPlaylists(false)
		}
	}

}
