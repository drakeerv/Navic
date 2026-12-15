/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.playback.crossfade

import kotlinx.serialization.Serializable
import kotlin.math.pow

const val CROSSFADE_ANALYZER_VERSION = 1

@Serializable
data class TrackAnalysis(
	val durationMs: Long,
	val beatsMs: List<Long> = emptyList(),
	val downbeatsMs: List<Long> = emptyList(),
	val loudnessCurve: List<Float> = emptyList(),
	val loudnessStepMs: Long = 100L,
	val fadeInStartMs: Long? = null,
	val fadeInEndMs: Long? = null,
	val fadeOutStartMs: Long? = null,
	val fadeOutEndMs: Long? = null,
	val analyzerVersion: Int = CROSSFADE_ANALYZER_VERSION
) {
	val hasFadeIn: Boolean
		get() {
			val start = fadeInStartMs ?: return false
			val end = fadeInEndMs ?: return false
			return end in (start + 1)..durationMs
		}

	val hasFadeOut: Boolean
		get() {
			val start = fadeOutStartMs ?: return false
			val end = fadeOutEndMs ?: return false
			return end in (start + 1)..durationMs && start >= 0
		}
}

data class CrossfadeRecipe(
	val overlapUs: Long,
	val outgoingFadeStartUs: Long,
	val outgoingFadeDurationUs: Long,
	val incomingFadeStartUs: Long,
	val incomingFadeDurationUs: Long,
	val isFallback: Boolean
)

object CrossfadeCurves {
	fun fadeIn(progress: Float): Float {
		val p = progress.coerceIn(0f, 1f)
		return (kotlin.math.ln(1.0 + p) / kotlin.math.ln(2.0)).toFloat()
	}

	fun fadeOut(progress: Float): Float {
		val p = progress.coerceIn(0f, 1f)
		return ((10.0.pow(1.0 - p) - 1.0) / 9.0).toFloat()
	}
}
