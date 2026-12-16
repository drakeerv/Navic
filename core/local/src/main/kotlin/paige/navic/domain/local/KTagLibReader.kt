/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.domain.local

import android.content.Context
import android.os.ParcelFileDescriptor
import com.simplecityapps.ktaglib.KTagLib
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

data class RawMetadata(
	val propertyMap: Map<String, List<String>>,
	val properties: AudioProperties
)

class KTagLibReader(private val context: Context) {
	private val ktaglib = KTagLib()

	private fun openFd(file: LocalFile): ParcelFileDescriptor? =
		try {
			if (file.uri.scheme == "file") {
				file.uri.path?.let {
					ParcelFileDescriptor.open(
						File(it),
						ParcelFileDescriptor.MODE_READ_ONLY
					)
				}
			} else {
				context.contentResolver.openFileDescriptor(file.uri, "r")
			}
		} catch (e: Exception) {
			null
		}

	suspend fun readMetadata(file: LocalFile): RawMetadata? = withContext(Dispatchers.IO) {
		val hint = file.path.name
		val metadata = try {
			openFd(file)?.use { pfd -> ktaglib.getMetadata(pfd.fd, hint) }
		} catch (e: Exception) {
			null
		} ?: return@withContext null
		val audio = metadata.audioProperties ?: return@withContext null
		val codecMime = when (audio.codec) {
			"aac" -> "audio/aac"
			"alac" -> "audio/alac"
			"mp1", "mp2", "mp3" -> "audio/mpeg"
			"flac" -> "audio/flac"
			"vorbis" -> "audio/vorbis"
			"opus" -> "audio/opus"
			"wav" -> "audio/wav"
			"aiff" -> "audio/aiff"
			else -> file.mimeType
		}
		RawMetadata(
			propertyMap = metadata.propertyMap,
			properties = AudioProperties(
				mimeType = codecMime,
				durationMs = audio.duration.toLong(),
				bitrateKbps = audio.bitrate,
				sampleRateHz = audio.sampleRate,
				channelCount = audio.channelCount,
				bitDepth = audio.bitsPerSample
			)
		)
	}

	suspend fun readArtwork(file: LocalFile): ByteArray? = withContext(Dispatchers.IO) {
		try {
			openFd(file)?.use { pfd -> ktaglib.getArtwork(pfd.fd, file.path.name) }
		} catch (e: IOException) {
			null
		} catch (e: Exception) {
			null
		}
	}

	suspend fun readLyrics(file: LocalFile): String? =
		readPropertyMap(file)?.let(::lyricsOf)

	private suspend fun readPropertyMap(file: LocalFile): Map<String, List<String>>? =
		withContext(Dispatchers.IO) {
			try {
				openFd(file)?.use { pfd ->
					ktaglib.getMetadata(pfd.fd, file.path.name)?.propertyMap
				}
			} catch (e: Exception) {
				null
			}
		}
}
