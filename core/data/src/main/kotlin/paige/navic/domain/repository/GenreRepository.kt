/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.domain.repository

import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.map
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import paige.navic.database.dao.GenreDao
import paige.navic.database.mapper.toDomainModel
import paige.navic.database.query.toGenreSqlQuery
import paige.navic.domain.manager.session.SessionManager
import paige.navic.domain.model.DomainFilter
import paige.navic.domain.model.DomainGenre
import paige.navic.preferences.AccountSettings

class GenreRepository(
	private val genreDao: GenreDao,
	private val dbRepository: DbRepository,
	private val sessionManager: SessionManager,
	private val accountSettings: AccountSettings
) {
	@OptIn(ExperimentalCoroutinesApi::class)
	private fun getLocalData(
		filters: Set<DomainFilter> = emptySet()
	): Flow<PagingData<DomainGenre>> =
		accountSettings.activeMusicFolderIdFlow.flatMapLatest { folderId ->
			Pager(
				config = PagingConfig(
					pageSize = 20,
					maxSize = 100
				),
				pagingSourceFactory = {
					genreDao.getGenresByQuery(
						toGenreSqlQuery(
							filters = filters,
							musicFolderId = folderId
						)
					)
				}
			).flow.map { data -> data.map { it.toDomainModel() } }
		}

	private suspend fun refreshLocalData(
		filters: Set<DomainFilter> = emptySet()
	): Flow<PagingData<DomainGenre>> {
		if (sessionManager.server != null) dbRepository.syncGenres().collectOrThrow()
		return getLocalData(filters)
	}

	suspend fun getGenres(
		fullRefresh: Boolean,
		filters: Set<DomainFilter> = emptySet()
	): Flow<PagingData<DomainGenre>> {
		val localData = getLocalData(filters)
		return if (fullRefresh) {
			refreshLocalData(filters)
		} else {
			localData
		}
	}
}
