/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.playback.crossfade

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaDataSource
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import java.io.IOException
import java.nio.ByteOrder
import kotlin.math.min

data class PcmSegment(
	val samples: FloatArray,
	val sampleRate: Int,
	val startMs: Long
) {
	override fun equals(other: Any?): Boolean {
		if (this === other) return true
		if (javaClass != other?.javaClass) return false

		other as PcmSegment

		if (sampleRate != other.sampleRate) return false
		if (startMs != other.startMs) return false
		if (!samples.contentEquals(other.samples)) return false

		return true
	}

	override fun hashCode(): Int {
		var result = sampleRate
		result = 31 * result + startMs.hashCode()
		result = 31 * result + samples.contentHashCode()
		return result
	}
}

@OptIn(UnstableApi::class)
private class NavicMediaDataSource(
	private val dataSourceFactory: DataSource.Factory,
	private val uri: Uri
) : MediaDataSource() {
	private var dataSource: DataSource? = null
	private var currentPosition = -1L
	private var totalLength = C_LENGTH_UNSET

	override fun getSize(): Long {
		if (totalLength == C_LENGTH_UNSET) {
			runCatching { openAt(0L) }
		}
		return if (totalLength == C_LENGTH_UNSET) -1L else totalLength
	}

	override fun readAt(position: Long, buffer: ByteArray, offset: Int, length: Int): Int {
		if (position < 0 || length == 0) return if (length == 0) 0 else -1
		if (dataSource == null || position != currentPosition) {
			runCatching { openAt(position) }.onFailure { return -1 }
		}
		val source = dataSource ?: return -1
		var totalRead = 0
		while (totalRead < length) {
			val read = try {
				source.read(buffer, offset + totalRead, length - totalRead)
			} catch (_: IOException) {
				return if (totalRead > 0) totalRead else -1
			}
			if (read <= 0) break
			totalRead += read
			currentPosition += read
		}
		return if (totalRead > 0) totalRead else -1
	}

	override fun close() {
		closeSource()
	}

	private fun openAt(position: Long) {
		closeSource()
		val source = dataSourceFactory.createDataSource()
		val dataSpec = DataSpec.Builder()
			.setUri(uri)
			.setPosition(position)
			.build()
		val length = source.open(dataSpec)
		dataSource = source
		currentPosition = position
		if (position == 0L && length != C_LENGTH_UNSET) {
			totalLength = length
		}
	}

	private fun closeSource() {
		runCatching { dataSource?.close() }
		dataSource = null
		currentPosition = -1L
	}

	private companion object {
		const val C_LENGTH_UNSET = -1L
	}
}

@OptIn(UnstableApi::class)
object CrossfadePcmDecoder {
	fun analyze(
		dataSourceFactory: DataSource.Factory,
		uri: Uri,
		mediaId: String,
		durationMs: Long
	): TrackAnalysis? {
		if (durationMs <= 0) return null
		if (mediaId.startsWith("radio_")) return null
		val head = decodeSegment(
			dataSourceFactory = dataSourceFactory,
			uri = uri,
			startMs = 0L,
			durationMs = min(durationMs, CLIP_WINDOW_MS)
		) ?: return null
		val tailStartMs = (durationMs - CLIP_WINDOW_MS).coerceAtLeast(0L)
		val tail = if (tailStartMs > 0L) {
			decodeSegment(
				dataSourceFactory = dataSourceFactory,
				uri = uri,
				startMs = tailStartMs,
				durationMs = durationMs - tailStartMs
			)
		} else {
			head
		} ?: PcmSegment(FloatArray(0), head.sampleRate, tailStartMs)
		return CrossfadeDsp.analyzeTrack(
			headPcm = head.samples,
			headSampleRate = head.sampleRate,
			tailPcm = tail.samples,
			tailSampleRate = tail.sampleRate,
			durationMs = durationMs,
			tailStartMs = if (tailStartMs > 0L) tailStartMs else 0L
		)
	}

	private fun decodeSegment(
		dataSourceFactory: DataSource.Factory,
		uri: Uri,
		startMs: Long,
		durationMs: Long
	): PcmSegment? {
		val mediaDataSource = NavicMediaDataSource(dataSourceFactory, uri)
		val extractor = MediaExtractor()
		var codec: MediaCodec? = null
		try {
			extractor.setDataSource(mediaDataSource)
			var trackIndex = -1
			var format: MediaFormat? = null
			for (index in 0 until extractor.trackCount) {
				val candidate = extractor.getTrackFormat(index)
				val mime = candidate.getString(MediaFormat.KEY_MIME)
				if (mime?.startsWith("audio/") == true) {
					trackIndex = index
					format = candidate
					break
				}
			}
			if (trackIndex < 0 || format == null) return null
			extractor.selectTrack(trackIndex)
			val mime = format.getString(MediaFormat.KEY_MIME) ?: return null
			val decoder = MediaCodec.createDecoderByType(mime)
			codec = decoder
			decoder.configure(format, null, null, 0)
			decoder.start()

			val targetStartUs = startMs * 1_000L
			val targetEndUs = targetStartUs + durationMs * 1_000L
			if (startMs > 0L) {
				extractor.seekTo(targetStartUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
			}

			var sampleRate = format.optInt(MediaFormat.KEY_SAMPLE_RATE, 44_100)
			var channelCount = format.optInt(MediaFormat.KEY_CHANNEL_COUNT, 2)
			var pcmEncoding =
				format.optInt(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
			val samples = FloatBuilder()
			val bufferInfo = MediaCodec.BufferInfo()
			var inputDone = false
			var outputDone = false
			var stopAfterBuffer = false
			while (!outputDone) {
				if (!inputDone) {
					val inputIndex = decoder.dequeueInputBuffer(10_000L)
					if (inputIndex >= 0) {
						val inputBuffer = decoder.getInputBuffer(inputIndex)
						if (inputBuffer == null) {
							inputDone = true
						} else {
							inputBuffer.clear()
							val sampleSize = extractor.readSampleData(inputBuffer, 0)
							if (sampleSize < 0) {
								decoder.queueInputBuffer(
									inputIndex,
									0,
									0,
									0,
									MediaCodec.BUFFER_FLAG_END_OF_STREAM
								)
								inputDone = true
							} else {
								val presentationTimeUs = extractor.sampleTime
								decoder.queueInputBuffer(
									inputIndex,
									0,
									sampleSize,
									presentationTimeUs,
									0
								)
								extractor.advance()
							}
						}
					}
				}

				val outputIndex = decoder.dequeueOutputBuffer(bufferInfo, 10_000L)
				when {
					outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
						val outputFormat = decoder.outputFormat
						sampleRate = outputFormat.optInt(MediaFormat.KEY_SAMPLE_RATE, sampleRate)
						channelCount =
							outputFormat.optInt(MediaFormat.KEY_CHANNEL_COUNT, channelCount)
						pcmEncoding = outputFormat.optInt(MediaFormat.KEY_PCM_ENCODING, pcmEncoding)
					}

					outputIndex >= 0 -> {
						val outputBuffer = decoder.getOutputBuffer(outputIndex)
						if (outputBuffer != null && bufferInfo.size > 0 && channelCount > 0) {
							outputBuffer.order(ByteOrder.LITTLE_ENDIAN)
							outputBuffer.position(bufferInfo.offset)
							outputBuffer.limit(bufferInfo.offset + bufferInfo.size)
							val bytesPerSample =
								if (pcmEncoding == AudioFormat.ENCODING_PCM_FLOAT) 4 else 2
							val frameCount = bufferInfo.size / (bytesPerSample * channelCount)
							if (frameCount > 0) {
								val presentationTimeUs = bufferInfo.presentationTimeUs
								val startFrame = if (presentationTimeUs < targetStartUs) {
									((targetStartUs - presentationTimeUs) * sampleRate / 1_000_000L)
										.toInt()
										.coerceAtLeast(0)
								} else {
									0
								}
								val endFrame = if (targetEndUs > presentationTimeUs) {
									((targetEndUs - presentationTimeUs) * sampleRate / 1_000_000L)
										.toInt()
										.coerceIn(0, frameCount)
								} else {
									0
								}
								val baseOffset = bufferInfo.offset
								for (frame in startFrame until endFrame) {
									var mono = 0f
									for (channel in 0 until channelCount) {
										val byteOffset = baseOffset +
											(frame * channelCount + channel) * bytesPerSample
										val sample =
											if (pcmEncoding == AudioFormat.ENCODING_PCM_FLOAT) {
												outputBuffer.getFloat(byteOffset)
											} else {
												outputBuffer.getShort(byteOffset) / 32_768f
											}
										mono += sample
									}
									samples += mono / channelCount
								}
								val bufferEndUs = presentationTimeUs +
									frameCount * 1_000_000L / sampleRate
								if (bufferEndUs >= targetEndUs) {
									stopAfterBuffer = true
								}
							}
						}
						decoder.releaseOutputBuffer(outputIndex, false)
						if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0 ||
							stopAfterBuffer
						) {
							outputDone = true
						}
					}
				}
			}
			return PcmSegment(samples.toArray(), sampleRate, startMs)
		} catch (_: Throwable) {
			return null
		} finally {
			runCatching { codec?.stop() }
			runCatching { codec?.release() }
			runCatching { extractor.release() }
			runCatching { mediaDataSource.close() }
		}
	}

	private const val CLIP_WINDOW_MS = 20_000L

	private fun MediaFormat.optInt(key: String, defaultValue: Int): Int {
		return if (containsKey(key)) runCatching { getInteger(key) }.getOrDefault(defaultValue) else defaultValue
	}

	private class FloatBuilder(initialCapacity: Int = 4096) {
		private var data = FloatArray(initialCapacity)
		private var size = 0

		operator fun plusAssign(value: Float) {
			if (size == data.size) {
				data = data.copyOf(data.size * 2)
			}
			data[size++] = value
		}

		fun toArray(): FloatArray = data.copyOf(size)
	}
}
