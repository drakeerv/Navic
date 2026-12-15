/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.playback.crossfade

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import paige.navic.core.common.util.Logger
import paige.navic.domain.model.settings.CrossfadeMode
import paige.navic.preferences.PreferenceManager
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * owns local analysis and cached crossfade plans for automatic mode
 */
@OptIn(UnstableApi::class)
class CrossfadeAnalysisManager(
	context: Context,
	private val preferenceManager: PreferenceManager,
	private val dataSourceFactory: androidx.media3.datasource.DataSource.Factory
) {
	private companion object {
		const val TAG = "CrossfadeAnalysis"
	}

	private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
	private val memory = ConcurrentHashMap<String, TrackAnalysis>()
	private val inFlight = ConcurrentHashMap.newKeySet<String>()
	private val json = Json {
		ignoreUnknownKeys = true
		encodeDefaults = true
	}
	private val cacheDirectory = File(context.noBackupFilesDir, "crossfade_analysis").apply {
		mkdirs()
	}

	fun prefetch(mediaItem: MediaItem?) {
		if (mediaItem == null) return
		if (preferenceManager.crossfadeMode != CrossfadeMode.Automatic) return
		val mediaId = mediaItem.mediaId
		if (mediaId.isBlank() || mediaId.startsWith("radio_")) return
		val durationMs = mediaItem.mediaMetadata.durationMs
		if (durationMs == null || durationMs <= 0L) return
		val key = analysisKey(mediaId, durationMs)
		if (memory.containsKey(key) || !inFlight.add(key)) return

		scope.launch {
			try {
				val cached = readCache(key)
				if (cached != null) {
					memory[key] = cached
					return@launch
				}
				val uri = mediaItem.localConfiguration?.uri ?: return@launch
				val analysis = CrossfadePcmDecoder.analyze(
					dataSourceFactory = dataSourceFactory,
					uri = uri,
					mediaId = mediaId,
					durationMs = durationMs
				) ?: return@launch
				memory[key] = analysis
				writeCache(key, analysis)
			} catch (throwable: Throwable) {
				Logger.w(TAG, "failed to analyse ${mediaItem.mediaId}", throwable)
			} finally {
				inFlight.remove(key)
			}
		}
	}

	fun getPlan(
		fromMediaItem: MediaItem,
		toMediaItem: MediaItem,
		fallbackDurationUs: Long
	): ExoPlayer.CrossfadePlan? {
		if (preferenceManager.crossfadeMode != CrossfadeMode.Automatic) return null
		val fromDuration = fromMediaItem.mediaMetadata.durationMs ?: return null
		val toDuration = toMediaItem.mediaMetadata.durationMs ?: return null
		if (fromDuration <= 0L || toDuration <= 0L) return null

		val from = memory[analysisKey(fromMediaItem.mediaId, fromDuration)] ?: return null
		val to = memory[analysisKey(toMediaItem.mediaId, toDuration)] ?: return null

		val recipe = CrossfadeComposer.compose(from, to, fallbackDurationUs)
		if (recipe.overlapUs <= 0L) return ExoPlayer.CrossfadePlan.OFF
		return ExoPlayer.CrossfadePlan(
			recipe.overlapUs,
			recipe.outgoingFadeStartUs,
			recipe.outgoingFadeDurationUs,
			recipe.incomingFadeStartUs,
			recipe.incomingFadeDurationUs
		)
	}

	fun close() {
		scope.cancel()
	}

	private fun analysisKey(mediaId: String, durationMs: Long): String {
		return "$mediaId:$durationMs"
	}

	private fun cacheFile(key: String): File {
		val digest = MessageDigest.getInstance("SHA-256").digest(key.toByteArray())
		val name = digest.joinToString("") { "%02x".format(it) }
		return File(cacheDirectory, "$name.json")
	}

	private fun readCache(key: String): TrackAnalysis? {
		val file = cacheFile(key)
		if (!file.exists()) return null
		return runCatching {
			json.decodeFromString<TrackAnalysis>(file.readText())
		}.takeIf { it.isSuccess }?.getOrNull()?.takeIf {
			it.analyzerVersion == CROSSFADE_ANALYZER_VERSION
		}
	}

	private fun writeCache(key: String, analysis: TrackAnalysis) {
		runCatching {
			val file = cacheFile(key)
			val temporary = File(file.parentFile, "${file.name}.tmp")
			temporary.writeText(json.encodeToString(analysis))
			if (!temporary.renameTo(file)) {
				file.writeText(json.encodeToString(analysis))
				temporary.delete()
			}
		}.onFailure {
			Logger.w(TAG, "failed to cache crossfade analysis $key", it)
		}
	}
}
