/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.playback.exoplayer.impl.playback

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import paige.navic.domain.model.DomainReplayGain
import paige.navic.domain.model.settings.ReplayGainMode
import paige.navic.domain.model.util.decibelsToLinear
import paige.navic.domain.model.util.effectiveGainAndPeak
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.min

@UnstableApi
class ExoAudioGainProcessor : BaseAudioProcessor() {
	private companion object {
		const val DEFAULT_GAIN_DB = 0f
		const val RAMP_FRAMES = 1024
	}

	private var replayGainMetadata: DomainReplayGain? = null
	private var isReplayGainActive = false
	private var activePeak: Float? = null

	var rgAmpValue = 0f
	var ampValue = 0f
	var preventClipping = false

	private var volume = DEFAULT_GAIN_DB

	private val finalVolume: Float
		get() {
			if (!isReplayGainActive) return ampValue.decibelsToLinear()
			val linear = (volume + rgAmpValue).decibelsToLinear()
			val peak = activePeak
			// clamp so gain * peak stays at or below full scale
			return if (preventClipping && peak != null && peak > 0f) min(
				linear,
				1f / peak
			) else linear
		}

	private var currentVolume: Float = -1f
	private var rampStartVolume: Float = 1f
	private var rampTargetVolume: Float = 1f
	private var currentRampFrame: Int = RAMP_FRAMES

	fun applyGainMode(mode: ReplayGainMode) {
		if (mode == ReplayGainMode.Off) {
			resetGain()
			return
		}
		val values = replayGainMetadata?.effectiveGainAndPeak(mode)
		if (values != null) {
			isReplayGainActive = true
			activePeak = values.second
			volume = values.first
		} else {
			isReplayGainActive = false
			activePeak = null
			volume = DEFAULT_GAIN_DB
		}
	}

	fun setReplayGainMetadata(metadata: DomainReplayGain?) {
		replayGainMetadata = metadata
		if (metadata == null) {
			isReplayGainActive = false
			activePeak = null
			volume = DEFAULT_GAIN_DB
		}
	}

	fun resetGain() {
		replayGainMetadata = null
		isReplayGainActive = false
		activePeak = null
		volume = DEFAULT_GAIN_DB
	}

	override fun isActive(): Boolean {
		return super.isActive()
	}

	override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
		if (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT ||
			inputAudioFormat.encoding == C.ENCODING_PCM_32BIT ||
			inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
		) {
			return inputAudioFormat
		}
		throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
	}

	override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
		val target = finalVolume
		currentVolume = target
		rampStartVolume = target
		rampTargetVolume = target
		currentRampFrame = RAMP_FRAMES
	}

	override fun onReset() {
		currentVolume = -1f
		rampStartVolume = 1f
		rampTargetVolume = 1f
		currentRampFrame = RAMP_FRAMES
	}

	override fun queueInput(inputBuffer: ByteBuffer) {
		val limit = inputBuffer.limit()
		val outputBuffer = replaceOutputBuffer(limit - inputBuffer.position())

		inputBuffer.order(ByteOrder.LITTLE_ENDIAN)
		outputBuffer.order(ByteOrder.LITTLE_ENDIAN)

		val targetVolume = finalVolume

		if (currentVolume < 0f) {
			currentVolume = targetVolume
			rampStartVolume = targetVolume
			rampTargetVolume = targetVolume
			currentRampFrame = RAMP_FRAMES
		}

		if (abs(targetVolume - rampTargetVolume) > 0.0001f) {
			rampStartVolume = currentVolume
			rampTargetVolume = targetVolume
			currentRampFrame = 0
		}

		if (currentRampFrame >= RAMP_FRAMES &&
			abs(currentVolume - 1.0f) < 0.0001f &&
			abs(targetVolume - 1.0f) < 0.0001f
		) {
			outputBuffer.put(inputBuffer)
			outputBuffer.flip()
			return
		}

		val channelCount = inputAudioFormat.channelCount

		when (inputAudioFormat.encoding) {
			C.ENCODING_PCM_16BIT -> {
				val shortInput = inputBuffer.asShortBuffer()
				val shortOutput = outputBuffer.asShortBuffer()
				val sampleCount = shortInput.remaining()
				val frameCount = sampleCount / channelCount

				repeat(frameCount) {
					val gain = nextGainStep()
					repeat(channelCount) {
						val sample = shortInput.get()
						val scaled = (sample * gain)
							.toInt()
							.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
							.toShort()
						shortOutput.put(scaled)
					}
				}
				inputBuffer.position(inputBuffer.position() + shortInput.position() * 2)
				outputBuffer.position(outputBuffer.position() + shortOutput.position() * 2)
			}

			C.ENCODING_PCM_32BIT -> {
				val intInput = inputBuffer.asIntBuffer()
				val intOutput = outputBuffer.asIntBuffer()
				val sampleCount = intInput.remaining()
				val frameCount = sampleCount / channelCount

				repeat(frameCount) {
					val gain = nextGainStep()
					repeat(channelCount) {
						val sample = intInput.get()
						val scaled = (sample * gain)
							.toLong()
							.coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong())
							.toInt()
						intOutput.put(scaled)
					}
				}
				inputBuffer.position(inputBuffer.position() + intInput.position() * 4)
				outputBuffer.position(outputBuffer.position() + intOutput.position() * 4)
			}

			C.ENCODING_PCM_FLOAT -> {
				val floatInput = inputBuffer.asFloatBuffer()
				val floatOutput = outputBuffer.asFloatBuffer()
				val sampleCount = floatInput.remaining()
				val frameCount = sampleCount / channelCount

				repeat(frameCount) {
					val gain = nextGainStep()
					repeat(channelCount) {
						val sample = floatInput.get()
						val scaled = sample * gain
						floatOutput.put(scaled)
					}
				}
				inputBuffer.position(inputBuffer.position() + floatInput.position() * 4)
				outputBuffer.position(outputBuffer.position() + floatOutput.position() * 4)
			}

			else -> {
				throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
			}
		}
		outputBuffer.flip()
	}

	private fun nextGainStep(): Float {
		if (currentRampFrame < RAMP_FRAMES) {
			currentRampFrame++
			val progress = currentRampFrame.toFloat() / RAMP_FRAMES
			currentVolume = rampStartVolume + (rampTargetVolume - rampStartVolume) * progress
		} else {
			currentVolume = rampTargetVolume
		}
		return currentVolume
	}
}

