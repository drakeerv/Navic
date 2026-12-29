/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.playback

import kotlin.time.TimeSource

data class PlaybackPositionAnchor(
	val positionMs: Long,
	val takenAt: TimeSource.Monotonic.ValueTimeMark,
	val isPlaying: Boolean,
	val speed: Float,
	val mediaId: String?
)
