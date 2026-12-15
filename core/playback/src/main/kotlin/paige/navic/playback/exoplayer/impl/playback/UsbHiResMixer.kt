/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.playback.exoplayer.impl.playback

import android.Manifest
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioMixerAttributes
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.annotation.RequiresApi
import androidx.annotation.RequiresPermission
import paige.navic.core.common.util.Logger

// asks the system mixer to run the USB output at the highest supported 32/24-bit rate
@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
class UsbHiResMixer(context: Context) {
	private val audioManager = context.getSystemService(AudioManager::class.java)
	private val handler = Handler(Looper.getMainLooper())
	private var appliedDeviceId = AudioDeviceInfo.TYPE_UNKNOWN
	private var appliedAttributes: AudioMixerAttributes? = null

	private val mediaAttributes = AudioAttributes.Builder()
		.setUsage(AudioAttributes.USAGE_MEDIA)
		.setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
		.build()

	private val callback = object : AudioDeviceCallback() {
		@RequiresPermission(Manifest.permission.MODIFY_AUDIO_SETTINGS)
		override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) = refresh()

		@RequiresPermission(Manifest.permission.MODIFY_AUDIO_SETTINGS)
		override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) = refresh()
	}

	@RequiresPermission(Manifest.permission.MODIFY_AUDIO_SETTINGS)
	fun start() {
		audioManager.registerAudioDeviceCallback(callback, handler)
		refresh()
	}

	@RequiresPermission(Manifest.permission.MODIFY_AUDIO_SETTINGS)
	fun stop() {
		audioManager.unregisterAudioDeviceCallback(callback)
		clear()
	}

	@RequiresPermission(Manifest.permission.MODIFY_AUDIO_SETTINGS)
	@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
	private fun clear() {
		if (appliedAttributes == null) return

		val device = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
			.firstOrNull { it.id == appliedDeviceId }
		if (device != null) {
			val ok = audioManager.clearPreferredMixerAttributes(mediaAttributes, device)
			Logger.i(TAG, "cleared preferred mixer attributes (${appliedDeviceId}): $ok")
		}
		appliedDeviceId = AudioDeviceInfo.TYPE_UNKNOWN
		appliedAttributes = null
	}

	@RequiresPermission(Manifest.permission.MODIFY_AUDIO_SETTINGS)
	private fun refresh() {
		val usbDevice = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
			.firstOrNull {
				it.type == AudioDeviceInfo.TYPE_USB_DEVICE || it.type == AudioDeviceInfo.TYPE_USB_HEADSET
			}
		if (usbDevice == null) {
			clear()
			return
		}
		val supported = audioManager.getSupportedMixerAttributes(usbDevice)
		val preferred = supported
			.filter { it.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_DEFAULT }
			.filter { it.format.channelMask == AudioFormat.CHANNEL_OUT_STEREO }
			.mapNotNull { mixer ->
				val rank = when (mixer.format.encoding) {
					AudioFormat.ENCODING_PCM_32BIT -> 2
					AudioFormat.ENCODING_PCM_24BIT_PACKED -> 1
					else -> return@mapNotNull null
				}
				Triple(rank, mixer.format.sampleRate, mixer)
			}
			.maxWithOrNull(compareBy<Triple<Int, Int, AudioMixerAttributes>> { it.first }.thenBy { it.second })
			?.third
		if (preferred == null) {
			Logger.w(TAG, "no 32/24-bit stereo mixer attributes for ${usbDevice.productName}")
			return
		}
		if (usbDevice.id == appliedDeviceId && preferred == appliedAttributes) return
		if (appliedAttributes != null) clear()
		val ok = audioManager.setPreferredMixerAttributes(mediaAttributes, usbDevice, preferred)
		Logger.i(
			TAG,
			"set preferred mixer attributes on ${usbDevice.productName}: $ok " +
				"rate=${preferred.format.sampleRate} encoding=${preferred.format.encoding} " +
				"behavior=${preferred.mixerBehavior}"
		)
		if (ok) {
			appliedDeviceId = usbDevice.id
			appliedAttributes = preferred
		}
	}

	private companion object {
		const val TAG = "UsbHiResMixer"
	}
}
