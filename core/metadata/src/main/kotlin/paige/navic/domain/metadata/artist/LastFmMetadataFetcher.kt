/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.domain.metadata.artist

import paige.navic.core.common.util.Logger
import paige.navic.core.common.util.TTLLruCache
import paige.navic.domain.metadata.artist.domain.ArtistMetadataFetcher
import paige.navic.domain.metadata.artist.domain.ArtistMetadataResult
import paige.navic.domain.metadata.artist.lastfm.LastFmHtmlParser
import paige.navic.domain.metadata.artist.lastfm.LastFmPageLoader
import java.net.URLEncoder

class LastFmMetadataFetcher(
	private val httpLoader: () -> LastFmPageLoader?,
	private val webViewLoader: LastFmPageLoader
) : ArtistMetadataFetcher {
	private val cache = TTLLruCache<String, ArtistMetadataResult>(
		maxSize = 200,
		defaultTtlMillis = 24 * 60 * 60 * 1000L
	)

	private companion object {
		const val TAG = "LastFmMetadataFetcher"
		const val BASE_URL = "https://www.last.fm/music"
	}

	override suspend fun fetch(artistName: String, musicBrainzId: String?): ArtistMetadataResult? {
		val cacheKey = "${artistName.lowercase()}:${musicBrainzId.orEmpty()}"
		cache.get(cacheKey)?.let { return it }

		return try {
			val result = scrapeLastFm(artistName, musicBrainzId)
			if (result != null) {
				cache.put(cacheKey, result)
			}
			result
		} catch (e: Exception) {
			Logger.w(TAG, "Failed to fetch Last.fm artist metadata for $artistName", e)
			null
		}
	}

	private suspend fun scrapeLastFm(
		artistName: String,
		musicBrainzId: String?
	): ArtistMetadataResult? {
		val encodedName = encodeArtistName(artistName)
		val pagePath = if (!musicBrainzId.isNullOrBlank()) "mbid/$musicBrainzId" else encodedName
		val mainUrl = "$BASE_URL/$pagePath"

		val mainHtml = load(mainUrl) ?: return null
		val page = LastFmHtmlParser.parseArtistPage(mainHtml, mainUrl) ?: return null
		val artistUrl = page.artistUrl ?: "$BASE_URL/$encodedName"

		val wikiUrl = "${artistUrl.trimEnd('/')}/+wiki"
		val bio = load(wikiUrl)
			?.let { LastFmHtmlParser.parseWiki(it, wikiUrl) }
			?: page.bio

		val imageUrl = page.imageUrl ?: run {
			val galleryUrl = "${artistUrl.trimEnd('/')}/+images"
			load(galleryUrl)
				?.let { LastFmHtmlParser.parseGalleryImage(it, galleryUrl) }
		}

		val similarArtists = page.similarArtists
			.filter { !it.equals(artistName, ignoreCase = true) }
			.distinct()

		if (imageUrl == null && bio == null && similarArtists.isEmpty() && page.listeners == null && page.genres.isEmpty()) return null

		return ArtistMetadataResult(
			imageUrl = imageUrl,
			bio = bio,
			externalUrl = artistUrl,
			listeners = page.listeners,
			location = page.location,
			bornYear = page.bornYear,
			yearsActive = page.yearsActive,
			genres = page.genres,
			similarArtistNames = similarArtists
		)
	}

	private suspend fun load(url: String): String? =
		httpLoader()?.load(url) ?: webViewLoader.load(url)

	private fun encodeArtistName(artistName: String): String {
		return URLEncoder.encode(artistName, "UTF-8").replace("+", "%20")
	}
}
