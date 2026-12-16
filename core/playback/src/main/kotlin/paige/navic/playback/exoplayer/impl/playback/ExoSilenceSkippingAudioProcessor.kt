/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.playback.exoplayer.impl.playback

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessor.StreamMetadata
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.min

@UnstableApi
class ExoSilenceSkippingAudioProcessor : BaseAudioProcessor() {
	private companion object {
		const val MINIMUM_SILENCE_DURATION_US = 100_000L
		const val SILENCE_RETENTION_RATIO = 0.2f
		const val MAX_SILENCE_TO_KEEP_DURATION_US = 2_000_000L
		const val MIN_VOLUME_TO_KEEP_PERCENTAGE = 10
		const val SILENCE_THRESHOLD_LEVEL = 1024f / 32768f

		const val STATE_NOISY = 0
		const val STATE_SHORTENING_SILENCE = 1

		const val FADE_OUT = 0
		const val MUTE = 1
		const val FADE_IN = 2
		const val DO_NOT_CHANGE_VOLUME = 3

		const val AVOID_TRUNCATION_FACTOR = 1000
	}

	private var bytesPerSample = 0
	private var bytesPerFrame = 0
	private var enabled = false
	private var state = STATE_NOISY
	private var skippedFrames = 0L

	private var outputSilenceFramesSinceNoise = 0

	private var maybeSilenceBuffer = ByteArray(0)
	private var maybeSilenceBufferStartIndex = 0
	private var maybeSilenceBufferContentsSize = 0
	private var contiguousOutputBuffer = ByteArray(0)

	fun setEnabled(enabled: Boolean) {
		this.enabled = enabled
	}

	fun getSkippedFrames(): Long = skippedFrames

	override fun onConfigure(
		inputAudioFormat: AudioProcessor.AudioFormat
	): AudioProcessor.AudioFormat {
		bytesPerSample = when (inputAudioFormat.encoding) {
			C.ENCODING_PCM_16BIT -> 2
			C.ENCODING_PCM_32BIT -> 4
			C.ENCODING_PCM_FLOAT -> 4
			else -> throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
		}
		if (inputAudioFormat.sampleRate == Format.NO_VALUE) return AudioProcessor.AudioFormat.NOT_SET
		return inputAudioFormat
	}

	override fun isActive(): Boolean = super.isActive() && enabled

	override fun queueInput(inputBuffer: ByteBuffer) {
		while (inputBuffer.hasRemaining() && !hasPendingOutput()) {
			when (state) {
				STATE_NOISY -> processNoisy(inputBuffer)
				STATE_SHORTENING_SILENCE -> shortenSilenceUntilNoise(inputBuffer)
				else -> error("unknown state $state")
			}
		}
	}

	override fun onQueueEndOfStream() {
		if (maybeSilenceBufferContentsSize > 0) {
			outputShortenedSilenceBuffer(shouldTransitionToNoisyState = true)
			outputSilenceFramesSinceNoise = 0
		}
	}

	override fun onFlush(streamMetadata: StreamMetadata) {
		if (isActive) {
			bytesPerFrame = inputAudioFormat.channelCount * bytesPerSample
			val maybeSilenceBufferSize = alignToBytePerFrameBoundary(
				durationUsToFrames(MINIMUM_SILENCE_DURATION_US) * bytesPerFrame / 2
			) * 2
			if (maybeSilenceBuffer.size != maybeSilenceBufferSize) {
				maybeSilenceBuffer = ByteArray(maybeSilenceBufferSize)
				contiguousOutputBuffer = ByteArray(maybeSilenceBufferSize)
			}
		}
		state = STATE_NOISY
		skippedFrames = 0
		outputSilenceFramesSinceNoise = 0
		maybeSilenceBufferStartIndex = 0
		maybeSilenceBufferContentsSize = 0
	}

	override fun onReset() {
		enabled = false
		maybeSilenceBuffer = ByteArray(0)
		contiguousOutputBuffer = ByteArray(0)
	}

	private fun processNoisy(inputBuffer: ByteBuffer) {
		val limit = inputBuffer.limit()

		inputBuffer.limit(min(limit, inputBuffer.position() + maybeSilenceBuffer.size))
		val noiseLimit = findNoiseLimit(inputBuffer)
		if (noiseLimit == inputBuffer.position()) {
			state = STATE_SHORTENING_SILENCE
		} else {
			inputBuffer.limit(min(noiseLimit, inputBuffer.capacity()))
			output(inputBuffer)
		}

		inputBuffer.limit(limit)
	}

	private fun shortenSilenceUntilNoise(inputBuffer: ByteBuffer) {
		check(maybeSilenceBufferStartIndex < maybeSilenceBuffer.size)

		val limit = inputBuffer.limit()
		val noisePosition = findNoisePosition(inputBuffer)
		val silenceInputSize = noisePosition - inputBuffer.position()

		val indexToWriteTo: Int
		val contiguousBufferRemaining: Int
		if (maybeSilenceBufferStartIndex + maybeSilenceBufferContentsSize < maybeSilenceBuffer.size) {
			contiguousBufferRemaining =
				maybeSilenceBuffer.size - (maybeSilenceBufferContentsSize + maybeSilenceBufferStartIndex)
			indexToWriteTo = maybeSilenceBufferStartIndex + maybeSilenceBufferContentsSize
		} else {
			val amountInUpperPartOfBuffer =
				maybeSilenceBuffer.size - maybeSilenceBufferStartIndex
			indexToWriteTo = maybeSilenceBufferContentsSize - amountInUpperPartOfBuffer
			contiguousBufferRemaining = maybeSilenceBufferStartIndex - indexToWriteTo
		}

		val noiseFound = noisePosition < limit
		val bytesOfInput = min(silenceInputSize, contiguousBufferRemaining)
		inputBuffer.limit(inputBuffer.position() + bytesOfInput)
		inputBuffer.get(maybeSilenceBuffer, indexToWriteTo, bytesOfInput)
		maybeSilenceBufferContentsSize += bytesOfInput

		check(maybeSilenceBufferContentsSize <= maybeSilenceBuffer.size)

		val shouldTransitionToNoisyState =
			noiseFound && silenceInputSize < contiguousBufferRemaining

		outputShortenedSilenceBuffer(shouldTransitionToNoisyState)

		if (shouldTransitionToNoisyState) {
			state = STATE_NOISY
			outputSilenceFramesSinceNoise = 0
		}

		inputBuffer.limit(limit)
	}

	private fun outputShortenedSilenceBuffer(shouldTransitionToNoisyState: Boolean) {
		val sizeBeforeOutput = maybeSilenceBufferContentsSize
		val bytesToOutput: Int
		val volumeChangeType: Int
		val bytesConsumed: Int

		if (maybeSilenceBufferContentsSize == maybeSilenceBuffer.size ||
			shouldTransitionToNoisyState
		) {
			when {
				outputSilenceFramesSinceNoise == 0 -> {
					if (shouldTransitionToNoisyState) {
						volumeChangeType = DO_NOT_CHANGE_VOLUME
						bytesToOutput = maybeSilenceBufferContentsSize
						outputSilence(bytesToOutput, volumeChangeType)
						bytesConsumed = bytesToOutput
					} else {
						check(maybeSilenceBufferContentsSize >= maybeSilenceBuffer.size / 2)
						volumeChangeType = FADE_OUT
						bytesToOutput = maybeSilenceBuffer.size / 2
						outputSilence(bytesToOutput, volumeChangeType)
						bytesConsumed = bytesToOutput
					}
				}

				shouldTransitionToNoisyState -> {
					volumeChangeType = FADE_IN

					val bytesRemainingAfterOutputtingHalfMin =
						maybeSilenceBufferContentsSize - maybeSilenceBuffer.size / 2

					bytesConsumed =
						bytesRemainingAfterOutputtingHalfMin + maybeSilenceBuffer.size / 2
					val shortenedSilenceLength =
						calculateShortenedSilenceLength(bytesRemainingAfterOutputtingHalfMin)

					bytesToOutput = maybeSilenceBuffer.size / 2 + shortenedSilenceLength
					outputSilence(bytesToOutput, volumeChangeType)
				}

				else -> {
					volumeChangeType = MUTE
					bytesConsumed = maybeSilenceBufferContentsSize - maybeSilenceBuffer.size / 2

					bytesToOutput = calculateShortenedSilenceLength(bytesConsumed)
					outputSilence(bytesToOutput, volumeChangeType)
				}
			}

			check(bytesConsumed % bytesPerFrame == 0) {
				"bytesConsumed is not aligned to frame size: $bytesConsumed"
			}
			check(sizeBeforeOutput >= bytesToOutput)

			maybeSilenceBufferContentsSize -= bytesConsumed
			maybeSilenceBufferStartIndex += bytesConsumed
			maybeSilenceBufferStartIndex %= maybeSilenceBuffer.size

			outputSilenceFramesSinceNoise += bytesToOutput / bytesPerFrame
			skippedFrames += (bytesConsumed - bytesToOutput) / bytesPerFrame
		}
	}

	private fun calculateShortenedSilenceLength(silenceToShortenBytes: Int): Int {
		val bytesNeededToReachMax =
			(durationUsToFrames(MAX_SILENCE_TO_KEEP_DURATION_US) - outputSilenceFramesSinceNoise) *
				bytesPerFrame - maybeSilenceBuffer.size / 2

		check(bytesNeededToReachMax >= 0)

		return alignToBytePerFrameBoundary(
			min(
				silenceToShortenBytes * SILENCE_RETENTION_RATIO + .5f,
				bytesNeededToReachMax.toFloat()
			)
		)
	}

	private fun alignToBytePerFrameBoundary(value: Int): Int =
		(value / bytesPerFrame) * bytesPerFrame

	private fun alignToBytePerFrameBoundary(value: Float): Int =
		alignToBytePerFrameBoundary(value.toInt())

	private fun outputRange(data: ByteArray, size: Int, volumeChangeType: Int) {
		require(size % bytesPerFrame == 0) { "byteOutput size is not aligned to frame size $size" }

		val outputBuffer = replaceOutputBuffer(size)
		outputBuffer.put(data, 0, size).flip()
		modifyVolume(outputBuffer, size, volumeChangeType)
	}

	private fun outputSilence(sizeToOutput: Int, volumeChangeType: Int) {
		if (sizeToOutput == 0) return

		require(maybeSilenceBufferContentsSize >= sizeToOutput)
		require(sizeToOutput % bytesPerFrame == 0) {
			"sizeToOutput is not aligned to frame size: $sizeToOutput"
		}
		check(maybeSilenceBufferStartIndex < maybeSilenceBuffer.size)

		val bufferSize = maybeSilenceBuffer.size
		val start = maybeSilenceBufferStartIndex
		val contents = maybeSilenceBufferContentsSize

		if (volumeChangeType == FADE_IN) {
			if (start + contents <= bufferSize) {
				System.arraycopy(
					maybeSilenceBuffer, start + contents - sizeToOutput,
					contiguousOutputBuffer, 0, sizeToOutput
				)
			} else {
				val sizeInUpperPartOfArray = bufferSize - start
				val sizeInLowerPartOfArray = contents - sizeInUpperPartOfArray
				if (sizeInLowerPartOfArray >= sizeToOutput) {
					System.arraycopy(
						maybeSilenceBuffer, sizeInLowerPartOfArray - sizeToOutput,
						contiguousOutputBuffer, 0, sizeToOutput
					)
				} else {
					val sizeToOutputInUpperPart = sizeToOutput - sizeInLowerPartOfArray
					System.arraycopy(
						maybeSilenceBuffer, bufferSize - sizeToOutputInUpperPart,
						contiguousOutputBuffer, 0, sizeToOutputInUpperPart
					)
					System.arraycopy(
						maybeSilenceBuffer, 0,
						contiguousOutputBuffer, sizeToOutputInUpperPart, sizeInLowerPartOfArray
					)
				}
			}
		} else {
			if (start + sizeToOutput <= bufferSize) {
				System.arraycopy(
					maybeSilenceBuffer, start,
					contiguousOutputBuffer, 0, sizeToOutput
				)
			} else {
				val sizeToCopyInUpperPartOfArray = bufferSize - start
				System.arraycopy(
					maybeSilenceBuffer, start,
					contiguousOutputBuffer, 0, sizeToCopyInUpperPartOfArray
				)
				System.arraycopy(
					maybeSilenceBuffer, 0,
					contiguousOutputBuffer, sizeToCopyInUpperPartOfArray,
					sizeToOutput - sizeToCopyInUpperPartOfArray
				)
			}
		}

		outputRange(contiguousOutputBuffer, sizeToOutput, volumeChangeType)
	}

	private fun modifyVolume(
		sampleBuffer: ByteBuffer,
		size: Int,
		volumeChangeType: Int
	) {
		if (volumeChangeType == DO_NOT_CHANGE_VOLUME) return

		val lastFrameIdx = (size / bytesPerFrame) - 1
		val isFloat = inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
		var index = 0
		while (index < size) {
			val frameIdx = index / bytesPerFrame
			val volumeModificationPercentage = when (volumeChangeType) {
				FADE_OUT -> calculateFadeOutPercentage(frameIdx, lastFrameIdx)
				FADE_IN -> calculateFadeInPercentage(frameIdx, lastFrameIdx)
				else -> MIN_VOLUME_TO_KEEP_PERCENTAGE
			}
			when {
				isFloat -> {
					sampleBuffer.putFloat(
						index,
						sampleBuffer.getFloat(index) * volumeModificationPercentage / 100f
					)
				}

				inputAudioFormat.encoding == C.ENCODING_PCM_32BIT -> {
					val sample = sampleBuffer.getInt(index)
					val scaled = sample.toLong() * volumeModificationPercentage / 100L
					sampleBuffer.putInt(
						index,
						scaled.coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt()
					)
				}

				else -> {
					val sample = sampleBuffer.getShort(index).toInt()
					val scaled = (sample * volumeModificationPercentage) / 100
					sampleBuffer.putShort(
						index,
						scaled.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
					)
				}
			}
			index += bytesPerSample
		}
	}

	private fun calculateFadeOutPercentage(value: Int, max: Int): Int {
		if (max == 0) return MIN_VOLUME_TO_KEEP_PERCENTAGE
		return (MIN_VOLUME_TO_KEEP_PERCENTAGE - 100) *
			((AVOID_TRUNCATION_FACTOR * value) / max) / AVOID_TRUNCATION_FACTOR + 100
	}

	private fun calculateFadeInPercentage(value: Int, max: Int): Int {
		if (max == 0) return 100
		return MIN_VOLUME_TO_KEEP_PERCENTAGE +
			(100 - MIN_VOLUME_TO_KEEP_PERCENTAGE) *
			(AVOID_TRUNCATION_FACTOR * value / max) / AVOID_TRUNCATION_FACTOR
	}

	private fun output(data: ByteBuffer) {
		replaceOutputBuffer(data.remaining()).put(data).flip()
	}

	private fun durationUsToFrames(durationUs: Long): Int =
		(durationUs * inputAudioFormat.sampleRate / C.MICROS_PER_SECOND).toInt()

	private fun findNoisePosition(buffer: ByteBuffer): Int {
		var frameStart = buffer.position()
		while (frameStart + bytesPerFrame <= buffer.limit()) {
			if (frameIsNoise(buffer, frameStart)) return frameStart
			frameStart += bytesPerFrame
		}
		return buffer.limit()
	}

	private fun findNoiseLimit(buffer: ByteBuffer): Int {
		var frameStart = buffer.limit() - bytesPerFrame
		while (frameStart >= buffer.position()) {
			if (frameIsNoise(buffer, frameStart)) return frameStart + bytesPerFrame
			frameStart -= bytesPerFrame
		}
		return buffer.position()
	}

	private fun frameIsNoise(buffer: ByteBuffer, frameStart: Int): Boolean {
		val channelCount = inputAudioFormat.channelCount
		for (channel in 0 until channelCount) {
			val index = frameStart + channel * bytesPerSample
			val sample = when (inputAudioFormat.encoding) {
				C.ENCODING_PCM_FLOAT -> buffer.getFloat(index)
				C.ENCODING_PCM_32BIT -> buffer.getInt(index) / 2.1474836E9f
				else -> buffer.getShort(index) / 32768f
			}
			if (abs(sample) > SILENCE_THRESHOLD_LEVEL) return true
		}
		return false
	}
}
