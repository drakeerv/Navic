/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.ui.screen.playlist.viewmodel

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import paige.navic.R
import paige.navic.database.dao.PlaylistDao
import paige.navic.database.entity.PlaylistSongCrossRef
import paige.navic.database.mapper.toDomainModel
import paige.navic.database.query.toSqlQuery
import paige.navic.domain.manager.session.SessionManager
import paige.navic.domain.manager.ui.SnackBarManager
import paige.navic.domain.model.DomainPlaylist
import paige.navic.domain.model.DomainPlaylistListType
import paige.navic.domain.model.state.UiState
import paige.navic.ui.viewmodel.AsyncViewModel

data class PlaylistUpdateViewState(
	val playlists: List<DomainPlaylist> = listOf()
)

class PlaylistUpdateDialogViewModel(
	private val songIds: List<String>,
	private val playlistToExclude: String?,
	private val playlistDao: PlaylistDao,
	private val sessionManager: SessionManager,
	private val snackBarManager: SnackBarManager
) : AsyncViewModel<PlaylistUpdateViewState>(
	initialState = UiState.Loading(PlaylistUpdateViewState()),
	snackBarManager = snackBarManager
) {
	private val _events = Channel<Event>()
	val events = _events.receiveAsFlow()

	init {
		refreshResults()
	}

	fun refreshResults() = execute {
		PlaylistUpdateViewState(
			playlists = playlistDao
				.getPlaylistIdsByQuery(DomainPlaylistListType.DateModified.toSqlQuery())
				.mapNotNull { playlistDao.getPlaylistById(it)?.toDomainModel() }
				.filter { it.id != playlistToExclude }
		)
	}

	fun addToPlaylist(playlist: DomainPlaylist) {
		launch {
			val playlistWithSongs = playlistDao.getPlaylistById(playlist.id) ?: return@launch
			val firstPosition =
				(playlistWithSongs.songs.maxOfOrNull { it.crossRef.position } ?: -1) + 1
			val positions = songIds.indices.map { firstPosition + it }
			playlistDao.appendPlaylistSongs(
				playlistWithSongs.playlist.playlistId,
				positions.mapIndexed { index, position ->
					PlaylistSongCrossRef(
						playlistId = playlistWithSongs.playlist.playlistId,
						songId = songIds[index],
						position = position
					)
				}
			)
			sessionManager.server?.updatePlaylist(
				playlist.id,
				songIdsToAdd = songIds
			)
			snackBarManager.notifyWithAction(
				resource = R.string.notice_added_to_playlist,
				actionLabelRes = R.string.action_undo,
				onAction = { undoAddToPlaylist(playlist.id, positions) },
				playlist.name.orEmpty()
			)
			_events.send(Event.Dismiss)
		}
	}

	private fun undoAddToPlaylist(playlistId: String, positions: List<Int>) {
		launch {
			playlistDao.removePlaylistSongs(playlistId, positions)
			sessionManager.server?.updatePlaylist(
				playlistId,
				songIndicesToRemove = positions
			)
		}
	}

	enum class Event {
		Dismiss
	}
}
