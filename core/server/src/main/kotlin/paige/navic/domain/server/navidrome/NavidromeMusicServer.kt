/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.domain.server.navidrome

import paige.navic.domain.model.DomainAlbum
import paige.navic.domain.model.DomainShare
import paige.navic.domain.model.DomainShareItem
import paige.navic.domain.model.DomainSong
import paige.navic.domain.server.BulkLibraryServer
import paige.navic.domain.server.ChatServer
import paige.navic.domain.server.MusicFolderServer
import paige.navic.domain.server.MusicServer
import paige.navic.domain.server.PlaylistCoverServer
import paige.navic.domain.server.RadioServer
import paige.navic.domain.server.ScrobbleProvider
import paige.navic.domain.server.ServerException
import paige.navic.domain.server.ServerInfo
import paige.navic.domain.server.ServerType
import paige.navic.domain.server.ShareServer
import paige.navic.domain.server.navidrome.api.NavidromeClient
import paige.navic.domain.server.navidrome.api.toDomain
import kotlin.time.Clock
import kotlin.time.Instant

class NavidromeMusicServer(
	private val delegate: MusicServer,
	private val subsonicShares: ShareServer,
	private val navidrome: NavidromeClient,
	private val baseUrl: String,
	private val username: String,
	private val musicFolderIdProvider: () -> String? = { null }
) : MusicServer by delegate,
	MusicFolderServer by (delegate as MusicFolderServer),
	BulkLibraryServer,
	ScrobbleProvider,
	ShareServer,
	PlaylistCoverServer,
	RadioServer by (delegate as RadioServer),
	ChatServer by (delegate as ChatServer) {
	@Volatile
	private var isNavidrome: Boolean? = null

	override suspend fun serverInfo(): ServerInfo =
		delegate.serverInfo().copy(type = ServerType.NAVIDROME)

	override suspend fun scrobble(id: String, submission: Boolean, time: Instant?) {
		(delegate as? ScrobbleProvider)?.scrobble(id, submission, time)
	}

	private suspend fun navidromeOrNull(): NavidromeClient? {
		val navidrome = isNavidrome ?: (delegate.serverInfo().type == ServerType.NAVIDROME)
			.also { isNavidrome = it }

		return this.navidrome.takeIf { navidrome }
	}

	override suspend fun getAlbum(id: String): DomainAlbum {
		val album = delegate.getAlbum(id)
		val paths = navidromeOrNull()?.getAlbumSongPaths(id).orEmpty()

		return album.copy(
			songs = album.songs.map { song ->
				paths[song.id]?.let { song.copy(filePath = it) } ?: song
			}
		)
	}

	override suspend fun getSong(id: String): DomainSong {
		val subsonicSong = delegate.getSong(id)
		val realFilePath = navidromeOrNull()?.getSongFilePath(id)
			?: return subsonicSong

		return subsonicSong.copy(
			filePath = realFilePath
		)
	}

	// the native api is the only bulk source, and the reason this wrapper exists:
	// ~6 requests for the whole library instead of one getAlbum per album
	override suspend fun getLibraryAlbumPage(offset: Int, size: Int): List<DomainAlbum> =
		navidrome.albumPage(
			start = offset,
			end = offset + size,
			libraryId = musicFolderIdProvider()
		).map { it.toDomain() }

	override suspend fun getLibrarySongPage(offset: Int, size: Int): List<DomainSong> =
		navidrome.songPage(
			start = offset,
			end = offset + size,
			libraryId = musicFolderIdProvider()
		).map { it.toDomain() }

	override suspend fun getShares(): List<DomainShare> = subsonicShares.getShares()

	override suspend fun createShare(
		ids: List<String>,
		description: String?,
		expiresAt: Instant?,
		downloadable: Boolean
	): DomainShare {
		val client = navidromeOrNull()
			?: return subsonicShares.createShare(ids, description, expiresAt, downloadable)

		val id = client.createShare(ids, description, downloadable, expiresAt)

		return DomainShare(
			id = id,
			url = "${baseUrl.removeSuffix("/")}/share/$id",
			description = description,
			username = username,
			createdAt = Clock.System.now(),
			expiresAt = expiresAt,
			lastVisited = null,
			visitCount = 0,
			items = ids.map { DomainShareItem(id = it, coverArtId = null) }
		)
	}

	override suspend fun deleteShare(id: String) = subsonicShares.deleteShare(id)

	override suspend fun isImageAbsent(playlistId: String): Boolean {
		val client =
			navidromeOrNull() ?: throw ServerException("Only implemented for Navidrome servers")

		val playlist = client.getPlaylistInfo(playlistId)

		return playlist.imageAbsent
			?: (playlist.uploadedImage == null && playlist.imageHash == null)
	}

	override suspend fun uploadPlaylistCover(id: String, bytes: ByteArray, contentType: String) {
		val client = navidromeOrNull()
			?: throw ServerException(
				"Playlist cover upload only works for Navidrome servers for now. Sorry."
			)

		client.uploadPlaylistCover(id, bytes)
	}

	override suspend fun removePlaylistCover(id: String) {
		val client = navidromeOrNull()
			?: throw ServerException(
				"Playlist cover removal only works for Navidrome servers for now. Sorry."
			)

		client.removePlaylistCover(id)
	}
}
