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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import paige.navic.database.dao.AlbumDao
import paige.navic.database.dao.PlaylistDao
import paige.navic.database.dao.SongDao
import paige.navic.database.entity.PlaylistSongCrossRef
import paige.navic.database.entity.QueueSong
import paige.navic.database.mapper.toDomainModel
import paige.navic.database.mapper.toEntity
import paige.navic.domain.manager.session.SessionManager
import paige.navic.domain.manager.session.connectivity.ReachabilityFlow
import paige.navic.domain.model.DomainAlbum
import paige.navic.domain.model.DomainAlbumInfo
import paige.navic.domain.model.DomainPlaylist
import paige.navic.domain.model.DomainSong
import paige.navic.domain.model.DomainSongCollection
import kotlin.time.Clock
import kotlin.time.Duration

class CollectionRepository(
	private val albumDao: AlbumDao,
	private val playlistDao: PlaylistDao,
	private val songDao: SongDao,
	private val dbRepository: DbRepository,
	private val sessionManager: SessionManager,
	private val reachability: ReachabilityFlow
) {
	suspend fun getLocalData(collectionId: String): DomainSongCollection {
		return albumDao.getAlbumById(collectionId)?.toDomainModel()
			?: playlistDao.getPlaylistById(collectionId)?.toDomainModel()
			?: error("Collection ID $collectionId is neither a known album or playlist")
	}

	private suspend fun refreshLocalData(collectionId: String): DomainSongCollection {
		val server = sessionManager.server ?: return getLocalData(collectionId)
		when (val collection = getLocalData(collectionId)) {
			is DomainAlbum -> {
				val album = server.getAlbum(collection.id)
				songDao.updateSongsByAlbumId(album.id, album.songs.map { it.toEntity() })
				albumDao.insertAlbum(album.toEntity())
				albumDao.getAlbumById(collectionId)
			}

			is DomainPlaylist -> {
				val playlist = server.getPlaylist(collection.id)
				playlistDao.insertPlaylist(playlist.toEntity())
				dbRepository.syncPlaylistSongs(collection.id).collectOrThrow()
				playlistDao.getPlaylistById(collectionId)
			}
		}
		return getLocalData(collectionId)
	}

	suspend fun getCollection(
		fullRefresh: Boolean,
		collectionId: String
	): DomainSongCollection {
		val localData = getLocalData(collectionId)
		return if (fullRefresh && reachability.isReachable.value) {
			refreshLocalData(collectionId)
		} else {
			localData
		}
	}

	fun getOtherAlbums(artistId: String, albumId: String) = albumDao
		.getAlbumsByArtistExcluding(artistId, albumId)
		.map { it.map { album -> album.toDomainModel() } }

	suspend fun getSongById(songId: String) = songDao
		.getSongById(songId)
		?.toDomainModel()

	suspend fun getAlbumInfo(albumId: String): DomainAlbumInfo {
		if (!reachability.isReachable.value) {
			return DomainAlbumInfo(null, null, null, null, null, null)
		}
		return sessionManager.server?.getAlbumInfo(albumId)
			?: DomainAlbumInfo(null, null, null, null, null, null)
	}

	suspend fun createPlaylist(
		name: String,
		songIds: List<String>,
		replacesLocalId: String? = null
	): DomainPlaylist? {
		val server = sessionManager.server ?: return null
		val playlist = server.createPlaylist(name, songIds)

		if (replacesLocalId != null) {
			playlistDao.deletePlaylist(replacesLocalId)
			playlistDao.deletePlaylistSongCrossRefs(replacesLocalId)
		}

		playlistDao.insertPlaylist(playlist.toEntity())
		playlistDao.replacePlaylistSongs(
			playlist.id,
			(playlist.songs.map { it.id }.ifEmpty { songIds }).mapIndexed { index, songId ->
				PlaylistSongCrossRef(playlist.id, songId, index)
			}
		)
		return playlist
	}

	suspend fun removeSongFromPlaylist(playlistId: String, position: Int) {
		sessionManager.server?.updatePlaylist(
			id = playlistId,
			songIndicesToRemove = listOf(position)
		)
	}

	fun getPagedPlaylistSongs(playlistId: String): Flow<PagingData<DomainSong>> {
		return Pager(
			config = PagingConfig(
				pageSize = 20,
				prefetchDistance = 10
			),
			pagingSourceFactory = {
				songDao.getPagedSongsByPlaylistId(playlistId)
			}
		).flow.map { pagingData -> pagingData.map { it.toDomainModel() } }
	}

	suspend fun getPlaylistSongs(playlistId: String): List<QueueSong> =
		playlistDao.getPlaylistPlayableSongs(playlistId, Int.MAX_VALUE, 0)

	suspend fun savePlaylist(
		playlistId: String,
		name: String,
		comment: String,
		songs: List<QueueSong>,
		originalSongIds: List<String>
	) {
		val entity = playlistDao.getPlaylistEntityById(playlistId)
		val newName = name.ifBlank { entity?.name.orEmpty() }
		if (entity != null) {
			playlistDao.updatePlaylist(
				entity.copy(
					name = newName,
					comment = comment.ifBlank { null },
					songCount = songs.size,
					duration = songs.fold(Duration.ZERO) { acc, song -> acc + song.duration },
					modifiedAt = Clock.System.now()
				)
			)
		}
		playlistDao.replacePlaylistSongs(
			playlistId,
			songs.mapIndexed { index, song ->
				PlaylistSongCrossRef(playlistId, song.id, index)
			}
		)

		val server = sessionManager.server ?: return
		when (val change = playlistOrderChange(originalSongIds, songs.map { it.id })) {
			is PlaylistOrderChange.Remove -> server.updatePlaylist(
				id = playlistId,
				name = newName,
				comment = comment,
				songIndicesToRemove = change.indices
			)

			is PlaylistOrderChange.Replace -> server.updatePlaylist(
				id = playlistId,
				name = newName,
				comment = comment,
				songIdsToAdd = change.songIds,
				songIndicesToRemove = change.indices
			)

			is PlaylistOrderChange.None -> server.updatePlaylist(
				id = playlistId,
				name = newName,
				comment = comment
			)
		}
	}
}

private sealed interface PlaylistOrderChange {
	data object None : PlaylistOrderChange
	data class Remove(val indices: List<Int>) : PlaylistOrderChange
	data class Replace(val indices: List<Int>, val songIds: List<String>) : PlaylistOrderChange
}

// reorder has no subsonic call, so a moved song means rewriting the whole playlist
private fun playlistOrderChange(
	original: List<String>,
	updated: List<String>
): PlaylistOrderChange {
	if (original == updated) return PlaylistOrderChange.None

	val used = BooleanArray(original.size)
	val matched = IntArray(updated.size) { -1 }
	updated.forEachIndexed { position, songId ->
		for (index in original.indices) {
			if (!used[index] && original[index] == songId) {
				used[index] = true
				matched[position] = index
				break
			}
		}
	}

	val allMatched = matched.all { it >= 0 }
	val inOrder = matched.asList().zipWithNext().all { [a, b] -> b > a }
	return if (allMatched && inOrder) {
		PlaylistOrderChange.Remove(original.indices.filterNot { used[it] })
	} else {
		PlaylistOrderChange.Replace(original.indices.toList(), updated)
	}
}
