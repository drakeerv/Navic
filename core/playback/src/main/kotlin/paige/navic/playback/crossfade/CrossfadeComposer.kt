/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.playback.crossfade

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

object CrossfadeComposer {
	private const val ALIGN_WINDOW_MS = 2_000L
	private const val CROSSING_SIGMA_MS = 2_000.0
	private const val MAX_ALIGN_DELTA_MS = 500L
	private const val MIN_GAP_SCORE_MS = 0.01
	private const val MIN_SCORE = 0.01
	private const val DISTANCE_WEIGHT = 0.2
	private const val GAP_WEIGHT = 0.2
	private const val BEAT_WEIGHT = 0.6f
	private const val DOWNBEAT_WEIGHT = 1.0f

	fun compose(
		lead: TrackAnalysis,
		follow: TrackAnalysis,
		fallbackDurationUs: Long
	): CrossfadeRecipe {
		val fallback = fallback(lead.durationMs, follow.durationMs, fallbackDurationUs)
		if (!lead.hasFadeOut || !follow.hasFadeIn) return fallback
		if (!lead.hasValidFadeOut() || !follow.hasValidFadeIn()) return fallback

		val leadDurationMs = lead.durationMs
		val followDurationMs = follow.durationMs
		if (leadDurationMs <= 0 || followDurationMs <= 0) return fallback

		val fadeOutStart = lead.fadeOutStartMs!!
		val fadeOutEnd = lead.fadeOutEndMs!!.coerceAtMost(leadDurationMs)
		val fadeInStart = follow.fadeInStartMs!!
		val fadeInEnd = follow.fadeInEndMs!!.coerceAtMost(followDurationMs)
		val fadeInDuration = fadeInEnd - fadeInStart
		if (fadeInDuration <= 0) return fallback

		val maxOffsetMs = leadDurationMs - fadeInEnd
		if (maxOffsetMs < 0) return fallback
		var offsetMs = (fadeOutStart - fadeInStart).coerceIn(0L, maxOffsetMs)

		val fadeOverlapStart = max(fadeOutStart, offsetMs + fadeInStart)
		val fadeOverlapEnd = min(fadeOutEnd, offsetMs + fadeInEnd)
		if (fadeOverlapEnd <= fadeOverlapStart) return fallback
		val crossingLeadMs = (fadeOverlapStart + fadeOverlapEnd) / 2

		val best = alignMarkers(lead, follow, offsetMs, crossingLeadMs, maxOffsetMs)
		if (best != null) {
			offsetMs = best
		}

		val overlapMs = leadDurationMs - offsetMs
		if (overlapMs <= 0) return fallback

		val outStart = max(fadeOutStart, offsetMs).coerceIn(0L, leadDurationMs - 1)
		val outEnd = fadeOutEnd.coerceIn(outStart + 1, leadDurationMs)
		val outDuration = outEnd - outStart
		if (outDuration <= 0) return fallback

		val inStart = fadeInStart.coerceIn(0L, followDurationMs - 1)
		val inEnd = fadeInEnd.coerceIn(inStart + 1, followDurationMs)
		val inDuration = inEnd - inStart
		if (inDuration <= 0) return fallback

		return CrossfadeRecipe(
			overlapUs = overlapMs * 1_000L,
			outgoingFadeStartUs = outStart * 1_000L,
			outgoingFadeDurationUs = outDuration * 1_000L,
			incomingFadeStartUs = inStart * 1_000L,
			incomingFadeDurationUs = inDuration * 1_000L,
			isFallback = false
		)
	}

	fun fallback(
		leadDurationMs: Long,
		followDurationMs: Long,
		fallbackDurationUs: Long
	): CrossfadeRecipe {
		if (leadDurationMs <= 0 || followDurationMs <= 0 || fallbackDurationUs <= 0) {
			return CrossfadeRecipe(0, 0, 0, 0, 0, isFallback = true)
		}
		val fallbackMs = fallbackDurationUs / 1_000L
		val durationMs = min(min(fallbackMs, leadDurationMs / 2), followDurationMs / 2)
		if (durationMs <= 0) {
			return CrossfadeRecipe(0, 0, 0, 0, 0, isFallback = true)
		}
		val offsetMs = leadDurationMs - durationMs
		return CrossfadeRecipe(
			overlapUs = durationMs * 1_000L,
			outgoingFadeStartUs = offsetMs * 1_000L,
			outgoingFadeDurationUs = durationMs * 1_000L,
			incomingFadeStartUs = 0,
			incomingFadeDurationUs = durationMs * 1_000L,
			isFallback = true
		)
	}

	private fun alignMarkers(
		lead: TrackAnalysis,
		follow: TrackAnalysis,
		offsetMs: Long,
		crossingLeadMs: Long,
		maxOffsetMs: Long
	): Long? {
		val leadMarkers = builtMarkers(lead)
		val followMarkers = builtMarkers(follow)
		if (leadMarkers.isEmpty() || followMarkers.isEmpty()) return null

		val minLeadTime = max(0L, crossingLeadMs - ALIGN_WINDOW_MS)
		val maxLeadTime = min(lead.durationMs, crossingLeadMs + ALIGN_WINDOW_MS)
		val leadCandidates = leadMarkers.filter { it.timeMs in minLeadTime..maxLeadTime }
		val followCandidates = followMarkers.filter {
			val leadTime = offsetMs + it.timeMs
			leadTime in minLeadTime..maxLeadTime
		}
		if (leadCandidates.isEmpty() || followCandidates.isEmpty()) return null

		var bestScore = 0.0
		var bestOffset = offsetMs
		val crossingScoreCenter = crossingLeadMs.toDouble()
		for (leadMarker in leadCandidates) {
			val distanceFromCrossing = exp(
				-((leadMarker.timeMs - crossingScoreCenter) * (leadMarker.timeMs - crossingScoreCenter)) /
					(CROSSING_SIGMA_MS * CROSSING_SIGMA_MS)
			).coerceIn(MIN_SCORE, 1.0)
			for (followMarker in followCandidates) {
				val alignedLeadTime = offsetMs + followMarker.timeMs
				val deltaMs = leadMarker.timeMs - alignedLeadTime
				if (abs(deltaMs) > MAX_ALIGN_DELTA_MS) continue
				val candidateOffset = offsetMs + deltaMs
				if (candidateOffset !in 0..maxOffsetMs) continue
				val gapScore = (1.0 - abs(deltaMs) / 400.0).coerceIn(MIN_GAP_SCORE_MS, 1.0)
				val markerScore = leadMarker.weight * followMarker.weight
				val score = distanceFromCrossing.pow(DISTANCE_WEIGHT) *
					markerScore *
					gapScore.pow(GAP_WEIGHT)
				if (score > bestScore) {
					bestScore = score
					bestOffset = candidateOffset
				}
			}
		}
		return if (bestScore > MIN_SCORE) bestOffset else null
	}

	private data class Marker(val timeMs: Long, val weight: Float)

	private fun builtMarkers(analysis: TrackAnalysis): List<Marker> {
		val downbeats = analysis.downbeatsMs.toSet()
		val markers = mutableListOf<Marker>()
		for (beat in analysis.beatsMs) {
			markers += Marker(beat, if (beat in downbeats) DOWNBEAT_WEIGHT else BEAT_WEIGHT)
		}
		for (downbeat in analysis.downbeatsMs) {
			if (downbeat !in analysis.beatsMs) {
				markers += Marker(downbeat, DOWNBEAT_WEIGHT)
			}
		}
		return markers
	}

	private fun TrackAnalysis.hasValidFadeOut(): Boolean {
		val start = fadeOutStartMs ?: return false
		val end = fadeOutEndMs ?: return false
		return !(start !in 0..<end || end > durationMs) && isMonotonic(
			start,
			end,
			decreasing = true
		)
	}

	private fun TrackAnalysis.hasValidFadeIn(): Boolean {
		val start = fadeInStartMs ?: return false
		val end = fadeInEndMs ?: return false
		return !(start !in 0..<end || end > durationMs) && isMonotonic(
			start,
			end,
			decreasing = false
		)
	}

	private fun TrackAnalysis.isMonotonic(
		startMs: Long,
		endMs: Long,
		decreasing: Boolean
	): Boolean {
		if (loudnessCurve.isEmpty() || loudnessStepMs <= 0) return true
		val startIndex = (startMs / loudnessStepMs).toInt().coerceIn(0, loudnessCurve.lastIndex)
		val endIndex =
			(endMs / loudnessStepMs).toInt().coerceIn(startIndex, loudnessCurve.lastIndex)
		if (endIndex - startIndex < 2) return true
		var moved = 0f
		var violations = 0
		for (index in startIndex + 1..endIndex) {
			val delta = loudnessCurve[index] - loudnessCurve[index - 1]
			val direction = if (decreasing) -delta else delta
			if (direction < -2f) violations++
			moved += abs(delta)
		}
		return moved > 0f && violations * 4 <= (endIndex - startIndex)
	}
}
