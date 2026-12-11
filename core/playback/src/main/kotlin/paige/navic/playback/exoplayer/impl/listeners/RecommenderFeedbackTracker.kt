/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.playback.exoplayer.impl.listeners

import android.os.SystemClock
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import paige.navic.core.common.util.Logger
import paige.navic.database.dao.SongDao
import paige.navic.domain.recommendation.RecommenderFeedbackStore
import paige.navic.domain.recommendation.artistKey
import paige.navic.domain.recommendation.extractGenres
import paige.navic.playback.PlaybackSignals

sealed interface Verdict {
	data class Listen(val completed: Boolean) : Verdict
	data object Skip : Verdict
	data object Ignore : Verdict
}

internal fun classify(reason: Int, playedMs: Long, durationMs: Long): Verdict {
	if (durationMs <= 0L) return Verdict.Ignore
	return when (reason) {
		Player.MEDIA_ITEM_TRANSITION_REASON_AUTO,
		Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT ->
			if (playedMs >= durationMs / 2) Verdict.Listen(completed = true) else Verdict.Ignore

		Player.MEDIA_ITEM_TRANSITION_REASON_SEEK -> when {
			playedMs < 2_000L -> Verdict.Ignore
			playedMs < minOf(30_000L, durationMs / 4) -> Verdict.Skip
			playedMs >= minOf(60_000L, (durationMs * 3) / 4) -> Verdict.Listen(completed = false)
			else -> Verdict.Ignore
		}

		else -> Verdict.Ignore
	}
}

class RecommenderFeedbackTracker(
	private val player: Player,
	private val songDao: SongDao,
	private val feedbackStore: RecommenderFeedbackStore,
	private val signals: PlaybackSignals,
	private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
) : Player.Listener {

	private var currentMediaId: String? = null
	private var accumulatedPlayTimeMs: Long = 0L
	private var lastIsPlayingChangeTime: Long = 0L
	private var isCurrentlyPlaying: Boolean = false

	init {
		currentMediaId = player.currentMediaItem?.mediaId
		isCurrentlyPlaying = player.isPlaying
		lastIsPlayingChangeTime = SystemClock.elapsedRealtime()
		player.addListener(this)
	}

	fun release() {
		player.removeListener(this)
		scope.cancel()
	}

	override fun onIsPlayingChanged(isPlaying: Boolean) {
		val now = SystemClock.elapsedRealtime()
		if (isCurrentlyPlaying) {
			val speed = player.playbackParameters.speed.coerceAtLeast(0.1f)
			val elapsed = (now - lastIsPlayingChangeTime).coerceAtLeast(0L)
			accumulatedPlayTimeMs += (elapsed * speed).toLong()
		}
		isCurrentlyPlaying = isPlaying
		lastIsPlayingChangeTime = now
	}

	private fun flushPlayTime(): Long {
		val now = SystemClock.elapsedRealtime()
		if (isCurrentlyPlaying) {
			val speed = player.playbackParameters.speed.coerceAtLeast(0.1f)
			val elapsed = (now - lastIsPlayingChangeTime).coerceAtLeast(0L)
			accumulatedPlayTimeMs += (elapsed * speed).toLong()
			lastIsPlayingChangeTime = now
		}
		val result = accumulatedPlayTimeMs
		accumulatedPlayTimeMs = 0L
		return result
	}

	override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
		val leavingId = currentMediaId
		val playedMs = flushPlayTime()
		currentMediaId = mediaItem?.mediaId

		if (player.isPlaying) {
			isCurrentlyPlaying = true
			lastIsPlayingChangeTime = SystemClock.elapsedRealtime()
		} else {
			isCurrentlyPlaying = false
		}

		if (signals.consumeManualNavigation() && reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK) {
			return
		}

		if (leavingId.isNullOrEmpty() || leavingId.startsWith("radio_")) return

		scope.launch {
			try {
				val song = songDao.getSongById(leavingId) ?: return@launch
				val durationMs = song.duration.inWholeMilliseconds
				val isAutoFilled = signals.isAutoFilled(leavingId)

				when (val verdict = classify(reason, playedMs, durationMs)) {
					is Verdict.Skip -> {
						val artist = artistKey(song)
						val genres = extractGenres(song.genre, song.genres)

						feedbackStore.recordSkip(
							songId = leavingId,
							artistKey = artist,
							genres = genres,
							isAutoFilled = isAutoFilled
						)
					}

					is Verdict.Listen -> {
						val artist = artistKey(song)
						val genres = extractGenres(song.genre, song.genres)

						feedbackStore.recordListen(
							artistKey = artist,
							genres = genres,
							completed = verdict.completed,
							isAutoFilled = isAutoFilled
						)
					}

					is Verdict.Ignore -> {
						// Do nothing
					}
				}
			} catch (e: CancellationException) {
				throw e
			} catch (e: Exception) {
				Logger.e("RecommenderFeedbackTracker", "Error processing feedback: ${e.message}")
			}
		}
	}
}
