/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

@file:OptIn(UnstableApi::class)

package paige.navic.playback.direct

import android.media.AudioDeviceInfo
import androidx.annotation.Nullable
import androidx.media3.common.C
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.util.ListenerSet
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioOutput
import androidx.media3.exoplayer.audio.AudioOutputProvider
import paige.navic.core.common.util.Logger
import java.nio.ByteBuffer

internal class DirectAudioOutput(
	private val track: DirectAudioTrack,
	private val config: AudioOutputProvider.OutputConfig
) : AudioOutput {
	private val listeners = ListenerSet<AudioOutput.Listener>(Thread.currentThread())
	private val bytesPerFrame = if (config.encoding == C.ENCODING_PCM_16BIT) 4 else 8
	private var released = false
	private var hasBeenStopped = false
	private var lastRawPosition = 0
	private var basePositionFrames = 0L
	private var hasPosition = false

	override fun addListener(listener: AudioOutput.Listener) {
		listeners.add(listener)
	}

	override fun removeListener(listener: AudioOutput.Listener) {
		listeners.remove(listener)
	}

	override fun play() {
		if (hasBeenStopped) return
		val rc = track.start()
		if (rc != 0) Logger.w(TAG, "start failed rc=$rc")
	}

	override fun pause() {
		track.pause()
	}

	override fun write(
		buffer: ByteBuffer,
		encodedAccessUnitCount: Int,
		presentationTimeUs: Long
	): Boolean {
		if (released) throw AudioOutput.WriteException(-22, false)
		val start = buffer.position()
		val remaining = buffer.remaining()
		if (remaining == 0) return true
		val written = track.write(buffer)
		if (written == -11L) {
			// WOULD_BLOCK: track not started yet or buffer full; retry on next render pass
			return false
		}
		if (written < 0) {
			val error = written.toInt()
			val recoverable = error == -32 || error == -6
			Logger.w(TAG, "write error=$error recoverable=$recoverable")
			throw AudioOutput.WriteException(error, recoverable)
		}
		if (written > 0) buffer.position(start + written.toInt())
		return written == remaining.toLong()
	}

	override fun flush() {
		track.flush()
		hasBeenStopped = false
		lastRawPosition = 0
		basePositionFrames = 0
		hasPosition = false
	}

	override fun stop() {
		if (hasBeenStopped) return
		hasBeenStopped = true
		track.stop()
	}

	override fun release() {
		if (released) return
		released = true
		track.stop()
		track.flush()
		track.close()
		listeners.sendEvent(AudioOutput.Listener::onReleased)
		listeners.release()
	}

	override fun setVolume(volume: Float) {
		val rc = track.setVolume(volume)
		if (rc != 0) Logger.w(TAG, "setVolume failed rc=$rc")
	}

	override fun isOffloadedPlayback(): Boolean = false

	override fun getAudioSessionId(): Int =
		if (config.audioSessionId == C.AUDIO_SESSION_ID_UNSET) C.AUDIO_SESSION_ID_UNSET
		else config.audioSessionId

	override fun getSampleRate(): Int = config.sampleRate

	override fun getBufferSizeInFrames(): Long {
		val nativeFrames = track.bufferSizeInFrames()
		return if (nativeFrames > 0) nativeFrames else (config.bufferSize / bytesPerFrame).toLong()
	}

	override fun getPositionUs(): Long {
		val raw = track.positionFrames()
		if (raw >= 0) {
			if (!hasPosition) {
				hasPosition = true
				lastRawPosition = raw
			}
			var delta = (raw - lastRawPosition).toLong()
			if (delta < 0) delta += (1L shl 32)
			basePositionFrames += delta
			lastRawPosition = raw
		}
		return basePositionFrames * C.MICROS_PER_SECOND / config.sampleRate
	}

	override fun getPlaybackParameters(): PlaybackParameters = PlaybackParameters.DEFAULT

	override fun isStalled(): Boolean = false

	override fun setPlaybackParameters(playbackParams: PlaybackParameters) {
		// playback speed isn't supported on the direct pcm path
	}

	override fun setOffloadDelayPadding(delayInFrames: Int, paddingInFrames: Int) {
		// not offload
	}

	override fun setOffloadEndOfStream() {
		// not offload
	}

	override fun attachAuxEffect(effectId: Int) {
		// not supported
	}

	override fun setAuxEffectSendLevel(level: Float) {
		// not supported
	}

	override fun setPreferredDevice(@Nullable preferredDevice: AudioDeviceInfo?) {
		// usb route is chosen by direct_pcm policy
	}

	private companion object {
		const val TAG = "DirectAudioOutput"
	}
}
