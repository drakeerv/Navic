/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.playback.crossfade

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt

object CrossfadeDsp {
	private const val TARGET_SAMPLE_RATE = 22_050
	private const val FRAME_SIZE = 1024
	private const val HOP_SIZE = 512
	private const val LOUDNESS_STEP_MS = 100L
	private const val FADE_BLOCK_MS = 50L
	private const val MIN_FADE_MS = 500L
	private const val SILENCE_DB = -60.0

	private const val CLUSTER_WIDTH = 0.025
	private const val MIN_IOI = 0.070
	private const val MAX_IOI = 2.500
	private const val MIN_IBI = 0.3
	private const val MAX_IBI = 1.0
	private const val TOP_N = 10
	private const val POST_MARGIN_FACTOR = 0.3
	private const val PRE_MARGIN_FACTOR = 0.15
	private const val INNER_MARGIN = 0.040
	private const val MAX_CHANGE = 0.2
	private const val CONF_FACTOR = 0.5
	private const val CORRECTION_FACTOR = 50.0
	private const val EXPIRY_TIME = 10.0
	private const val PEAK_WIDTH_SECONDS = 0.06
	private const val PEAK_THRESHOLD = 0.35
	private const val PEAK_DECAY = 0.84
	private const val PEAK_PRE_WIDTH = 3
	private const val PEAK_POST_WIDTH = 1
	private const val MAX_AGENTS = 512

	fun analyzeTrack(
		headPcm: FloatArray,
		headSampleRate: Int,
		tailPcm: FloatArray,
		tailSampleRate: Int,
		durationMs: Long,
		tailStartMs: Long
	): TrackAnalysis {
		val head = resample(headPcm, headSampleRate)
		val tail = resample(tailPcm, tailSampleRate)
		val headDurationMs = samplesToMs(head.size.toLong(), TARGET_SAMPLE_RATE)
		val headEndMs = min(durationMs, headDurationMs)

		val headEnvelope = rmsEnvelope(head, TARGET_SAMPLE_RATE, FADE_BLOCK_MS)
		val tailEnvelope = rmsEnvelope(tail, TARGET_SAMPLE_RATE, FADE_BLOCK_MS)

		val fadeInEnd = detectFadeInEnd(headEnvelope, headEndMs)
		val fadeOutStart = detectFadeOutStart(tailEnvelope, tailStartMs, durationMs)

		val headBeats = detectBeatData(head, TARGET_SAMPLE_RATE, 0L)
		val tailBeats = detectBeatData(tail, TARGET_SAMPLE_RATE, tailStartMs)
		val beats = mergeMarkers(headBeats.beatsMs, tailBeats.beatsMs)
		val downbeats = mergeMarkers(headBeats.downbeatsMs, tailBeats.downbeatsMs)
			.ifEmpty { beats.filterIndexed { index, _ -> index % 4 == 0 } }

		val loudnessCurve = buildLoudnessCurve(
			headEnvelope,
			tailEnvelope,
			durationMs,
			tailStartMs
		)

		return TrackAnalysis(
			durationMs = durationMs,
			beatsMs = beats,
			downbeatsMs = downbeats,
			loudnessCurve = loudnessCurve,
			loudnessStepMs = LOUDNESS_STEP_MS,
			fadeInStartMs = if (fadeInEnd != null) 0L else null,
			fadeInEndMs = fadeInEnd,
			fadeOutStartMs = fadeOutStart,
			fadeOutEndMs = if (fadeOutStart != null) durationMs else null,
			analyzerVersion = CROSSFADE_ANALYZER_VERSION
		)
	}

	private data class BeatData(val beatsMs: List<Long>, val downbeatsMs: List<Long>)

	private data class OnsetEvent(val timeSeconds: Double, val salience: Double)

	private data class OnsetFeatures(val odf: FloatArray, val lowBandEnergy: FloatArray) {
		override fun equals(other: Any?): Boolean {
			if (this === other) return true
			if (javaClass != other?.javaClass) return false

			other as OnsetFeatures

			if (!odf.contentEquals(other.odf)) return false
			if (!lowBandEnergy.contentEquals(other.lowBandEnergy)) return false

			return true
		}

		override fun hashCode(): Int {
			var result = odf.contentHashCode()
			result = 31 * result + lowBandEnergy.contentHashCode()
			return result
		}
	}

	private fun detectFadeInEnd(envelope: List<Float>, headEndMs: Long): Long? {
		if (envelope.isEmpty()) return null
		val smoothed = smoothEnvelope(envelope)
		val peak = smoothed.maxOrNull() ?: return null
		if (peak <= 0f) return null
		val threshold = peak * 0.95f
		val firstSteady = smoothed.indexOfFirst { it >= threshold }
		if (firstSteady <= 0) return null
		val fadeEndMs = firstSteady * FADE_BLOCK_MS
		if (fadeEndMs !in MIN_FADE_MS..headEndMs) return null
		if (smoothed[0] >= threshold) return null
		if (!isMostlyIncreasing(smoothed, 0, firstSteady)) return null
		return fadeEndMs
	}

	private fun detectFadeOutStart(
		envelope: List<Float>,
		tailStartMs: Long,
		durationMs: Long
	): Long? {
		if (envelope.isEmpty()) return null
		val smoothed = smoothEnvelope(envelope)
		val peak = smoothed.maxOrNull() ?: return null
		if (peak <= 0f) return null
		val threshold = peak * 0.95f
		val lastSteady = smoothed.indexOfLast { it >= threshold }
		if (lastSteady < 0 || lastSteady >= smoothed.lastIndex) return null
		if (smoothed.last() >= peak * 0.5f) return null
		if (!isMostlyDecreasing(smoothed, lastSteady, smoothed.lastIndex)) return null
		val fadeStartMs = tailStartMs + lastSteady * FADE_BLOCK_MS
		val fadeDuration = durationMs - fadeStartMs
		if (fadeDuration < MIN_FADE_MS) return null
		return fadeStartMs.coerceAtLeast(0L)
	}

	private fun smoothEnvelope(envelope: List<Float>): List<Float> {
		if (envelope.size < 3) return envelope
		val radius = 5
		return List(envelope.size) { index ->
			val from = max(0, index - radius)
			val to = min(envelope.lastIndex, index + radius)
			var sum = 0f
			for (i in from..to) sum += envelope[i]
			sum / (to - from + 1)
		}
	}

	private fun isMostlyIncreasing(values: List<Float>, from: Int, to: Int): Boolean {
		if (to - from < 2) return true
		var moved = 0f
		var violations = 0
		for (index in from + 1..to) {
			val delta = values[index] - values[index - 1]
			if (delta < -0.02f * values[index].coerceAtLeast(1e-6f)) violations++
			moved += abs(delta)
		}
		return moved > 0f && violations * 4 <= to - from
	}

	private fun isMostlyDecreasing(values: List<Float>, from: Int, to: Int): Boolean {
		if (to - from < 2) return true
		var moved = 0f
		var violations = 0
		for (index in from + 1..to) {
			val delta = values[index] - values[index - 1]
			if (delta > 0.02f * values[index - 1].coerceAtLeast(1e-6f)) violations++
			moved += abs(delta)
		}
		return moved > 0f && violations * 4 <= to - from
	}

	private fun buildLoudnessCurve(
		headEnvelope: List<Float>,
		tailEnvelope: List<Float>,
		durationMs: Long,
		tailStartMs: Long
	): List<Float> {
		if (durationMs <= 0) return emptyList()
		val count = ((durationMs + LOUDNESS_STEP_MS - 1) / LOUDNESS_STEP_MS).toInt()
		val result = MutableList(count) { SILENCE_DB.toFloat() }
		val headPeak = headEnvelope.maxOrNull() ?: 0f
		val tailPeak = tailEnvelope.maxOrNull() ?: 0f
		val reference = max(headPeak, tailPeak)
		if (reference <= 0f) return result
		val headBlocksPerStep = (LOUDNESS_STEP_MS / FADE_BLOCK_MS).toInt().coerceAtLeast(1)
		val headCount = min(count, headEnvelope.size / headBlocksPerStep)
		for (index in 0 until headCount) {
			result[index] = rmsToRelativeDb(
				headEnvelope,
				index * headBlocksPerStep,
				headBlocksPerStep,
				reference
			)
		}
		val tailStartIndex = (tailStartMs / LOUDNESS_STEP_MS).toInt().coerceIn(0, count)
		val tailSteps = (tailEnvelope.size / headBlocksPerStep).coerceAtMost(count - tailStartIndex)
		for (index in 0 until tailSteps) {
			result[tailStartIndex + index] = rmsToRelativeDb(
				tailEnvelope,
				index * headBlocksPerStep,
				headBlocksPerStep,
				reference
			)
		}
		return result
	}

	private fun rmsToRelativeDb(
		envelope: List<Float>,
		start: Int,
		count: Int,
		reference: Float
	): Float {
		var sum = 0.0
		var used = 0
		for (index in start until min(start + count, envelope.size)) {
			val value = envelope[index]
			sum += value * value
			used++
		}
		if (used == 0) return SILENCE_DB.toFloat()
		val rms = sqrt(sum / used).toFloat()
		if (rms <= 1e-7f) return SILENCE_DB.toFloat()
		return (20.0 * log10((rms / reference).toDouble())).toFloat()
			.coerceIn(SILENCE_DB.toFloat(), 0f)
	}

	private fun rmsEnvelope(samples: FloatArray, sampleRate: Int, blockMs: Long): List<Float> {
		val blockSize = (sampleRate * blockMs / 1000L).toInt().coerceAtLeast(1)
		if (samples.isEmpty()) return emptyList()
		val blocks = (samples.size + blockSize - 1) / blockSize
		val envelope = ArrayList<Float>(blocks)
		for (block in 0 until blocks) {
			val start = block * blockSize
			val end = min(start + blockSize, samples.size)
			var sum = 0.0
			for (index in start until end) {
				val sample = samples[index].toDouble()
				sum += sample * sample
			}
			envelope += sqrt(sum / max(1, end - start)).toFloat()
		}
		return envelope
	}

	private fun detectBeatData(samples: FloatArray, sampleRate: Int, startMs: Long): BeatData {
		if (samples.size < FRAME_SIZE * 4) return BeatData(emptyList(), emptyList())
		val features = onsetFeatures(samples, sampleRate)
		val odf = features.odf
		if (odf.isEmpty()) return BeatData(emptyList(), emptyList())
		val events = pickOnsets(odf, sampleRate, startMs)
		if (events.size < 3) return BeatData(emptyList(), emptyList())
		val beatsSeconds = trackBeats(events)
		if (beatsSeconds.isEmpty()) return BeatData(emptyList(), emptyList())
		val beatsMs = beatsSeconds.map { round(it * 1000.0).toLong() }
			.filter { it in startMs..(startMs + samples.size * 1000L / sampleRate + 100L) }
		if (beatsMs.isEmpty()) return BeatData(emptyList(), emptyList())
		val downbeatsMs = detectDownbeats(beatsMs, features, sampleRate, startMs)
		return BeatData(beatsMs, downbeatsMs)
	}

	private fun onsetFeatures(samples: FloatArray, sampleRate: Int): OnsetFeatures {
		val frameCount =
			if (samples.size < FRAME_SIZE) 0 else (samples.size - FRAME_SIZE) / HOP_SIZE + 1
		if (frameCount <= 1) return OnsetFeatures(FloatArray(0), FloatArray(0))
		val window = FloatArray(FRAME_SIZE) { index ->
			(0.5 - 0.5 * cos(2.0 * PI * index / (FRAME_SIZE - 1))).toFloat()
		}
		val binCount = FRAME_SIZE / 2
		val odf = FloatArray(frameCount)
		val lowBand = FloatArray(frameCount)
		val previousPhase1 = FloatArray(binCount)
		val previousPhase2 = FloatArray(binCount)
		val previousMagnitude = FloatArray(binCount)
		val lowBandLimit = min(binCount - 1, (200.0 * FRAME_SIZE / sampleRate).toInt())
		for (frame in 0 until frameCount) {
			val offset = frame * HOP_SIZE
			val real = FloatArray(FRAME_SIZE) { index -> samples[offset + index] * window[index] }
			val imag = FloatArray(FRAME_SIZE)
			fft(real, imag)
			val magnitude = FloatArray(binCount)
			val phase = FloatArray(binCount)
			var lowSum = 0.0
			for (index in 0 until binCount) {
				val r = real[index]
				val i = imag[index]
				val power = sqrt(r * r + i * i)
				magnitude[index] = power
				phase[index] = atan2(i, r)
				if (index in 1..lowBandLimit) lowSum += power
			}
			lowBand[frame] = lowSum.toFloat()
			if (frame > 1) {
				var onsetValue = 0.0
				for (index in 0 until binCount) {
					val predictedPhase = 2f * previousPhase1[index] - previousPhase2[index]
					val magnitudeTerm = previousMagnitude[index] * previousMagnitude[index] +
						magnitude[index] * magnitude[index] -
						2.0 * previousMagnitude[index] * magnitude[index] *
						cos(predictedPhase - phase[index])
					onsetValue += sqrt(abs(magnitudeTerm))
				}
				odf[frame] = onsetValue.toFloat()
			}
			for (index in 0 until binCount) {
				previousPhase2[index] = previousPhase1[index]
				previousPhase1[index] = phase[index]
				previousMagnitude[index] = magnitude[index]
			}
		}
		val maxOdf = odf.maxOrNull() ?: 0f
		if (maxOdf > 0f) {
			for (index in odf.indices) odf[index] /= maxOdf
		}
		return OnsetFeatures(odf, lowBand)
	}

	private fun pickOnsets(odf: FloatArray, sampleRate: Int, startMs: Long): List<OnsetEvent> {
		val mean = odf.average()
		var variance = 0.0
		for (value in odf) {
			val difference = value - mean
			variance += difference * difference
		}
		val standardDeviation = sqrt(variance / odf.size).coerceAtLeast(1e-9)
		val normalized = DoubleArray(odf.size) { (odf[it] - mean) / standardDeviation }
		val hopSeconds = HOP_SIZE.toDouble() / sampleRate
		val width = round(PEAK_WIDTH_SECONDS / hopSeconds).toInt().coerceAtLeast(1)
		val minValue = normalized.minOrNull() ?: 0.0
		val peaks = findPeaks(
			normalized,
			width,
			PEAK_THRESHOLD,
			PEAK_DECAY,
			PEAK_PRE_WIDTH,
			PEAK_POST_WIDTH
		)
		val frameCenterOffset = FRAME_SIZE / 2.0 / sampleRate
		val startSeconds = startMs / 1000.0
		return peaks.map { index ->
			val time = startSeconds + index * hopSeconds + frameCenterOffset
			val salience = (normalized[index] - minValue).coerceAtLeast(0.0) + 0.05
			OnsetEvent(time, salience)
		}
	}

	private fun findPeaks(
		data: DoubleArray,
		width: Int,
		threshold: Double,
		decayRate: Double,
		preWidth: Int,
		postWidth: Int
	): List<Int> {
		val peaks = ArrayList<Int>()
		if (data.isEmpty()) return peaks
		var average = data[0]
		for (mid in data.indices) {
			average = decayRate * average + (1.0 - decayRate) * data[mid]
			if (average < data[mid]) average = data[mid]
			val from = max(0, mid - width)
			val stop = min(data.size, mid + width + 1)
			var maxIndex = from
			for (index in from + 1 until stop) {
				if (data[index] > data[maxIndex]) maxIndex = index
			}
			if (maxIndex != mid) continue
			if (data[mid] < average) continue
			val localStart = max(0, mid - preWidth * width)
			val localStop = min(data.size, mid + postWidth * width)
			if (localStop <= localStart) continue
			var sum = 0.0
			for (index in localStart until localStop) sum += data[index]
			val localMean = sum / (localStop - localStart)
			if (data[mid] > localMean + threshold) peaks.add(mid)
		}
		return peaks
	}

	private fun trackBeats(events: List<OnsetEvent>): List<Double> {
		val agents = beatInduction(events)
		if (agents.isEmpty()) return emptyList()
		beatTrack(agents, events)
		val best = bestAgent(agents) ?: return emptyList()
		fillBeats(best)
		return best.events.map { it.timeSeconds }.sorted()
	}

	private class BeatEvent(val timeSeconds: Double, val salience: Double)

	private class BeatAgent(
		val initialBeatInterval: Double,
		var beatInterval: Double = initialBeatInterval,
		var beatTime: Double = -1.0,
		val events: MutableList<BeatEvent> = ArrayList(),
		var phaseScore: Double = 0.0,
		var beatCount: Int = 0
	) {
		fun copy(): BeatAgent {
			return BeatAgent(
				initialBeatInterval = initialBeatInterval,
				beatInterval = beatInterval,
				beatTime = beatTime,
				events = events.toMutableList(),
				phaseScore = phaseScore,
				beatCount = beatCount
			)
		}

		fun considerAsBeat(event: BeatEvent, agents: MutableList<BeatAgent>): Boolean {
			if (beatTime < 0) {
				accept(event, 0.0, 1)
				return true
			}
			if (events.isNotEmpty() && event.timeSeconds - events.last().timeSeconds > EXPIRY_TIME) {
				phaseScore = -1.0
				return false
			}
			val beats = round((event.timeSeconds - beatTime) / beatInterval).toInt()
			if (beats <= 0) return false
			val error = event.timeSeconds - beatTime - beats * beatInterval
			val preMargin = beatInterval * PRE_MARGIN_FACTOR
			val postMargin = beatInterval * POST_MARGIN_FACTOR
			if (error < -preMargin || error > postMargin) return false
			if (abs(error) > INNER_MARGIN) {
				agents.add(copy())
			}
			accept(event, error, beats)
			return true
		}

		private fun accept(event: BeatEvent, error: Double, beats: Int) {
			beatTime = event.timeSeconds
			events.add(event)
			val change = beatInterval + error / CORRECTION_FACTOR
			if (abs(initialBeatInterval - change) < MAX_CHANGE * initialBeatInterval) {
				beatInterval = change
			}
			beatCount += beats
			val postMargin = beatInterval * POST_MARGIN_FACTOR
			val preMargin = beatInterval * PRE_MARGIN_FACTOR
			val denominator = if (error > 0) postMargin else -preMargin
			val conFactor = 1.0 - CONF_FACTOR * error / denominator.coerceAtLeast(1e-6)
			phaseScore += conFactor * event.salience
		}
	}

	private fun beatInduction(events: List<OnsetEvent>): MutableList<BeatAgent> {
		if (events.size < 2) return ArrayList()
		val maxClusterCount = kotlin.math.ceil((MAX_IOI - MIN_IOI) / CLUSTER_WIDTH).toInt()
		val clusterMeans = DoubleArray(maxClusterCount)
		val clusterSizes = IntArray(maxClusterCount)
		val clusterScores = IntArray(maxClusterCount)
		var intervals = 0
		for (first in events.indices) {
			for (second in first + 1 until events.size) {
				val ioi = events[second].timeSeconds - events[first].timeSeconds
				if (ioi < MIN_IOI) continue
				if (ioi > MAX_IOI) break
				var assigned = -1
				for (cluster in 0 until intervals) {
					if (abs(clusterMeans[cluster] - ioi) < CLUSTER_WIDTH) {
						assigned = cluster
						if (cluster < intervals - 1 && abs(clusterMeans[cluster + 1] - ioi) <
							abs(clusterMeans[cluster] - ioi)
						) {
							assigned = cluster + 1
						}
						clusterMeans[assigned] =
							(clusterMeans[assigned] * clusterSizes[assigned] + ioi) /
								(clusterSizes[assigned] + 1)
						clusterSizes[assigned]++
						break
					}
				}
				if (assigned < 0) {
					if (intervals == maxClusterCount) continue
					var insertion = intervals
					while (insertion > 0 && clusterMeans[insertion - 1] > ioi) {
						clusterMeans[insertion] = clusterMeans[insertion - 1]
						clusterSizes[insertion] = clusterSizes[insertion - 1]
						insertion--
					}
					clusterMeans[insertion] = ioi
					clusterSizes[insertion] = 1
					intervals++
				}
			}
		}
		if (intervals == 0) return ArrayList()
		var merged = 0
		while (merged < intervals) {
			var next = merged + 1
			while (next < intervals) {
				if (abs(clusterMeans[merged] - clusterMeans[next]) < CLUSTER_WIDTH) {
					val totalSize = clusterSizes[merged] + clusterSizes[next]
					clusterMeans[merged] =
						(clusterMeans[merged] * clusterSizes[merged] +
							clusterMeans[next] * clusterSizes[next]) / totalSize
					clusterSizes[merged] = totalSize
					intervals--
					for (index in next until intervals) {
						clusterMeans[index] = clusterMeans[index + 1]
						clusterSizes[index] = clusterSizes[index + 1]
					}
				} else {
					next++
				}
			}
			merged++
		}
		for (cluster in 0 until intervals) clusterScores[cluster] = 10 * clusterSizes[cluster]
		val top = IntArray(TOP_N) { -1 }
		var bestCount = 1
		top[0] = 0
		for (cluster in 0 until intervals) {
			for (position in 0..bestCount) {
				if (position < TOP_N && (position == bestCount ||
						clusterScores[cluster] > clusterScores[top[position]])
				) {
					if (bestCount < TOP_N) bestCount++
					for (shift in bestCount - 1 downTo position + 1) {
						top[shift] = top[shift - 1]
					}
					top[position] = cluster
					break
				}
			}
		}
		for (first in 0 until intervals) {
			for (second in first + 1 until intervals) {
				val ratio = clusterMeans[first] / clusterMeans[second]
				val subMultiple = ratio < 1.0
				val degree = round(if (subMultiple) 1.0 / ratio else ratio).toInt()
				if (degree in 2..8) {
					val error = if (subMultiple) {
						abs(clusterMeans[first] * degree - clusterMeans[second])
					} else {
						abs(clusterMeans[first] - clusterMeans[second] * degree)
					}
					val tolerance = if (subMultiple) CLUSTER_WIDTH else CLUSTER_WIDTH * degree
					if (error < tolerance) {
						val weight = if (degree >= 5) 1 else 6 - degree
						clusterScores[first] += weight * clusterSizes[second]
						clusterScores[second] += weight * clusterSizes[first]
					}
				}
			}
		}
		val agents = ArrayList<BeatAgent>()
		for (position in 0 until bestCount) {
			val cluster = top[position]
			if (cluster < 0) continue
			var weightedSum = clusterMeans[cluster] * clusterScores[cluster]
			var weight = clusterScores[cluster].toDouble()
			for (other in 0 until intervals) {
				if (other == cluster) continue
				val ratio = clusterMeans[cluster] / clusterMeans[other]
				if (ratio < 1.0) {
					val degree = round(1.0 / ratio).toInt()
					if (degree in 2..8 &&
						abs(clusterMeans[cluster] * degree - clusterMeans[other]) < CLUSTER_WIDTH
					) {
						weightedSum += clusterMeans[other] / degree * clusterScores[other]
						weight += clusterScores[other]
					}
				} else {
					val degree = round(ratio).toInt()
					if (degree in 2..8 &&
						abs(clusterMeans[cluster] - degree * clusterMeans[other]) <
						CLUSTER_WIDTH * degree
					) {
						weightedSum += clusterMeans[other] * degree * clusterScores[other]
						weight += clusterScores[other]
					}
				}
			}
			var beat = weightedSum / weight
			while (beat < MIN_IBI) beat *= 2.0
			while (beat > MAX_IBI) beat /= 2.0
			if (beat in MIN_IBI..MAX_IBI) agents.add(BeatAgent(beat))
		}
		return agents
	}

	private fun beatTrack(agents: MutableList<BeatAgent>, events: List<OnsetEvent>) {
		if (agents.isEmpty()) return
		for ((timeSeconds, salience) in events) {
			val beatEvent = BeatEvent(timeSeconds, salience)
			val snapshot = agents.toList()
			for (agent in snapshot) {
				if (agent.phaseScore >= 0.0) {
					agent.considerAsBeat(beatEvent, agents)
				}
			}
			removeDuplicateAgents(agents)
			if (agents.size > MAX_AGENTS) {
				agents.sortByDescending { it.phaseScore }
				while (agents.size > MAX_AGENTS) agents.removeAt(agents.lastIndex)
			}
		}
	}

	private fun removeDuplicateAgents(agents: MutableList<BeatAgent>) {
		agents.sortBy { it.beatInterval }
		var index = 0
		while (index < agents.size) {
			if (agents[index].phaseScore < 0.0) {
				agents.removeAt(index)
				continue
			}
			var other = index + 1
			while (other < agents.size) {
				if (agents[other].phaseScore < 0.0) {
					agents.removeAt(other)
					continue
				}
				if (agents[other].beatInterval - agents[index].beatInterval > 0.02) break
				if (abs(agents[index].beatTime - agents[other].beatTime) <= 0.04) {
					if (agents[index].phaseScore < agents[other].phaseScore) {
						agents[index].phaseScore = -1.0
						break
					} else {
						agents[other].phaseScore = -1.0
					}
				}
				other++
			}
			index++
		}
		agents.removeAll { it.phaseScore < 0.0 }
	}

	private fun bestAgent(agents: List<BeatAgent>): BeatAgent? {
		var best: BeatAgent? = null
		var bestScore = -1.0
		for (agent in agents) {
			if (agent.events.isEmpty()) continue
			val score = agent.phaseScore / 1.0
			if (score > bestScore) {
				bestScore = score
				best = agent
			}
		}
		return best
	}

	private fun fillBeats(agent: BeatAgent) {
		if (agent.events.isEmpty()) return
		val filled = ArrayList<BeatEvent>(agent.events.size)
		var previous = agent.events.first()
		filled.add(previous)
		for (index in 1 until agent.events.size) {
			val next = agent.events[index]
			val gap = next.timeSeconds - previous.timeSeconds
			val beats = round(gap / agent.beatInterval - 0.01).toInt().coerceAtLeast(1)
			val interval = gap / beats
			var inserted = 1
			while (inserted < beats) {
				filled.add(BeatEvent(previous.timeSeconds + interval * inserted, 0.0))
				inserted++
			}
			filled.add(next)
			previous = next
		}
		agent.events.clear()
		agent.events.addAll(filled)
	}

	private fun detectDownbeats(
		beatsMs: List<Long>,
		features: OnsetFeatures,
		sampleRate: Int,
		startMs: Long
	): List<Long> {
		if (beatsMs.size < 4) return beatsMs.filterIndexed { index, _ -> index % 4 == 0 }
		val lowBand = features.lowBandEnergy
		if (lowBand.isEmpty()) return beatsMs.filterIndexed { index, _ -> index % 4 == 0 }
		val hopMs = HOP_SIZE * 1000.0 / sampleRate
		val scoreByPhase = DoubleArray(4)
		for ([beatIndex, beatMs] in beatsMs.withIndex()) {
			val relativeMs = beatMs - startMs
			val frame = round((relativeMs - FRAME_SIZE * 500.0 / sampleRate) / hopMs).toInt()
			var peak = 0.0
			for (index in max(0, frame - 1)..min(lowBand.lastIndex, frame + 1)) {
				if (index in lowBand.indices) {
					peak = max(peak, lowBand[index].toDouble())
				}
			}
			scoreByPhase[beatIndex % 4] += peak
		}
		var bestPhase = 0
		for (phase in 1 until 4) {
			if (scoreByPhase[phase] > scoreByPhase[bestPhase]) bestPhase = phase
		}
		return beatsMs.filterIndexed { index, _ -> index % 4 == bestPhase }
	}

	private fun fft(real: FloatArray, imag: FloatArray) {
		val n = real.size
		var j = 0
		for (i in 1 until n) {
			var bit = n shr 1
			while (j and bit != 0) {
				j = j xor bit
				bit = bit shr 1
			}
			j = j xor bit
			if (i < j) {
				val temporaryReal = real[i]
				real[i] = real[j]
				real[j] = temporaryReal
				val temporaryImag = imag[i]
				imag[i] = imag[j]
				imag[j] = temporaryImag
			}
		}
		var length = 2
		while (length <= n) {
			val angle = -2.0 * PI / length
			val wReal = cos(angle).toFloat()
			val wImag = sin(angle).toFloat()
			var start = 0
			while (start < n) {
				var curReal = 1f
				var curImag = 0f
				for (k in 0 until length / 2) {
					val uReal = real[start + k]
					val uImag = imag[start + k]
					val vReal =
						real[start + k + length / 2] * curReal - imag[start + k + length / 2] * curImag
					val vImag =
						real[start + k + length / 2] * curImag + imag[start + k + length / 2] * curReal
					real[start + k] = uReal + vReal
					imag[start + k] = uImag + vImag
					real[start + k + length / 2] = uReal - vReal
					imag[start + k + length / 2] = uImag - vImag
					val nextReal = curReal * wReal - curImag * wImag
					curImag = curReal * wImag + curImag * wReal
					curReal = nextReal
				}
				start += length
			}
			length = length shl 1
		}
	}

	private fun resample(samples: FloatArray, sourceRate: Int): FloatArray {
		if (samples.isEmpty() || sourceRate <= 0) return FloatArray(0)
		if (sourceRate == TARGET_SAMPLE_RATE) return samples
		val outputSize =
			(samples.size.toLong() * TARGET_SAMPLE_RATE / sourceRate).toInt().coerceAtLeast(1)
		val output = FloatArray(outputSize)
		val ratio = sourceRate.toDouble() / TARGET_SAMPLE_RATE.toDouble()
		for (index in 0 until outputSize) {
			val position = index * ratio
			val lower = position.toInt().coerceIn(0, samples.lastIndex)
			val upper = min(lower + 1, samples.lastIndex)
			val fraction = (position - lower).toFloat()
			output[index] = samples[lower] * (1f - fraction) + samples[upper] * fraction
		}
		return output
	}

	private fun samplesToMs(samples: Long, sampleRate: Int): Long {
		return samples * 1000L / sampleRate
	}

	private fun mergeMarkers(first: List<Long>, second: List<Long>): List<Long> {
		val all = (first + second).sorted()
		val merged = ArrayList<Long>(all.size)
		for (marker in all) {
			if (merged.isEmpty() || marker - merged.last() >= 100L) {
				merged += marker
			}
		}
		return merged
	}
}
