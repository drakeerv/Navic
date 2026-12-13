/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.domain.server.navidrome.api

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import paige.navic.core.jsontape.TapeJson
import paige.navic.domain.server.InvalidCredentialsException
import paige.navic.domain.server.ServerException
import paige.navic.domain.server.navidrome.api.domain.NavidromeAlbum
import paige.navic.domain.server.navidrome.api.domain.NavidromeArtist
import paige.navic.domain.server.navidrome.api.domain.NavidromeAuthResponse
import paige.navic.domain.server.navidrome.api.domain.NavidromeCredentials
import paige.navic.domain.server.navidrome.api.domain.NavidromeGenre
import paige.navic.domain.server.navidrome.api.domain.NavidromePlaylist
import paige.navic.domain.server.navidrome.api.domain.NavidromeSong
import java.util.concurrent.atomic.AtomicReference
import kotlin.time.Instant

class NavidromeClient(
	baseUrl: String,
	private val client: OkHttpClient,
	sessionToken: String,
	private val onRefreshToken: ((String) -> Unit)? = null,
	private val onUnauthorized: (suspend () -> String?)? = null,
	private val tape: TapeJson? = null
) {
	private val baseUrl = baseUrl.removeSuffix("/")
	private val url = baseUrl.toHttpUrl()
	private val token = AtomicReference(sessionToken)

	suspend fun albumPage(
		start: Int,
		end: Int,
		sort: String = "name",
		order: String = "ASC",
		libraryId: String? = null
	): List<NavidromeAlbum> = decode(
		get(
			"/api/album",
			page(start, end, sort, order) + listOfNotNull(libraryId?.let { "library_id" to it })
		),
		ListSerializer(NavidromeAlbum.serializer())
	)

	suspend fun album(id: String): NavidromeAlbum =
		decode(get("/api/album/$id"), NavidromeAlbum.serializer())

	suspend fun albumSongs(albumId: String): List<NavidromeSong> = decode(
		get("/api/song", listOf("album_id" to albumId) + page(0, 0, "album", "ASC")),
		ListSerializer(NavidromeSong.serializer())
	)

	suspend fun songPage(
		start: Int,
		end: Int,
		sort: String = "album",
		order: String = "ASC",
		libraryId: String? = null
	): List<NavidromeSong> = decode(
		get(
			"/api/song",
			page(start, end, sort, order) + listOfNotNull(libraryId?.let { "library_id" to it })
		),
		ListSerializer(NavidromeSong.serializer())
	)

	suspend fun song(id: String): NavidromeSong =
		decode(get("/api/song/$id"), NavidromeSong.serializer())

	suspend fun artistPage(
		start: Int,
		end: Int,
		sort: String = "name",
		order: String = "ASC"
	): List<NavidromeArtist> = decode(
		get("/api/artist", page(start, end, sort, order)),
		ListSerializer(NavidromeArtist.serializer())
	)

	suspend fun playlists(): List<NavidromePlaylist> =
		decode(get("/api/playlist"), ListSerializer(NavidromePlaylist.serializer()))

	suspend fun playlist(id: String): NavidromePlaylist =
		decode(get("/api/playlist/$id"), NavidromePlaylist.serializer())

	suspend fun playlistTracks(id: String): List<NavidromeSong> =
		decode(get("/api/playlist/$id/tracks"), ListSerializer(NavidromeSong.serializer()))

	suspend fun genres(): List<NavidromeGenre> =
		decode(get("/api/genre"), ListSerializer(NavidromeGenre.serializer()))


	suspend fun getSongFilePath(id: String): String =
		song(id).absolutePath ?: throw ServerException("Navidrome has no path for song $id")

	suspend fun getAlbumSongPaths(albumId: String): Map<String, String> =
		albumSongs(albumId).mapNotNull { song -> song.absolutePath?.let { song.id to it } }.toMap()

	suspend fun getPlaylistInfo(id: String): NavidromePlaylist = playlist(id)

	suspend fun uploadPlaylistCover(id: String, bytes: ByteArray) {
		val body = MultipartBody.Builder()
			.setType(MultipartBody.FORM)
			.addFormDataPart(
				name = "image",
				filename = "cover.jpg",
				body = bytes.toRequestBody("image/jpeg".toMediaType())
			)
			.build()

		send(
			Request.Builder()
				.url("$baseUrl/api/playlist/$id/image")
				.post(body)
				.build()
		)
	}

	suspend fun removePlaylistCover(id: String) {
		send(Request.Builder().url("$baseUrl/api/playlist/$id/image").delete().build())
	}

	suspend fun createShare(
		resourceIds: List<String>,
		description: String? = null,
		downloadable: Boolean = false,
		expiresAt: Instant? = null
	): String {
		val payload = buildString {
			append("{\"resourceIds\":")
			append(Json.encodeToString(String.serializer(), resourceIds.joinToString(",")))
			append(",\"description\":")
			append(
				description?.let { Json.encodeToString(String.serializer(), it) } ?: "null"
			)
			append(",\"downloadable\":")
			append(downloadable)
			append(",\"expiresAt\":")
			append(expiresAt?.let { Json.encodeToString(String.serializer(), it.toString()) }
				?: "null")
			append('}')
		}

		val body = send(
			Request.Builder()
				.url("$baseUrl/api/share")
				.post(payload.toRequestBody("application/json".toMediaType()))
				.build()
		)

		val response = runCatching {
			json.decodeFromString<NavidromeShareResponse>(body.decodeToString())
		}.getOrElse { throw ServerException("Unexpected Navidrome share response") }

		return response.id
	}

	private fun page(start: Int, end: Int, sort: String, order: String) =
		listOf(
			"_start" to start.toString(),
			"_end" to end.toString(),
			"_sort" to sort,
			"_order" to order
		)

	private suspend fun get(
		path: String,
		params: List<Pair<String, String>> = emptyList()
	): ByteArray {
		val builder = url.newBuilder()
		path.split('/').filter(String::isNotEmpty).forEach(builder::addPathSegment)
		params.forEach { [key, value] -> builder.addQueryParameter(key, value) }

		return send(Request.Builder().url(builder.build()).get().build())
	}

	private suspend fun send(request: Request): ByteArray = withContext(Dispatchers.IO) {
		var response = call(request.withToken())
		if (response.code == UNAUTHORIZED) {
			val fresh = onUnauthorized?.invoke()
			if (fresh != null) {
				token.set(fresh)
				response.close()
				response = call(request.withToken())
			}
		}

		response.use {
			it.header(HEADER)?.removePrefix(BEARER)?.let { updated ->
				token.set(updated)
				onRefreshToken?.invoke(updated)
			}

			val body = it.body.bytes()
			if (!it.isSuccessful) {
				throw ServerException(
					"Navidrome ${request.method} ${request.url.encodedPath} failed (${it.code})"
				)
			}
			body
		}
	}

	private fun call(request: Request) = client.newCall(request).execute()

	private fun Request.withToken(): Request = newBuilder()
		.header(HEADER, "$BEARER${token.get()}")
		.build()

	private fun <T> decode(bytes: ByteArray, deserializer: DeserializationStrategy<T>): T {
		tape?.let { tape ->
			runCatching { tape.decodeFromBytes(deserializer, bytes) }.onSuccess { return it }
		}
		return json.decodeFromString(deserializer, bytes.decodeToString())
	}

	companion object {
		private val json = Json { ignoreUnknownKeys = true }
		private const val HEADER = "x-nd-authorization"
		private const val BEARER = "Bearer "
		private const val UNAUTHORIZED = 401

		suspend fun login(
			client: OkHttpClient,
			baseUrl: String,
			username: String,
			password: String
		): NavidromeAuthResponse = withContext(Dispatchers.IO) {
			val body = json.encodeToString(
				NavidromeCredentials.serializer(),
				NavidromeCredentials(username = username, password = password)
			)

			val response = client.newCall(
				Request.Builder()
					.url("${baseUrl.removeSuffix("/")}/auth/login")
					.post(body.toRequestBody("application/json".toMediaType()))
					.build()
			).execute()

			response.use {
				val bytes = it.body.bytes()
				if (!it.isSuccessful) {
					throw InvalidCredentialsException(
						"Failed to log in to Navidrome (${it.code})"
					)
				}
				json.decodeFromString(bytes.decodeToString())
			}
		}
	}
}

@Serializable
private data class NavidromeShareResponse(val id: String)

