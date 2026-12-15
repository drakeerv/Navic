/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.domain.download

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.milliseconds
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import paige.navic.core.common.util.Logger
import paige.navic.database.dao.AlbumDao
import paige.navic.database.dao.DownloadDao
import paige.navic.database.dao.LyricDao
import paige.navic.database.dao.SongDao
import paige.navic.database.entity.DownloadEntity
import paige.navic.database.entity.DownloadStatus
import paige.navic.database.entity.LyricEntity
import paige.navic.database.mapper.toDomainModel
import paige.navic.database.mapper.toEntity
import paige.navic.domain.manager.runtime.StorageManager
import paige.navic.domain.manager.session.SessionManager
import paige.navic.domain.media.CoverArtCache
import paige.navic.domain.model.DomainSong
import paige.navic.domain.repository.LyricsRepository
import paige.navic.domain.server.ServerException
import paige.navic.domain.server.navidrome.NavidromeMusicServer
import paige.navic.domain.server.subsonic.SubsonicMusicServer
import paige.navic.preferences.PreferenceManager
import java.io.IOException
import java.io.InputStream

class DownloadCancelledException : Exception("Download was cancelled")

class DownloadProcessor(
	private val downloadDao: DownloadDao,
	private val albumDao: AlbumDao,
	private val songDao: SongDao,
	private val storageManager: StorageManager,
	private val coverArtCache: CoverArtCache,
	private val lyricsRepository: LyricsRepository,
	private val lyricDao: LyricDao,
	private val sessionManager: SessionManager,
	private val preferenceManager: PreferenceManager,
	private val downloadProgress: DownloadProgress,
	private val okHttpClient: OkHttpClient
) {
	private companion object {
		const val MAX_ERROR_BODY = 1L shl 20
		const val UNKNOWN_LENGTH_STEP = 1L * 1024 * 1024
	}

	suspend fun download(songId: String, onProgress: (suspend (Float) -> Unit)? = null) {
		requireQueued(songId)

		try {
			val song = resolveSong(songId)
			val seenCovers = mutableSetOf<String>()

			downloadProgress.begin(song.id, song.downloadLabel())
			cacheCoverArt(song.coverArtId, seenCovers)
			cacheAlbumCoverArt(song.albumId, seenCovers)
			downloadAudioFile(song, onProgress)
			cacheLyrics(song.id)
		} finally {
			downloadProgress.clear(songId)
		}
	}

	private suspend fun resolveSong(songId: String): DomainSong {
		songDao.getSongById(songId)?.let { return it.toDomainModel() }

		val remote = sessionManager.server?.getSong(songId)
			?: throw ServerException("This operation requires a remote music server")
		songDao.insertSong(remote.toEntity())
		return remote
	}

	private fun DomainSong.downloadLabel(): String =
		artistName?.takeIf { it.isNotBlank() }?.let { "$it - $title" } ?: title

	private suspend fun requireQueued(songId: String) {
		currentCoroutineContext().ensureActive()

		if (downloadDao.getDownloadById(songId)?.status != DownloadStatus.DOWNLOADING) {
			throw DownloadCancelledException()
		}
	}

	private suspend fun cacheCoverArt(coverId: String?, seen: MutableSet<String>) {
		if (coverId == null || !seen.add(coverId)) return

		Logger.i("DownloadProcessor", "saving cover art for $coverId")
		if (coverArtCache.ensure(coverId, preferenceManager.coverArtQuality.value) == null) {
			Logger.w("DownloadProcessor", "could not save cover art for $coverId")
		} else {
			Logger.i("DownloadProcessor", "saved cover art for $coverId")
		}
	}

	private suspend fun cacheAlbumCoverArt(albumId: String?, seen: MutableSet<String>) {
		if (albumId == null) return

		try {
			val albumCoverId = albumDao.getAlbumEntityById(albumId)?.coverArtId

			if (albumCoverId != null) {
				Logger.i(
					"DownloadProcessor",
					"Found album cover $albumCoverId for album $albumId"
				)
				cacheCoverArt(albumCoverId, seen)
			}
		} catch (e: Exception) {
			if (e is CancellationException) throw e
			Logger.e(
				"DownloadProcessor",
				"Failed to cache album cover art for album $albumId",
				e
			)
		}
	}

	private suspend fun cacheLyrics(songId: String) {
		Logger.i("DownloadProcessor", "caching lyrics for $songId")
		try {
			withTimeoutOrNull(2500.milliseconds) {
				val lyricsResult = lyricsRepository.fetchLyrics(songId)
				val rawContent = lyricsResult?.rawContent
				if (rawContent != null) {
					lyricDao.insertLyrics(
						LyricEntity(
							songId = songId,
							rawContent = rawContent,
							providerName = lyricsResult.providerName
						)
					)
					Logger.i("DownloadProcessor", "cached lyrics for $songId")
				}
			}
		} catch (e: Exception) {
			if (e is CancellationException) throw e
			Logger.e("DownloadProcessor", "Failed to cache lyrics for $songId", e)
		}
	}

	private suspend fun downloadAudioFile(
		song: DomainSong,
		onProgress: (suspend (Float) -> Unit)?
	) {
		val bitrate = if (preferenceManager.isAdvancedDownloadTranscodingActive) {
			preferenceManager.customDownloadMaxBitrate
		} else {
			preferenceManager.downloadQuality.bitrate
		}
		val container = if (preferenceManager.isAdvancedDownloadTranscodingActive) {
			preferenceManager.customDownloadFormat
		} else {
			preferenceManager.downloadQuality.container
		}

		val extension = container?.takeIf { it.isNotBlank() } ?: song.fileExtension ?: "bin"
		val finalPath = storageManager.getDownloadPath(
			song.id,
			song.albumId ?: song.id,
			extension
		)
		val tempPath = storageManager.getTempDownloadPath(finalPath)

		storageManager.deleteTempFile(finalPath)

		val stream = sessionManager.provider.getPlaybackStream(
			id = song.id,
			bitrateKbps = bitrate,
			format = container?.takeIf { it.isNotBlank() },
			skipTranscodeDecisions = true
		)
		// server side transcodes don't send a length, ask for an estimate up front
		val estimatedTotal = if (stream.isTranscode) estimateTranscodeLength(stream.url) else null
		estimatedTotal?.let {
			downloadProgress.update(song.id, 0, it, estimated = true)
		}

		try {
			var mimeType = song.mimeType

			withContext(Dispatchers.IO) {
				val call = okHttpClient.newCall(
					Request.Builder()
						.url(stream.url)
						.get()
						.build()
				)
				val cancelHandle = currentCoroutineContext().job.invokeOnCompletion { cause ->
					if (cause != null) call.cancel()
				}

				try {
					call.execute().use { response ->
						if (!response.isSuccessful) {
							throw IOException("server returned HTTP ${response.code} for ${song.id}")
						}

						val body = response.body
						val mediaType = body.contentType()

						if (mediaType?.type == "application" && mediaType.subtype == "json") {
							val text = response.peekBody(MAX_ERROR_BODY).string()
							sessionManager.server
								?.parseResponseError("${mediaType.type}/${mediaType.subtype}", text)
								?.let { throw it }
							throw IOException("server returned json for ${song.id}")
						}

						mimeType = response.header("Content-Type") ?: mimeType
						val total = estimatedTotal ?: body.contentLength().takeIf { it > 0 }
						val estimated = stream.isTranscode && estimatedTotal != null

						Logger.i("DownloadProcessor", "writing download for ${song.id}")
						saveStreamed(
							song = song,
							tempPath = tempPath,
							input = body.byteStream(),
							total = total,
							estimated = estimated,
							onProgress = onProgress
						)
					}
				} finally {
					cancelHandle.dispose()
				}
			}

			requireQueued(song.id)

			if (!storageManager.commitFile(tempPath, finalPath)) {
				throw IllegalStateException("Could not move download into place for ${song.id}")
			}

			Logger.i("DownloadProcessor", "wrote download for ${song.id}")

			downloadDao.insertDownload(
				DownloadEntity(
					song.id,
					DownloadStatus.DOWNLOADED,
					1f,
					finalPath,
					storageManager.getFileSize(finalPath),
					!stream.isTranscode,
					mimeType
				)
			)
		} catch (e: Exception) {
			storageManager.deleteTempFile(finalPath)
			currentCoroutineContext().ensureActive()
			throw e
		}
	}

	private suspend fun saveStreamed(
		song: DomainSong,
		tempPath: String,
		input: InputStream,
		total: Long?,
		estimated: Boolean,
		onProgress: (suspend (Float) -> Unit)?
	): Long {
		var lastPercent = -1
		var lastCheck = 0L

		val written = storageManager.saveFile(tempPath, input, total) { bytes ->
			val percent = total?.let {
				((bytes * 100) / it).toInt().coerceIn(0, 100)
			}
			val due = percent?.let { it != lastPercent }
				?: (bytes - lastCheck >= UNKNOWN_LENGTH_STEP)

			if (due) {
				lastPercent = percent ?: lastPercent
				lastCheck = bytes
				requireQueued(song.id)
				downloadProgress.update(song.id, bytes, total, estimated)

				if (percent != null) {
					onProgress?.invoke(percent / 100f)
				}
			}
		}

		downloadProgress.update(song.id, written, written, estimated = false)
		return written
	}

	private suspend fun estimateTranscodeLength(url: String): Long? {
		val provider = sessionManager.server
		val supportsEstimate = provider is SubsonicMusicServer || provider is NavidromeMusicServer
		if (!supportsEstimate) return null

		val headUrl = url.toHttpUrlOrNull()
			?.newBuilder()
			?.addQueryParameter("estimateContentLength", "true")
			?.build()
			?.toString()
			?: return null

		val estimate = withContext(Dispatchers.IO) {
			val call = okHttpClient.newCall(Request.Builder().url(headUrl).head().build())
			val cancelHandle = currentCoroutineContext().job.invokeOnCompletion { cause ->
				if (cause != null) call.cancel()
			}

			try {
				call.execute().use { response ->
					if (!response.isSuccessful) return@use null
					response.header("Content-Length")?.toLongOrNull()?.takeIf { it > 0 }
				}
			} catch (e: CancellationException) {
				throw e
			} catch (e: Exception) {
				Logger.w("DownloadProcessor", "could not estimate transcode size for $url", e)
				null
			} finally {
				cancelHandle.dispose()
			}
		}

		currentCoroutineContext().ensureActive()
		return estimate
	}
}
