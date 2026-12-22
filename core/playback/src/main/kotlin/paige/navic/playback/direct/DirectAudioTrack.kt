/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.playback.direct

import android.content.AttributionSource
import android.os.Parcel
import java.nio.ByteBuffer

// native audio_format_t / audio_channel_mask_t / audio_stream_type_t values
object DirectAudioTrackFormat {
	const val PCM_16_BIT = 1
	const val PCM_32_BIT = 3
	const val PCM_8_24_BIT = 4

	const val STREAM_MUSIC = 3
	const val OUTPUT_FLAG_DIRECT = 0x1
	const val CHANNEL_OUT_STEREO = 3
}

internal object DirectAudioTrackNative {
	init {
		System.loadLibrary("directat")
	}

	external fun nativeOpen(
		sampleRate: Int,
		channelMask: Int,
		encoding: Int,
		streamType: Int,
		flags: Int,
		frameCount: Int,
		parcel: Parcel
	): Long

	external fun nativeWrite(handle: Long, buffer: ByteBuffer, offset: Int, size: Int): Long
	external fun nativeStart(handle: Long): Int
	external fun nativePause(handle: Long): Int
	external fun nativeStop(handle: Long): Int
	external fun nativeFlush(handle: Long): Int
	external fun nativeSetVolume(handle: Long, volume: Float): Int
	external fun nativeGetPositionFrames(handle: Long): Int
	external fun nativeGetLatencyMs(handle: Long): Int
	external fun nativeGetBufferSizeInFrames(handle: Long): Long
	external fun nativeRelease(handle: Long)
}

class DirectAudioTrack private constructor(
	private var handle: Long,
	val sampleRate: Int
) : AutoCloseable {
	fun write(buffer: ByteBuffer): Long {
		val h = handle
		if (h == 0L || !buffer.isDirect) return -22
		return DirectAudioTrackNative.nativeWrite(h, buffer, buffer.position(), buffer.remaining())
	}

	fun start(): Int = withHandle { DirectAudioTrackNative.nativeStart(it) }
	fun pause(): Int = withHandle { DirectAudioTrackNative.nativePause(it) }
	fun stop(): Int = withHandle { DirectAudioTrackNative.nativeStop(it) }
	fun flush(): Int = withHandle { DirectAudioTrackNative.nativeFlush(it) }
	fun setVolume(volume: Float): Int =
		withHandle { DirectAudioTrackNative.nativeSetVolume(it, volume) }

	fun positionFrames(): Int = withHandle { DirectAudioTrackNative.nativeGetPositionFrames(it) }
	fun latencyMs(): Int = withHandle { DirectAudioTrackNative.nativeGetLatencyMs(it) }
	fun bufferSizeInFrames(): Long =
		withHandle { DirectAudioTrackNative.nativeGetBufferSizeInFrames(it) }

	override fun close() {
		val h = handle
		handle = 0L
		if (h != 0L) DirectAudioTrackNative.nativeRelease(h)
	}

	private inline fun <T> withHandle(block: (Long) -> T): T = block(handle)

	companion object {
		fun open(
			sampleRate: Int,
			encoding: Int,
			attributionSource: AttributionSource,
			flags: Int = DirectAudioTrackFormat.OUTPUT_FLAG_DIRECT,
			channelMask: Int = DirectAudioTrackFormat.CHANNEL_OUT_STEREO,
			streamType: Int = DirectAudioTrackFormat.STREAM_MUSIC,
			frameCount: Int = (sampleRate / 50).coerceAtLeast(1024)
		): DirectAudioTrack? {
			val parcel = Parcel.obtain()
			val handle: Long
			try {
				attributionSource.writeToParcel(parcel, 0)
				parcel.setDataPosition(0)
				handle = DirectAudioTrackNative.nativeOpen(
					sampleRate, channelMask, encoding, streamType, flags, frameCount, parcel
				)
			} finally {
				parcel.recycle()
			}
			return if (handle != 0L) DirectAudioTrack(handle, sampleRate) else null
		}
	}
}
