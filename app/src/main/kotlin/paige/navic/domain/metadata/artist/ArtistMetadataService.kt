/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.domain.metadata.artist

import android.content.Context
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.http.HttpHeaders
import io.ktor.http.isSuccess
import paige.navic.core.common.util.Logger
import paige.navic.core.common.util.network.RateLimitInterceptor
import paige.navic.core.common.util.text.xxHash32
import paige.navic.di.CoilSingleton
import paige.navic.domain.manager.runtime.StorageManager
import paige.navic.domain.manager.session.SessionManager
import paige.navic.domain.manager.session.isLocal
import paige.navic.domain.metadata.artist.domain.ArtistMetadataProvider
import paige.navic.domain.metadata.artist.domain.ArtistMetadataResult
import paige.navic.domain.metadata.artist.lastfm.LastFmHttpLoader
import paige.navic.domain.metadata.artist.lastfm.LastFmPageLoader
import paige.navic.domain.metadata.artist.lastfm.LastFmWebViewLoader
import paige.navic.domain.model.settings.ArtistMetadataHost
import paige.navic.preferences.PreferenceManager
import paige.navic.util.network.CronetSupport
import paige.navic.util.network.buildKtorClient
import paige.navic.util.network.createOkHttpClient

class ArtistMetadataService(
	private val preferenceManager: PreferenceManager,
	private val storageManager: StorageManager,
	private val sessionManager: SessionManager,
	private val coilSingleton: CoilSingleton,
	private val cronetSupport: CronetSupport,
	context: Context
) : ArtistMetadataProvider {
	private val appContext = context.applicationContext
	private val rateLimiter = RateLimitInterceptor(defaultCapacity = 1.0, defaultRefillRate = 1.0)
	private val client: HttpClient =
		buildKtorClient(createOkHttpClient(extraInterceptors = listOf(rateLimiter)))
	private var cachedLastFmHttpLoader: LastFmPageLoader? = null
	private val lastFmFetcher = LastFmMetadataFetcher(
		httpLoader = ::lastFmHttpLoader,
		webViewLoader = LastFmWebViewLoader(appContext)
	)
	private val deezerFetcher = DeezerMetadataFetcher(client)
	private val appleMusicFetcher = AppleMusicMetadataFetcher(client)
	private val musicBrainzFetcher = MusicBrainzMetadataFetcher(client)

	private fun lastFmHttpLoader(): LastFmPageLoader? {
		cachedLastFmHttpLoader?.let { return it }
		val interceptor = cronetSupport.createInterceptor(appContext) ?: return null
		return LastFmHttpLoader(
			buildKtorClient(
				createOkHttpClient(
					enableCronet = true,
					cronetInterceptor = interceptor,
					extraInterceptors = listOf(rateLimiter)
				)
			)
		).also { cachedLastFmHttpLoader = it }
	}

	private companion object {
		const val TAG = "ArtistMetadataService"
		const val USER_AGENT =
			"Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
	}

	override suspend fun fetchMetadata(
		artistId: String?,
		artistName: String,
		musicBrainzId: String?
	): ArtistMetadataResult {
		if (!preferenceManager.artistMetadataEnabled) {
			return ArtistMetadataResult()
		}

		var imageUrl: String? = null
		var bio: String? = null
		var externalUrl: String? = null
		var listeners: Long? = null
		var location: String? = null
		var bornYear: String? = null
		var yearsActive: String? = null
		val genres = mutableListOf<String>()
		val similarArtistNames = mutableListOf<String>()

		val config = preferenceManager.artistMetadataProviders.normalized()
		val enabledProviders = config.providers.filter { it.enabled }

		for ((host) in enabledProviders) {
			if (imageUrl != null && bio != null && externalUrl != null && listeners != null && location != null && genres.isNotEmpty() && similarArtistNames.isNotEmpty()) {
				break
			}

			try {
				val result = when (host) {
					ArtistMetadataHost.Server -> fetchServerMetadata(artistId)
					ArtistMetadataHost.LastFM -> lastFmFetcher.fetch(artistName, musicBrainzId)
					ArtistMetadataHost.Deezer -> deezerFetcher.fetch(artistName, musicBrainzId)
					ArtistMetadataHost.AppleMusic -> appleMusicFetcher.fetch(
						artistName,
						musicBrainzId
					)

					ArtistMetadataHost.MusicBrainz -> musicBrainzFetcher.fetch(
						artistName,
						musicBrainzId
					)
				} ?: continue

				val fetchedUrl = result.imageUrl
				if (imageUrl == null && !fetchedUrl.isNullOrBlank()) {
					imageUrl =
						if (fetchedUrl.startsWith("http://") || fetchedUrl.startsWith("https://")) {
							downloadAndSaveCoverArt(artistName, fetchedUrl) ?: fetchedUrl
						} else {
							fetchedUrl
						}
				}
				if (bio == null && !result.bio.isNullOrBlank()) {
					bio = result.bio
				}
				if (externalUrl == null && !result.externalUrl.isNullOrBlank()) {
					externalUrl = result.externalUrl
				}
				if (listeners == null && result.listeners != null) {
					listeners = result.listeners
				}
				if (location.isNullOrBlank() && !result.location.isNullOrBlank()) {
					location = result.location
				}
				if (bornYear.isNullOrBlank() && !result.bornYear.isNullOrBlank()) {
					bornYear = result.bornYear
				}
				if (yearsActive.isNullOrBlank() && !result.yearsActive.isNullOrBlank()) {
					yearsActive = result.yearsActive
				}
				if (genres.isEmpty() && result.genres.isNotEmpty()) {
					genres.addAll(result.genres)
				}
				if (similarArtistNames.isEmpty() && result.similarArtistNames.isNotEmpty()) {
					similarArtistNames.addAll(result.similarArtistNames)
				}
			} catch (e: Exception) {
				Logger.w(TAG, "Error running provider $host for $artistName", e)
			}
		}

		return ArtistMetadataResult(
			imageUrl = imageUrl,
			bio = bio,
			externalUrl = externalUrl,
			listeners = listeners,
			location = location,
			bornYear = bornYear,
			yearsActive = yearsActive,
			genres = genres,
			similarArtistNames = similarArtistNames
		)
	}

	private suspend fun fetchServerMetadata(artistId: String?): ArtistMetadataResult? {
		if (artistId.isNullOrBlank()) return null
		val server = sessionManager.server
		if (server == null || sessionManager.isLocal()) return null

		return runCatching {
			val artistInfo = server.getArtistInfo(artistId)
			val bio = artistInfo.biography.takeIf { !it.isNullOrBlank() }
			val externalUrl = artistInfo.lastFmUrl.takeIf { !it.isNullOrBlank() }
			val serverImageUrl = artistInfo.largeImageUrl
				?: artistInfo.mediumImageUrl
				?: artistInfo.smallImageUrl
			ArtistMetadataResult(
				imageUrl = serverImageUrl,
				bio = bio,
				externalUrl = externalUrl
			)
		}.getOrNull()
	}

	private suspend fun downloadAndSaveCoverArt(
		artistName: String,
		remoteImageUrl: String
	): String? {
		return try {
			val response = client.get(remoteImageUrl) {
				header(HttpHeaders.UserAgent, USER_AGENT)
			}
			if (!response.status.isSuccess()) return null
			val bytes = response.body<ByteArray>()
			if (bytes.isEmpty()) return null

			val coverId = "ar_${artistName.xxHash32()}"
			val userBucket = preferenceManager.coverArtQuality.value
			val buckets = setOf(userBucket, 4096, 1024, 512)
			var anySaved = false
			for (size in buckets) {
				if (storageManager.saveCoverArt(coverId, bytes, size)) {
					anySaved = true
				}
			}
			if (anySaved) {
				coilSingleton.clearMemoryCache()
				coverId
			} else {
				null
			}
		} catch (e: Exception) {
			Logger.w(TAG, "Failed to download cover art for $artistName from $remoteImageUrl", e)
			null
		}
	}
}
