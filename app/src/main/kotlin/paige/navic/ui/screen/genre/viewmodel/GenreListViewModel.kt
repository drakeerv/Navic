/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.ui.screen.genre.viewmodel

import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import paige.navic.domain.manager.session.SessionManager
import paige.navic.domain.manager.session.SessionState
import paige.navic.domain.manager.session.connectivity.ReachabilityFlow
import paige.navic.domain.manager.ui.SnackBarManager
import paige.navic.domain.model.DomainFilter
import paige.navic.domain.model.DomainGenre
import paige.navic.domain.model.settings.OfflineFilterMode
import paige.navic.domain.repository.GenreRepository
import paige.navic.ui.viewmodel.AsyncViewModel

class GenreListViewModel(
	private val repository: GenreRepository,
	private val sessionManager: SessionManager,
	private val reachability: ReachabilityFlow,
	snackBarManager: SnackBarManager
) : AsyncViewModel<Flow<PagingData<DomainGenre>>>(snackBarManager = snackBarManager) {

	val gridState = LazyGridState()

	init {
		viewModelScope.launch {
			sessionManager.sessionState.collect {
				if (it is SessionState.Authenticated) refreshGenres(
					false
				)
			}
		}
		viewModelScope.launch {
			reachability.offlineFilterMode.collect {
				refreshGenres(false)
			}
		}
	}

	fun refreshGenres(fullRefresh: Boolean) {
		execute {
			val reachable = reachability.isReachable.value
			val filters = if (reachability.offlineFilterMode.value == OfflineFilterMode.DownloadsOnly) {
				setOf(DomainFilter.Downloaded)
			} else {
				emptySet()
			}
			repository.getGenres(fullRefresh && reachable, filters).cachedIn(viewModelScope)
		}
	}
}
