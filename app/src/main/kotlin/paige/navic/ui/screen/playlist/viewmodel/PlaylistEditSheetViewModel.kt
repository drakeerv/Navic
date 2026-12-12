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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import paige.navic.R
import paige.navic.core.common.util.Logger
import paige.navic.database.dao.PlaylistDao
import paige.navic.database.dao.SongDao
import paige.navic.database.entity.CreatePlaylistContent
import paige.navic.database.entity.PlaylistEntity
import paige.navic.database.entity.PlaylistSongCrossRef
import paige.navic.database.entity.QueueSong
import paige.navic.database.entity.SyncActionType
import paige.navic.database.mapper.toDomainModel
import paige.navic.domain.manager.session.DownloadManager
import paige.navic.domain.manager.session.SessionManager
import paige.navic.domain.manager.session.SyncManager
import paige.navic.domain.manager.ui.SnackBarManager
import paige.navic.domain.model.DomainPlaylist
import paige.navic.domain.repository.CollectionRepository
import paige.navic.ui.viewmodel.AsyncViewModel
import java.io.ByteArrayOutputStream
import java.util.UUID
import kotlin.time.Clock
import kotlin.time.Duration

data class PlaylistEditState(
	val coverArtId: String? = null,
	val coverVersion: String? = null,
	val supportsCoverEdit: Boolean = false,
	val hasCover: Boolean = false
)

class PlaylistEditSheetViewModel(
	private val playlistId: String,
	private val songIds: List<String>,
	private val repository: CollectionRepository,
	private val playlistDao: PlaylistDao,
	private val songDao: SongDao,
	private val sessionManager: SessionManager,
	private val syncManager: SyncManager,
	private val snackBarManager: SnackBarManager,
	downloadManager: DownloadManager
) : AsyncViewModel<PlaylistEditState>(snackBarManager = snackBarManager) {
	private val isCreating = playlistId.isBlank()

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
			if (isCreating) {
				val songs = withContext(Dispatchers.IO) {
					val byId = songDao.getQueueSongsByIds(songIds).associateBy { it.id }
					songIds.mapNotNull(byId::get)
				}
				originalSongIds = songs.map { it.id }
				_songs.value = songs
				PlaylistEditState(coverArtId = songs.firstOrNull()?.coverArtId)
			} else {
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
	}

	fun addSongs(songIds: List<String>) = launch {
		appendSongs(
			withContext(Dispatchers.IO) {
				val byId = songDao.getQueueSongsByIds(songIds).associateBy { it.id }
				songIds.mapNotNull(byId::get)
			}
		)
	}

	private fun appendSongs(songs: List<QueueSong>) {
		val newSongs = songs.filter { song -> _songs.value.none { it.id == song.id } }
		if (newSongs.isEmpty()) return
		_songs.update { it + newSongs }
		snackBarManager.notify(R.string.notice_added_songs, newSongs.size)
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
				if (isCreating) {
					_events.send(Event.Dismiss(createPlaylist()))
				} else {
					repository.savePlaylist(
						playlistId = playlistId,
						name = name.text.toString().trim(),
						comment = comment.text.toString().trim(),
						songs = _songs.value,
						originalSongIds = originalSongIds
					)
					_events.send(Event.Dismiss(null))
				}
				state ?: PlaylistEditState()
			} finally {
				_saving.value = false
			}
		}
	}

	private suspend fun createPlaylist(): DomainPlaylist {
		val playlistName = name.text.toString().trim()
		val songs = _songs.value
		val songIds = songs.map { it.id }

		val remote = try {
			repository.createPlaylist(playlistName, songIds)
		} catch (e: CancellationException) {
			throw e
		} catch (e: Exception) {
			Logger.e("PlaylistEditSheetViewModel", "playlist creation failed, queueing it", e)
			null
		}
		if (remote != null) {
			snackBarManager.notify(R.string.notice_created_playlist, playlistName)
			return remote
		}

		val localId = "local_${UUID.randomUUID()}"
		val now = Clock.System.now()

		val entity = PlaylistEntity(
			playlistId = localId,
			name = playlistName,
			comment = comment.text.toString().trim().ifBlank { null },
			owner = sessionManager.username,
			coverArtId = songs.firstOrNull()?.coverArtId,
			songCount = songs.size,
			duration = songs.fold(Duration.ZERO) { acc, song -> acc + song.duration },
			public = false,
			readOnly = false,
			createdAt = now,
			modifiedAt = now,
			validUntil = null,
			allowedUsers = emptyList()
		)

		withContext(Dispatchers.IO) {
			playlistDao.insertPlaylist(entity)
			playlistDao.insertPlaylistSongCrossRefs(
				songs.mapIndexed { index, song ->
					PlaylistSongCrossRef(localId, song.id, index)
				}
			)
		}

		syncManager.enqueueAction(
			actionType = SyncActionType.CREATE_PLAYLIST,
			itemId = localId,
			content = Json.encodeToString(
				CreatePlaylistContent(playlistName, songs.map { it.id })
			)
		)

		snackBarManager.notify(R.string.notice_created_playlist, playlistName)
		return withContext(Dispatchers.IO) {
			playlistDao.getPlaylistById(localId)?.toDomainModel() ?: entity.toDomainModel()
		}
	}

	private fun setCover(hasCover: Boolean) = updateData {
		it.copy(
			hasCover = hasCover,
			coverVersion = Clock.System.now().toEpochMilliseconds().toString()
		)
	}

	sealed class Event {
		data class Dismiss(val playlist: DomainPlaylist? = null) : Event()
	}
}
