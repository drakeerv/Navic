/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

@file:OptIn(UnstableApi::class)

package paige.navic.playback.direct

import android.Manifest
import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioMixerAttributes
import android.os.Build
import androidx.annotation.RequiresPermission
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.audio.AudioOutput
import androidx.media3.exoplayer.audio.AudioOutputProvider
import androidx.media3.exoplayer.audio.AudioTrackAudioOutputProvider
import paige.navic.core.common.util.Logger
import kotlin.math.max

class DirectAudioOutputProvider(
	private val context: Context,
	private val enabled: Boolean
) : AudioOutputProvider {
	private val audioManager = context.getSystemService(AudioManager::class.java)
	private val fallback = AudioTrackAudioOutputProvider.Builder(context).build()

	private val directRates = setOf(44100, 48000, 96000, 192000, 384000)

	private val usbAttributes = android.media.AudioAttributes.Builder()
		.setUsage(android.media.AudioAttributes.USAGE_MEDIA)
		.setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC)
		.build()
	private var mixerDeviceId = -1
	private var mixerRate = -1
	private var mixerEncoding = -1

	@RequiresPermission(Manifest.permission.MODIFY_AUDIO_SETTINGS)
	private fun configureMixer(config: AudioOutputProvider.OutputConfig): Boolean {
		val device = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull {
			it.type == AudioDeviceInfo.TYPE_USB_DEVICE || it.type == AudioDeviceInfo.TYPE_USB_HEADSET
		} ?: return false
		val encoding = when (config.encoding) {
			C.ENCODING_PCM_32BIT -> AudioFormat.ENCODING_PCM_32BIT
			C.ENCODING_PCM_16BIT -> AudioFormat.ENCODING_PCM_16BIT
			else -> return false
		}
		if (mixerDeviceId == device.id && mixerRate == config.sampleRate && mixerEncoding == encoding) {
			return true
		}
		val supported = audioManager.getSupportedMixerAttributes(device)
		val mixer = supported.firstOrNull {
			it.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_DEFAULT &&
				it.format.sampleRate == config.sampleRate &&
				it.format.encoding == encoding &&
				it.format.channelMask == AudioFormat.CHANNEL_OUT_STEREO
		}
		if (mixer == null) {
			Logger.w(TAG, "no preferred mixer attrs for ${config.sampleRate}/$encoding")
			return false
		}
		val ok = audioManager.setPreferredMixerAttributes(usbAttributes, device, mixer)
		Logger.i(
			TAG,
			"preferred mixer ${device.productName} ${config.sampleRate}Hz/$encoding -> $ok"
		)
		if (ok) {
			mixerDeviceId = device.id
			mixerRate = config.sampleRate
			mixerEncoding = encoding
		}
		return ok
	}

	@RequiresPermission(Manifest.permission.MODIFY_AUDIO_SETTINGS)
	private fun clearMixer() {
		if (mixerDeviceId == -1) return
		val device = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
			.firstOrNull { it.id == mixerDeviceId }
		if (device != null) {
			audioManager.clearPreferredMixerAttributes(usbAttributes, device)
		}
		mixerDeviceId = -1
		mixerRate = -1
		mixerEncoding = -1
	}

	private fun hasUsbOutput(): Boolean =
		audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any {
			it.type == AudioDeviceInfo.TYPE_USB_DEVICE || it.type == AudioDeviceInfo.TYPE_USB_HEADSET
		}

	private fun isDirectEligible(formatConfig: AudioOutputProvider.FormatConfig): Boolean {
		if (!enabled || Build.VERSION.SDK_INT != 36 || !hasUsbOutput()) return false
		val format = formatConfig.format
		if (format.sampleMimeType != MimeTypes.AUDIO_RAW) return false
		if (format.channelCount != 2) return false
		if (format.sampleRate !in directRates) return false
		if (format.pcmEncoding != C.ENCODING_PCM_32BIT && format.pcmEncoding != C.ENCODING_PCM_16BIT) {
			return false
		}
		if (formatConfig.enableOffload || formatConfig.enableTunneling ||
			formatConfig.enablePlaybackParameters
		) return false
		if (formatConfig.audioAttributes.usage != C.USAGE_MEDIA ||
			formatConfig.audioAttributes.contentType != C.AUDIO_CONTENT_TYPE_MUSIC
		) return false
		return Build.VERSION.SDK_INT >= 31
	}

	private fun isDirectConfig(config: AudioOutputProvider.OutputConfig): Boolean {
		if (!enabled || Build.VERSION.SDK_INT != 36 || !hasUsbOutput()) return false
		if (config.isOffload || config.isTunneling || config.usePlaybackParameters) return false
		if (config.channelMask != AudioFormat.CHANNEL_OUT_STEREO) return false
		if (config.sampleRate !in directRates) return false
		if (config.encoding != C.ENCODING_PCM_32BIT && config.encoding != C.ENCODING_PCM_16BIT) {
			return false
		}
		if (config.audioAttributes.usage != C.USAGE_MEDIA ||
			config.audioAttributes.contentType != C.AUDIO_CONTENT_TYPE_MUSIC
		) return false
		return Build.VERSION.SDK_INT >= 31
	}

	override fun getFormatSupport(formatConfig: AudioOutputProvider.FormatConfig): AudioOutputProvider.FormatSupport {
		if (isDirectEligible(formatConfig)) {
			return AudioOutputProvider.FormatSupport.Builder()
				.setFormatSupportLevel(AudioOutputProvider.FORMAT_SUPPORTED_DIRECTLY)
				.build()
		}
		return fallback.getFormatSupport(formatConfig)
	}

	override fun getOutputConfig(formatConfig: AudioOutputProvider.FormatConfig): AudioOutputProvider.OutputConfig {
		if (isDirectEligible(formatConfig)) {
			val format = formatConfig.format
			val frameSize = Util.getPcmFrameSize(format.pcmEncoding, format.channelCount)
			val bufferSize = if (formatConfig.preferredBufferSize != C.LENGTH_UNSET) {
				formatConfig.preferredBufferSize
			} else {
				max(4096, (format.sampleRate / 10) * frameSize)
			}
			return AudioOutputProvider.OutputConfig.Builder()
				.setEncoding(format.pcmEncoding)
				.setSampleRate(format.sampleRate)
				.setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
				.setIsTunneling(false)
				.setIsOffload(false)
				.setBufferSize(bufferSize)
				.setAudioAttributes(formatConfig.audioAttributes)
				.setAudioSessionId(formatConfig.audioSessionId)
				.setVirtualDeviceId(formatConfig.virtualDeviceId)
				.setUsePlaybackParameters(false)
				.setUseOffloadGapless(false)
				.build()
		}
		return fallback.getOutputConfig(formatConfig)
	}

	override fun getAudioOutput(config: AudioOutputProvider.OutputConfig): AudioOutput {
		if (isDirectConfig(config)) {
			val encoding = when (config.encoding) {
				C.ENCODING_PCM_32BIT -> DirectAudioTrackFormat.PCM_32_BIT
				C.ENCODING_PCM_16BIT -> DirectAudioTrackFormat.PCM_16_BIT
				else -> -1
			}
			if (encoding != -1 && Build.VERSION.SDK_INT >= 31) {
				if (!configureMixer(config)) {
					clearMixer()
					return fallback.getAudioOutput(config)
				}
				val frameSize = if (encoding == DirectAudioTrackFormat.PCM_32_BIT) 8 else 4
				val frameCount = max(config.bufferSize / frameSize, config.sampleRate / 50)
				val track = DirectAudioTrack.open(
					sampleRate = config.sampleRate,
					encoding = encoding,
					attributionSource = context.attributionSource,
					flags = DirectAudioTrackFormat.OUTPUT_FLAG_DIRECT,
					channelMask = DirectAudioTrackFormat.CHANNEL_OUT_STEREO,
					streamType = DirectAudioTrackFormat.STREAM_MUSIC,
					frameCount = frameCount
				)
				if (track != null) {
					Logger.i(
						TAG,
						"direct track opened rate=${config.sampleRate} encoding=${config.encoding} " +
							"frames=$frameCount"
					)
					return DirectAudioOutput(track, config)
				}
				Logger.w(TAG, "direct track failed, falling back to AudioTrack")
			}
		}
		clearMixer()
		return fallback.getAudioOutput(config)
	}

	@RequiresPermission(Manifest.permission.MODIFY_AUDIO_SETTINGS)
	override fun release() {
		clearMixer()
		fallback.release()
	}

	override fun addListener(listener: AudioOutputProvider.Listener) {
		fallback.addListener(listener)
	}

	override fun removeListener(listener: AudioOutputProvider.Listener) {
		fallback.removeListener(listener)
	}

	override fun setClock(clock: androidx.media3.common.util.Clock) {
		fallback.setClock(clock)
	}

	override fun hasPendingReleases(): Boolean = fallback.hasPendingReleases()

	private companion object {
		const val TAG = "DirectAudioOutputProvider"
	}
}
