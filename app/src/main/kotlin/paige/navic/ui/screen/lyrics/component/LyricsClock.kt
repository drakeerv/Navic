/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.ui.screen.lyrics.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.flow.first
import paige.navic.playback.PlaybackPositionAnchor
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToLong

@Composable
fun rememberLyricClock(
	anchorState: State<PlaybackPositionAnchor?>,
	fallbackPositionMs: () -> Long,
	lyricsOffsetMs: Int,
): State<Long> {
	val currentOffset by rememberUpdatedState(lyricsOffsetMs)
	val currentFallback by rememberUpdatedState(fallbackPositionMs)

	val clockState = remember { mutableLongStateOf(fallbackPositionMs() + lyricsOffsetMs) }

	LaunchedEffect(Unit) {
		var lastAnchor: PlaybackPositionAnchor? = null
		var lastRaw = 0.0
		var correction = 0.0
		var lastFrameNanos = 0L

		while (true) {
			val anchor = anchorState.value

			if (anchor !== lastAnchor) {
				if ((lastAnchor == null) || (anchor?.mediaId != lastAnchor.mediaId)) {
					correction = 0.0
				} else if (anchor != null) {
					val elapsedMs = anchor.takenAt.elapsedNow().inWholeNanoseconds / 1_000_000.0
					val predicted = anchor.positionMs + (if (anchor.isPlaying) elapsedMs * anchor.speed else 0.0)
					correction = lastRaw - predicted
					if (abs(correction) > 500.0) {
						correction = 0.0
					}
				}
				lastAnchor = anchor
			}

			if ((anchor != null) && (!anchor.isPlaying) && (abs(correction) < 0.01)) {
				val raw = anchor.positionMs.toDouble() + correction
				lastRaw = raw
				clockState.longValue = (raw + currentOffset).roundToLong()
				lastFrameNanos = 0L
				snapshotFlow { anchorState.value }.first { it !== anchor }
				continue
			}

			withFrameNanos { frameNanos ->
				val dtMs = if (lastFrameNanos == 0L) 0.0 else (frameNanos - lastFrameNanos) / 1_000_000.0
				lastFrameNanos = frameNanos

				if (dtMs > 0.0) {
					correction *= exp(-dtMs / 80.0)
				}
				if (abs(correction) < 0.001) {
					correction = 0.0
				}

				val raw = if (anchor != null) {
					val elapsedMs = anchor.takenAt.elapsedNow().inWholeNanoseconds / 1_000_000.0
					anchor.positionMs + (if (anchor.isPlaying) elapsedMs * anchor.speed else 0.0) + correction
				} else {
					currentFallback().toDouble()
				}

				lastRaw = raw
				clockState.longValue = (raw + currentOffset).roundToLong()
			}
		}
	}

	return clockState
}
