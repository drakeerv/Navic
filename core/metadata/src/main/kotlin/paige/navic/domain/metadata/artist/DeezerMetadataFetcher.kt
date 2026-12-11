/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.domain.metadata.artist

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import paige.navic.core.common.util.Logger
import paige.navic.domain.metadata.artist.domain.ArtistMetadataFetcher
import paige.navic.domain.metadata.artist.domain.ArtistMetadataResult

class DeezerMetadataFetcher(
	private val client: HttpClient
) : ArtistMetadataFetcher {
	private val json = Json { ignoreUnknownKeys = true }

	private companion object {
		const val TAG = "DeezerMetadataFetcher"
	}

	override suspend fun fetch(artistName: String, musicBrainzId: String?): ArtistMetadataResult? {
		return try {
			val response = client.get("https://api.deezer.com/search/artist") {
				parameter("q", artistName)
			}

			if (!response.status.isSuccess()) return null
			val bodyText = response.bodyAsText()
			val root = json.parseToJsonElement(bodyText).jsonObject
			val dataArray = root["data"]?.jsonArray ?: return null
			if (dataArray.isEmpty()) return null

			val normalizedQuery = normalizeName(artistName)
			val artistObjects = dataArray.mapNotNull { it.jsonObject }

			val matchingArtist = artistObjects.firstOrNull { artistObj ->
				val name = artistObj["name"]?.jsonPrimitive?.contentOrNull
				name != null && normalizeName(name) == normalizedQuery
			} ?: artistObjects.first()

			val rawImageUrl = matchingArtist["picture_xl"]?.jsonPrimitive?.contentOrNull
				?: matchingArtist["picture_big"]?.jsonPrimitive?.contentOrNull
				?: matchingArtist["picture_medium"]?.jsonPrimitive?.contentOrNull

			var imageUrl = if (!isPlaceholderImage(rawImageUrl)) rawImageUrl else null

			if (imageUrl == null) {
				for (altArtist in artistObjects) {
					val altUrl = altArtist["picture_xl"]?.jsonPrimitive?.contentOrNull
						?: altArtist["picture_big"]?.jsonPrimitive?.contentOrNull
						?: altArtist["picture_medium"]?.jsonPrimitive?.contentOrNull
					if (!isPlaceholderImage(altUrl)) {
						imageUrl = altUrl
						break
					}
				}
			}

			val deezerId = matchingArtist["id"]?.jsonPrimitive?.contentOrNull
			val externalUrl = matchingArtist["link"]?.jsonPrimitive?.contentOrNull
			val listeners = matchingArtist["nb_fan"]?.jsonPrimitive?.contentOrNull?.toLongOrNull()
			val similarArtistNames = if (deezerId != null) {
				fetchRelatedArtists(deezerId, artistName)
			} else {
				emptyList()
			}

			if (imageUrl.isNullOrBlank() && similarArtistNames.isEmpty() && listeners == null) return null

			ArtistMetadataResult(
				imageUrl = imageUrl,
				bio = null,
				externalUrl = externalUrl,
				listeners = listeners,
				similarArtistNames = similarArtistNames
			)
		} catch (e: Exception) {
			Logger.w(TAG, "Failed to fetch Deezer artist metadata for $artistName", e)
			null
		}
	}

	private fun isPlaceholderImage(url: String?): Boolean {
		return url.isNullOrBlank() || url.contains("artist//", ignoreCase = true) ||
			url.contains("user//", ignoreCase = true) ||
			url.contains("default", ignoreCase = true) ||
			url.contains("00000000000000000000000000000000") ||
			url.contains("no_cover", ignoreCase = true)
	}

	private fun normalizeName(name: String): String {
		return name.lowercase().replace(Regex("""[^\p{L}\p{N}]"""), "")
	}

	private suspend fun fetchRelatedArtists(
		deezerArtistId: String,
		currentArtistName: String
	): List<String> {
		return try {
			val response = client.get("https://api.deezer.com/artist/$deezerArtistId/related")
			if (!response.status.isSuccess()) return emptyList()

			val root = json.parseToJsonElement(response.bodyAsText()).jsonObject
			val dataArray = root["data"]?.jsonArray ?: return emptyList()

			dataArray.mapNotNull { element ->
				val name = element.jsonObject["name"]?.jsonPrimitive?.contentOrNull?.trim()
				if (!name.isNullOrBlank() && !name.equals(currentArtistName, ignoreCase = true)) {
					name
				} else {
					null
				}
			}
		} catch (e: Exception) {
			Logger.w(TAG, "Failed to fetch Deezer related artists for $deezerArtistId", e)
			emptyList()
		}
	}
}
