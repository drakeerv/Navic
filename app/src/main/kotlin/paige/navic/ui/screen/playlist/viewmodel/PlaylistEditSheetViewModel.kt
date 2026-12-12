/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.ui.screen.playlist.viewmodel

import android.graphics.Bitmap
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.paging.PagingData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import paige.navic.R
import paige.navic.core.common.util.Logger
import paige.navic.database.dao.PlaylistDao
import paige.navic.database.entity.QueueSong
import paige.navic.domain.manager.session.DownloadManager
import paige.navic.domain.manager.session.SessionManager
import paige.navic.domain.manager.ui.SnackBarManager
import paige.navic.domain.repository.CollectionRepository
import paige.navic.ui.viewmodel.AsyncViewModel
import java.io.ByteArrayOutputStream
import kotlin.time.Clock

data class PlaylistEditState(
	val coverArtId: String? = null,
	val coverVersion: String? = null,
	val supportsCoverEdit: Boolean = false,
	val hasCover: Boolean = false
)

class PlaylistEditSheetViewModel(
	private val playlistId: String,
	private val repository: CollectionRepository,
	private val playlistDao: PlaylistDao,
	private val sessionManager: SessionManager,
	private val snackBarManager: SnackBarManager,
	downloadManager: DownloadManager
) : AsyncViewModel<PlaylistEditState>(snackBarManager = snackBarManager) {
	val name = TextFieldState()
	val comment = TextFieldState()
	val downloadedSongs = downloadManager.downloadedSongs

	private val _songs = MutableStateFlow<List<QueueSong>>(emptyList())
	val songs: StateFlow<List<QueueSong>> = _songs.asStateFlow()
	val pagingData = _songs.map { PagingData.from(it) }

	private val _selected = MutableStateFlow<Set<Int>>(emptySet())
	val selected: StateFlow<Set<Int>> = _selected.asStateFlow()

	private val _saving = MutableStateFlow(false)
	val saving: StateFlow<Boolean> = _saving.asStateFlow()

	private var originalSongIds: List<String> = emptyList()

	private val _events = Channel<Event>()
	val events = _events.receiveAsFlow()

	fun load() {
		_selected.value = emptySet()
		execute {
			val entity = withContext(Dispatchers.IO) {
				playlistDao.getPlaylistEntityById(playlistId)
			}
			val songs = withContext(Dispatchers.IO) {
				repository.getPlaylistSongs(playlistId)
			}
			originalSongIds = songs.map { it.id }
			_songs.value = songs
			name.setTextAndPlaceCursorAtEnd(entity?.name.orEmpty())
			comment.setTextAndPlaceCursorAtEnd(entity?.comment.orEmpty())
			val covers = sessionManager.playlistCovers
			PlaylistEditState(
				coverArtId = entity?.coverArtId ?: playlistId,
				coverVersion = entity?.modifiedAt?.toEpochMilliseconds()?.toString(),
				supportsCoverEdit = covers != null,
				hasCover = covers != null && runCatching {
					!covers.isImageAbsent(playlistId)
				}.getOrDefault(false)
			)
		}
	}

	fun move(from: Int, to: Int) {
		_songs.update { songs -> songs.toMutableList().apply { add(to, removeAt(from)) } }
		_selected.value = emptySet()
	}

	fun remove(index: Int) {
		_songs.update { songs -> songs.filterIndexed { position, _ -> position != index } }
		_selected.value = emptySet()
	}

	fun toggleSelection(index: Int) {
		_selected.update { if (index in it) it - index else it + index }
	}

	fun clearSelection() {
		_selected.value = emptySet()
	}

	fun deleteSelected() {
		val selected = _selected.value
		_songs.update { songs -> songs.filterIndexed { position, _ -> position !in selected } }
		_selected.value = emptySet()
	}

	fun uploadCover(bitmap: Bitmap) = launch {
		val covers = sessionManager.playlistCovers ?: return@launch
		runCatching {
			val stream = ByteArrayOutputStream()
			bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
			val bytes = stream.toByteArray()
			stream.close()
			covers.uploadPlaylistCover(playlistId, bytes, "image/png")
		}.onSuccess {
			snackBarManager.notify(R.string.notice_cover_uploaded)
			setCover(hasCover = true)
		}.onFailure {
			Logger.e("PlaylistEditSheetViewModel", "playlist cover upload failed", it)
			snackBarManager.notify(R.string.notice_cover_upload_failed)
		}
	}

	fun removeCover() = launch {
		val covers = sessionManager.playlistCovers ?: return@launch
		runCatching {
			covers.removePlaylistCover(playlistId)
		}.onSuccess {
			snackBarManager.notify(R.string.notice_cover_removed)
			setCover(hasCover = false)
		}.onFailure {
			Logger.e("PlaylistEditSheetViewModel", "playlist cover removal failed", it)
			snackBarManager.notify(R.string.notice_cover_removal_failed)
		}
	}

	fun confirm() {
		if (_saving.value) return
		_saving.value = true
		execute { state ->
			try {
				repository.savePlaylist(
					playlistId = playlistId,
					name = name.text.toString().trim(),
					comment = comment.text.toString().trim(),
					songs = _songs.value,
					originalSongIds = originalSongIds
				)
				_events.send(Event.Dismiss)
				state ?: PlaylistEditState()
			} finally {
				_saving.value = false
			}
		}
	}

	private fun setCover(hasCover: Boolean) = updateData {
		it.copy(
			hasCover = hasCover,
			coverVersion = Clock.System.now().toEpochMilliseconds().toString()
		)
	}

	sealed class Event {
		data object Dismiss : Event()
	}
}
