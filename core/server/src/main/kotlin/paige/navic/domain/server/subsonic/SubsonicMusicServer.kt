/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.domain.server.subsonic

import androidx.media3.common.Player
import dev.zt64.subsonic.api.model.Album
import dev.zt64.subsonic.api.model.Artists
import dev.zt64.subsonic.api.model.Genre
import dev.zt64.subsonic.api.model.MediaType
import dev.zt64.subsonic.api.model.PlaybackState
import dev.zt64.subsonic.api.model.SubsonicErrorCode
import dev.zt64.subsonic.api.model.SubsonicException
import dev.zt64.subsonic.api.model.SubsonicResponse
import dev.zt64.subsonic.client.SubsonicClient
import io.ktor.http.ContentType
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import paige.navic.core.jsontape.TapeJson
import paige.navic.domain.model.DomainAlbum
import paige.navic.domain.model.DomainAlbumInfo
import paige.navic.domain.model.DomainAlbumListType
import paige.navic.domain.model.DomainArtist
import paige.navic.domain.model.DomainArtistInfo
import paige.navic.domain.model.DomainChatMessage
import paige.navic.domain.model.DomainGenre
import paige.navic.domain.model.DomainMusicFolder
import paige.navic.domain.model.DomainPlaybackState
import paige.navic.domain.model.DomainPlaylist
import paige.navic.domain.model.DomainRadio
import paige.navic.domain.model.DomainSearchResult
import paige.navic.domain.model.DomainShare
import paige.navic.domain.model.DomainSong
import paige.navic.domain.model.DomainUser
import paige.navic.domain.model.ServerLyrics
import paige.navic.domain.server.ChatServer
import paige.navic.domain.server.InvalidCredentialsException
import paige.navic.domain.server.MusicFolderServer
import paige.navic.domain.server.MusicServer
import paige.navic.domain.server.PlaybackStream
import paige.navic.domain.server.RadioServer
import paige.navic.domain.server.ScrobbleProvider
import paige.navic.domain.server.ServerException
import paige.navic.domain.server.ServerFeature
import paige.navic.domain.server.ServerInfo
import paige.navic.domain.server.ServerType
import paige.navic.domain.server.ShareServer
import paige.navic.domain.server.subsonic.mapper.toApi
import paige.navic.domain.server.subsonic.mapper.toDomainModel
import kotlin.time.Clock
import kotlin.time.Instant
import dev.zt64.subsonic.api.model.Playlist as ApiPlaylist

class SubsonicMusicServer(
	private val client: SubsonicClient,
	private val username: String?,
	private val tape: TapeJson? = null,
	private val musicFolderIdProvider: () -> String? = { null }
) : MusicServer, MusicFolderServer, ScrobbleProvider, ChatServer, ShareServer, RadioServer {
	private companion object {
		val SEMVER_REGEX = Regex("""^(0|[1-9]\d*)\.(0|[1-9]\d*)\.(0|[1-9]\d*)""")
		const val ID3_SUPPORT = "v1.8.0"
	}

	private val subsonicJson = Json {
		ignoreUnknownKeys = true
		explicitNulls = false
		encodeDefaults = true
	}

	private var features: Set<ServerFeature>? = null

	private data class SemanticVersioning(
		val major: Int = 0,
		val minor: Int = 0,
		val patch: Int = 0
	) : Comparable<SemanticVersioning> {
		override fun compareTo(other: SemanticVersioning): Int {
			if (this.major != other.major) return this.major.compareTo(other.major)
			if (this.minor != other.minor) return this.minor.compareTo(other.minor)
			return this.patch.compareTo(other.patch)
		}
	}

	private fun parseSubsonicVersion(version: String): SemanticVersioning? {
		val cleaned = version.trim().removePrefix("v")
		val matchResult = SEMVER_REGEX.find(cleaned) ?: return null

		return SemanticVersioning(
			major = matchResult.groupValues.getOrNull(1)?.toIntOrNull() ?: 0,
			minor = matchResult.groupValues.getOrNull(2)?.toIntOrNull() ?: 0,
			patch = matchResult.groupValues.getOrNull(3)?.toIntOrNull() ?: 0
		)
	}

	private suspend fun isEqualOrAboveSubsonicVersion(target: String): Boolean {
		val currentVersion = serverInfo().version?.let {
			parseSubsonicVersion(it)
		} ?: return false

		val targetVersion = parseSubsonicVersion(target) ?: return false

		return currentVersion >= targetVersion
	}

	private suspend fun supportsID3() = isEqualOrAboveSubsonicVersion(ID3_SUPPORT)

	override suspend fun ping() {
		call { client.ping() }
	}

	override suspend fun serverInfo(): ServerInfo {
		val response = call { client.ping() }
		val subsonicExtensions = if (response.openSubsonic) {
			runCatching {
				client.getOpenSubsonicExtensions()
			}.getOrDefault(emptyList())
		} else {
			emptyList()
		}

		val supportsChat = runCatching { client.getChatMessages() }.isSuccess
		val detectedFeatures = buildSet {
			subsonicExtensions
				.map { it.name to it.versions }
				.mapNotNull { [name, version] ->
					when (name) {
						"transcoding" if version.contains(1) -> ServerFeature.TRANSCODE_DECISION
						"transcodeOffset" if version.contains(1) -> ServerFeature.TRANSCODE_OFFSET
						"playbackReport" if version.contains(1) -> ServerFeature.PLAYBACK_REPORT
						else -> null
					}
				}.forEach(::add)

			if (supportsChat) {
				add(ServerFeature.CHAT)
			}
		}
		features = detectedFeatures

		return ServerInfo(
			type = when {
				response.type.equals("navidrome", ignoreCase = true) -> ServerType.NAVIDROME
				response.type.equals("jellyfin", ignoreCase = true) -> ServerType.JELLYFIN
				else -> ServerType.SUBSONIC
			},
			version = response.version,
			features = detectedFeatures,
			details = buildMap {
				put("OpenSubsonic", response.openSubsonic.toString())
				response.serverVersion?.let { put("Server version", it) }
				response.type?.let { put("Reported type", it) }
			}
		)
	}

	override suspend fun currentUser(): DomainUser {
		val tokenUsername = username ?: call { client.tokenInfo() }.username
		val user = if (username != null) {
			call { client.getUser(tokenUsername) }
		} else {
			runCatching { call { client.getUser(tokenUsername) } }.getOrNull()
		}

		return user?.toDomainModel() ?: DomainUser(username = tokenUsername)
	}

	override suspend fun getMusicFolders(): List<DomainMusicFolder> =
		call { client.getDirectories() }.map {
			DomainMusicFolder(id = it.id.toString(), name = it.name)
		}

	override suspend fun getAlbums(
		type: DomainAlbumListType,
		size: Int,
		offset: Int
	): List<DomainAlbum> {
		val useID3 = supportsID3()
		val typeParam = type.toApi().value
		val endpoint = if (useID3) "getAlbumList2" else "getAlbumList"
		val path = if (useID3) "albumList2" else "albumList"
		val folderId = musicFolderIdProvider()

		if (folderId != null || (tape != null && type == DomainAlbumListType.AlphabeticalByName)) {
			val params = buildList {
				add("type" to typeParam)
				add("size" to size.toString())
				add("offset" to offset.toString())
				if (folderId != null) add("musicFolderId" to folderId)
				when (type) {
					is DomainAlbumListType.ByYear -> {
						add("fromYear" to type.fromYear.toString())
						add("toYear" to type.toYear.toString())
					}

					is DomainAlbumListType.ByGenre -> {
						add("genre" to type.genre)
					}

					else -> Unit
				}
			}.toTypedArray()

			val body = client.rawBytes(endpoint, *params)
			tapeDecodeBytes(path, ListSerializer(Album.serializer()), body)?.let { albums ->
				return albums.map { it.toDomainModel() }
			}
			if (folderId != null) {
				return when (
					val response = subsonicJson.decodeFromString(
						SubsonicResponse.serializer(ListSerializer(Album.serializer())),
						body.decodeToString()
					)
				) {
					is SubsonicResponse.Success -> response.data.map { it.toDomainModel() }
					is SubsonicResponse.Empty -> emptyList()
					is SubsonicResponse.Error ->
						throw response.error.code.toServerException(response.error.message)
				}
			}
		}

		return call {
			if (useID3) {
				client.getAlbumsID3(type.toApi(), size, offset)
			} else {
				client.getAlbums(type.toApi(), size, offset)
			}
		}.map { it.toDomainModel() }
	}

	override suspend fun getAlbum(id: String): DomainAlbum {
		tapeDecode("album", Album.serializer()) {
			client.rawBytes("getAlbum", "id" to id)
		}?.let { return it.toDomainModel(includeSongs = true) }

		return call { client.getAlbum(id) }.toDomainModel(includeSongs = true)
	}

	override suspend fun getSong(id: String): DomainSong =
		call { client.getSong(id) }.toDomainModel()

	override suspend fun getArtists(): List<DomainArtist> {
		val folderId = musicFolderIdProvider()
		val params = buildList {
			if (folderId != null) add("musicFolderId" to folderId)
		}.toTypedArray()

		tapeDecode("artists", Artists.serializer()) {
			client.rawBytes("getArtists", *params)
		}?.let { artists ->
			return artists.index.flatMap { index -> index.artists }.map { it.toDomainModel() }
		}

		return call { client.getArtists(folder = folderId) }
			.index
			.flatMap { index -> index.artists }
			.map { it.toDomainModel() }
	}

	override suspend fun getArtistInfo(id: String): DomainArtistInfo =
		call { client.getArtistInfo(id) }.toDomainModel()

	override suspend fun getAlbumInfo(id: String): DomainAlbumInfo = call {
		if (supportsID3()) {
			client.getAlbumInfoID3(id)
		} else {
			client.getAlbumInfo(id)
		}
	}.toDomainModel()

	override suspend fun getGenres(): List<DomainGenre> {
		tapeDecode("genres", ListSerializer(Genre.serializer())) {
			client.rawBytes("getGenres")
		}?.let { genres -> return genres.map { it.toDomainModel() } }

		return call { client.getGenres() }.map { it.toDomainModel() }
	}

	override suspend fun getPlaylists(): List<DomainPlaylist> {
		tapeDecode("playlists", ListSerializer(ApiPlaylist.serializer())) {
			client.rawBytes("getPlaylists")
		}?.let { playlists -> return playlists.map { it.toDomainModel() } }

		return call { client.getPlaylists() }.map { it.toDomainModel() }
	}

	override suspend fun getPlaylist(id: String): DomainPlaylist {
		tapeDecode("playlist", ApiPlaylist.serializer()) {
			client.rawBytes("getPlaylist", "id" to id)
		}?.let { return it.toDomainModel(includeSongs = true) }

		return call { client.getPlaylist(id) }.toDomainModel(includeSongs = true)
	}

	override suspend fun getSimilarSongs(id: String, count: Int): List<DomainSong> =
		call {
			// the ID3 equivalent for this only accepts an artist ID for some reason.
			// https://www.subsonic.org/pages/api.jsp#getSimilarSongs2
			// I'm hoping this won't break compatibility with LMS. if it does, feel free to fix this, I won't :)
			client.getSimilarSongs(id, count)
		}.map { it.toDomainModel() }

	override suspend fun search(query: String): DomainSearchResult {
		val folderId = musicFolderIdProvider()?.toIntOrNull()
		return call {
			if (supportsID3()) {
				client.searchID3(query, musicFolderId = folderId)
			} else {
				client.search(query, musicFolderId = folderId)
			}
		}.toDomainModel()
	}

	override suspend fun getLyrics(songId: String): ServerLyrics? =
		getLyricsList(songId).firstOrNull()

	override suspend fun getLyricsList(songId: String): List<ServerLyrics> =
		call { client.getLyrics(songId) }.map { it.toDomainModel() }

	override suspend fun star(id: String) {
		call { client.star(id) }
	}

	override suspend fun unstar(id: String) {
		call { client.unstar(id) }
	}

	override suspend fun setRating(id: String, rating: Int) {
		call { client.setRating(id, rating) }
	}

	override suspend fun scrobble(id: String, submission: Boolean, time: Instant?) {
		call {
			client.scrobble(
				id = id,
				time = time ?: Clock.System.now(),
				submission = submission
			)
		}
	}

	override suspend fun reportPlayback(
		id: String,
		positionMs: Long,
		state: DomainPlaybackState,
		isDeviceMuted: Boolean,
		deviceVolume: Int,
		@Player.RepeatMode repeatMode: Int,
		shuffleModeEnabled: Boolean,
		playbackRate: Float
	) {
		val apiState = when (state) {
			DomainPlaybackState.STARTING -> PlaybackState.STARTING
			DomainPlaybackState.PLAYING -> PlaybackState.PLAYING
			DomainPlaybackState.PAUSED -> PlaybackState.PAUSED
			DomainPlaybackState.STOPPED -> PlaybackState.STOPPED
		}
		call {
			client.reportPlayback(
				mediaId = id,
				mediaType = MediaType.SONG,
				positionMs = positionMs,
				state = apiState,
				playbackRate = playbackRate
			)
		}
	}

	override suspend fun createPlaylist(name: String, songIds: List<String>): DomainPlaylist =
		call { client.createPlaylist(name, songIds) }.toDomainModel()

	override suspend fun updatePlaylist(
		id: String,
		name: String?,
		comment: String?,
		public: Boolean?,
		songIdsToAdd: List<String>,
		songIndicesToRemove: List<Int>
	) {
		call {
			client.updatePlaylist(
				id = id,
				name = name,
				comment = comment,
				public = public,
				songIdsToAdd = songIdsToAdd,
				songIndicesToRemove = songIndicesToRemove
			)
		}
	}

	override suspend fun deletePlaylist(id: String) {
		call { client.deletePlaylist(id) }
	}

	override suspend fun getPlaybackStream(
		id: String,
		bitrateKbps: Int,
		format: String?,
		skipTranscodeDecisions: Boolean
	): PlaybackStream {
		val directUrl = client.getStreamUrl(
			id,
			maxBitRate = bitrateKbps,
			format
		)
		val requestedTranscode = bitrateKbps > 0 || format != null
		// only worth asking the server when we actually asked for a transcode, this
		// mirrors the condition NavicMediaSourceFactory uses to pick its seeking strategy
		val askServer = requestedTranscode || bitrateKbps < 0
		if (skipTranscodeDecisions || !askServer) {
			return PlaybackStream(directUrl, isTranscode = requestedTranscode)
		}

		val supportedFeatures = features ?: serverInfo().features
		if (ServerFeature.TRANSCODE_DECISION !in supportedFeatures) {
			return PlaybackStream(directUrl, isTranscode = requestedTranscode)
		}

		val decision = call {
			client.getTranscodeDecision(
				id,
				MediaType.SONG,
				SubsonicClientInfo.buildClientInfo(bitrateKbps.coerceAtLeast(0), format)
			)
		}
		val shouldTranscode = !decision.canDirectPlay &&
			decision.canTranscode &&
			decision.transcodeParams != null
		return if (shouldTranscode) {
			PlaybackStream(
				client.getTranscodeStreamUrl(
					id,
					MediaType.SONG,
					0,
					decision.transcodeParams!!
				),
				isTranscode = true,
				container = decision.transcodeStream?.container,
				bitrateKbps = decision.transcodeStream?.audioBitrate ?: 0
			)
		} else {
			// the requested quality params still make /rest/stream transcode
			PlaybackStream(directUrl, isTranscode = requestedTranscode)
		}
	}

	override fun getCoverArtUrl(id: String, size: String?): String =
		client.getCoverArtUrl(id, size = size, auth = true)

	override suspend fun getCoverArt(id: String, size: String?): ByteArray =
		call { client.getCoverArt(id, size = size) }

	override fun getAvatarUrl(username: String): String =
		client.getAvatarUrl(username, auth = true)

	override fun parseResponseError(contentType: String?, body: String): ServerException? {
		if (contentType != ContentType.Application.Json.contentType) return null

		return try {
			val response = Json.decodeFromString<SubsonicResponse<Any>>(body)
			if (response is SubsonicResponse.Error) {
				response.error.code.toServerException(response.error.message)
			} else {
				null
			}
		} catch (_: Exception) {
			null
		}
	}

	override suspend fun getChatMessages(): List<DomainChatMessage> =
		call { client.getChatMessages() }.map { it.toDomainModel() }

	override suspend fun addChatMessage(message: String) {
		call { client.addChatMessage(message) }
	}

	override suspend fun getShares(): List<DomainShare> =
		call { client.getShares() }.map { it.toDomainModel() }

	override suspend fun createShare(
		ids: List<String>,
		description: String?,
		expiresAt: Instant?,
		downloadable: Boolean
	): DomainShare = call {
		client.createShare(ids, description = description, expiresAt = expiresAt)
	}.toDomainModel()

	override suspend fun deleteShare(id: String) {
		call { client.deleteShare(id) }
	}

	override suspend fun getRadioStations(): List<DomainRadio> =
		call { client.getInternetRadioStations() }.map { it.toDomainModel() }

	override suspend fun createRadioStation(
		name: String,
		streamUrl: String,
		homepageUrl: String?
	) {
		call {
			client.createInternetRadioStation(
				name = name,
				streamUrl = streamUrl,
				homepageUrl = homepageUrl
			)
		}
	}

	override suspend fun updateRadioStation(
		id: String,
		name: String,
		streamUrl: String,
		homepageUrl: String?
	) {
		call {
			client.updateInternetRadioStation(
				id = id,
				name = name,
				streamUrl = streamUrl,
				homepageUrl = homepageUrl
			)
		}
	}

	override suspend fun deleteRadioStation(id: String) {
		call { client.deleteInternetRadioStation(id) }
	}

	private suspend fun <T> call(block: suspend () -> T): T = try {
		block()
	} catch (e: SubsonicException) {
		throw e.toServerException()
	}

	private fun <T> tapeDecodeBytes(
		path: String,
		deserializer: DeserializationStrategy<T>,
		body: ByteArray
	): T? {
		val tape = tape ?: return null

		return try {
			tape.decodeAtPath(deserializer, body, "subsonic-response.$path")
		} catch (_: SerializationException) {
			null
		}
	}

	private inline fun <T> tapeDecode(
		path: String,
		deserializer: DeserializationStrategy<T>,
		request: () -> ByteArray
	): T? {
		if (tape == null) return null
		return tapeDecodeBytes(path, deserializer, request())
	}

	private fun SubsonicException.toServerException(): ServerException =
		code.toServerException(message ?: code.description)

	private fun SubsonicErrorCode.toServerException(message: String): ServerException =
		if (this == SubsonicErrorCode.WRONG_USERNAME_OR_PASSWORD ||
			this == SubsonicErrorCode.INVALID_API_KEY
		) {
			InvalidCredentialsException(message)
		} else {
			ServerException(message)
		}
}
