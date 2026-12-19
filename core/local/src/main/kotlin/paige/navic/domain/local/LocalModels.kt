/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.domain.local

import android.net.Uri
import android.webkit.MimeTypeMap
import java.security.MessageDigest
import java.util.UUID
import kotlin.math.max

// tag model

class Date private constructor(private val tokens: List<Int>) : Comparable<Date> {
	val year = tokens[0]
	val month = tokens.getOrNull(1)
	val day = tokens.getOrNull(2)
	val hour = tokens.getOrNull(3)
	val minute = tokens.getOrNull(4)
	val second = tokens.getOrNull(5)

	override fun equals(other: Any?) = other is Date && compareTo(other) == 0

	override fun hashCode() = tokens.hashCode()

	override fun toString() = StringBuilder().appendDate().toString()

	private fun StringBuilder.appendDate(): StringBuilder {
		append(year.toStringFixed(4))
		append("-${(month ?: return this).toStringFixed(2)}")
		append("-${(day ?: return this).toStringFixed(2)}")
		append("T${(hour ?: return this).toStringFixed(2)}")
		append(":${(minute ?: return this.append('Z')).toStringFixed(2)}")
		append(":${(second ?: return this.append('Z')).toStringFixed(2)}")
		return this.append('Z')
	}

	override fun compareTo(other: Date): Int {
		for (i in 0 until max(tokens.size, other.tokens.size)) {
			val ai = tokens.getOrNull(i)
			val bi = other.tokens.getOrNull(i)
			when {
				ai != null && bi != null -> {
					val result = ai.compareTo(bi)
					if (result != 0) return result
				}

				ai == null && bi != null -> return -1
				ai == null && bi == null -> return 0
				else -> return 1
			}
		}
		return 0
	}

	private fun Int.toStringFixed(len: Int) = toString().padStart(len, '0').substring(0 until len)

	companion object {
		private val ISO8601_REGEX by lazy {
			Regex("""^(\d{4})([-.](\d{2})([-.](\d{2})([T ](\d{2})([:.](\d{2})([:.](\d{2})(Z)?)?)?)?)?)?$""")
		}

		fun from(year: Int) =
			if (year in 10000000..100000000) {
				val stringYear = year.toString()
				from(
					stringYear.substring(0..3).toInt(),
					stringYear.substring(4..5).toInt(),
					stringYear.substring(6..7).toInt()
				)
			} else {
				fromTokens(listOf(year))
			}

		fun from(year: Int, month: Int, day: Int) = fromTokens(listOf(year, month, day))

		fun from(year: Int, month: Int, day: Int, hour: Int, minute: Int) =
			fromTokens(listOf(year, month, day, hour, minute))

		fun from(timestamp: String): Date? {
			val tokens =
				(ISO8601_REGEX.matchEntire(timestamp)
					?: return timestamp.toIntOrNull()?.let(Companion::from))
					.groupValues
					.mapIndexedNotNull { index, s -> if (index % 2 != 0) s.toIntOrNull() else null }
			return fromTokens(tokens)
		}

		private fun fromTokens(tokens: List<Int>): Date? {
			val validated = mutableListOf<Int>()
			transformTokens(tokens, validated)
			return if (validated.isEmpty()) null else Date(validated)
		}

		private fun transformTokens(src: List<Int>, dst: MutableList<Int>) {
			dst.add(src.getOrNull(0)?.positiveOrNull() ?: return)
			dst.add(src.getOrNull(1)?.inRangeOrNull(1..12) ?: return)
			dst.add(src.getOrNull(2)?.inRangeOrNull(1..31) ?: return)
			dst.add(src.getOrNull(3)?.inRangeOrNull(0..23) ?: return)
			dst.add(src.getOrNull(4)?.inRangeOrNull(0..59) ?: return)
			dst.add(src.getOrNull(5)?.inRangeOrNull(0..59) ?: return)
		}
	}
}

class Disc(val number: Int, val name: String?) : Comparable<Disc> {
	override fun equals(other: Any?) = other is Disc && number == other.number

	override fun hashCode() = number.hashCode()

	override fun compareTo(other: Disc) = number.compareTo(other.number)
}

enum class Placeholder {
	ALBUM,
	ARTIST,
	GENRE
}

sealed interface Name {
	abstract class Known : Name {
		abstract val raw: String
		abstract val sort: String?
	}

	data class Unknown(val placeholder: Placeholder) : Name
}

private data class SimpleKnownName(override val raw: String, override val sort: String?) :
	Name.Known() {
	override fun toString() = "SimpleKnownName(raw=$raw, sort=$sort)"
}

interface Naming {
	fun name(raw: String?, sort: String?, placeholder: Placeholder): Name

	companion object {
		fun simple(): Naming = object : Naming {
			override fun name(raw: String?, sort: String?, placeholder: Placeholder): Name =
				if (raw != null) SimpleKnownName(raw, sort) else Name.Unknown(placeholder)
		}
	}
}

internal fun Naming.name(raw: String?, placeholder: Placeholder) =
	name(raw, null, placeholder)

data class ReplayGainAdjustment(
	val track: Float?,
	val album: Float?,
	val trackPeak: Float? = null,
	val albumPeak: Float? = null
)

// path / volume model

data class LocalPath(val volume: Volume, val components: Components) {
	val name: String? get() = components.name

	val directory: LocalPath
		get() = LocalPath(volume, components.parent())

	fun file(fileName: String) = LocalPath(volume, components.child(fileName))
}

sealed interface Volume {
	val components: Components?

	interface Internal : Volume

	interface External : Volume {
		val id: String?
	}

	data class ThirdParty(val uri: Uri) : Volume {
		override val components: Components? = null
	}
}

@JvmInline
value class Components private constructor(val components: List<String>) {
	val name: String? get() = components.lastOrNull()

	override fun toString() = unixString

	val unixString: String get() = components.joinToString("/")

	fun parent() = Components(components.dropLast(1))

	fun child(name: String) =
		if (name.isNotEmpty()) Components(components + name.trim('/')) else this

	fun contains(other: Components): Boolean {
		return other.components.size >= components.size && components == other.components.take(
			components.size
		)
	}

	fun containing(other: Components) = Components(other.components.drop(components.size))

	fun depth(n: Int) = Components(components.drop(n))

	companion object {
		fun parseUnix(path: String) =
			Components(path.trim('/').split('/').filter { it.isNotEmpty() })

		fun parseWindows(path: String) =
			Components(path.trim('\\').split('\\').filter { it.isNotEmpty() })

		fun root() = Components(emptyList())
	}
}

sealed interface Format {
	val mimeType: String

	data object MPEG3 : Format {
		override val mimeType = "audio/mpeg"
	}

	data class MPEG4(val containing: Format?) : Format {
		override val mimeType = "audio/mp4"
	}

	data object AAC : Format {
		override val mimeType = "audio/aac"
	}

	data object ALAC : Format {
		override val mimeType = "audio/alac"
	}

	data class Ogg(val containing: Format?) : Format {
		override val mimeType = "audio/ogg"
	}

	data object Opus : Format {
		override val mimeType = "audio/opus"
	}

	data object Vorbis : Format {
		override val mimeType = "audio/vorbis"
	}

	data object FLAC : Format {
		override val mimeType = "audio/flac"
	}

	data object Wav : Format {
		override val mimeType = "audio/wav"
	}

	data class Unknown(override val mimeType: String) : Format {
		val extension = MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType)?.uppercase()
	}

	companion object {
		private val CODEC_MAP =
			mapOf(
				"audio/mpeg" to MPEG3,
				"audio/mp3" to MPEG3,
				"audio/aac" to AAC,
				"audio/aacp" to AAC,
				"audio/3gpp" to AAC,
				"audio/3gpp2" to AAC,
				"audio/alac" to ALAC,
				"audio/opus" to Opus,
				"audio/vorbis" to Vorbis,
				"audio/flac" to FLAC,
				"audio/wav" to Wav,
				"audio/raw" to Wav,
				"audio/x-wav" to Wav,
				"audio/vnd.wave" to Wav,
				"audio/wave" to Wav
			)

		fun infer(containerMimeType: String, codecMimeType: String): Format {
			val codecFormat = CODEC_MAP[codecMimeType]
			if (codecFormat != null) {
				return wrapInContainer(containerMimeType, codecFormat) ?: codecFormat
			}
			val extensionFormat = CODEC_MAP[containerMimeType]
			if (extensionFormat != null) return extensionFormat
			return wrapInContainer(containerMimeType, null) ?: Unknown(containerMimeType)
		}

		private fun wrapInContainer(containerMimeType: String, format: Format?) =
			when (containerMimeType) {
				"audio/mp4", "audio/mp4a-latm", "audio/mpeg4-generic" -> MPEG4(format)
				"audio/ogg", "application/ogg", "application/x-ogg" -> Ogg(format)
				else -> format
			}
	}
}

// internal helpers

internal fun String.toUuidOrNull(): UUID? =
	try {
		UUID.fromString(this)
	} catch (_: IllegalArgumentException) {
		null
	}

internal fun localSongId(uri: Uri): String {
	val digest = MessageDigest.getInstance("SHA-256").run {
		update(uri.toString().toByteArray())
		digest()
	}
	return "local-" + digest.take(16).joinToString("") { "%02x".format(it) }
}

internal fun Int.positiveOrNull() = if (this > 0) this else null

internal fun Float.nonZeroOrNull() = if (this != 0f) this else null

internal fun Int.inRangeOrNull(range: IntRange) = if (range.contains(this)) this else null

// parsed tags / pipeline models

data class ParsedTags(
	val durationMs: Long,
	val replayGainTrackAdjustment: Float? = null,
	val replayGainAlbumAdjustment: Float? = null,
	val replayGainTrackPeak: Float? = null,
	val replayGainAlbumPeak: Float? = null,
	val name: String? = null,
	val sortName: String? = null,
	val track: Int? = null,
	val disc: Int? = null,
	val subtitle: String? = null,
	val date: Date? = null,
	val albumMusicBrainzId: String? = null,
	val albumName: String? = null,
	val albumSortName: String? = null,
	val artistMusicBrainzIds: List<String> = listOf(),
	val artistNames: List<String> = listOf(),
	val artistSortNames: List<String> = listOf(),
	val albumArtistMusicBrainzIds: List<String> = listOf(),
	val albumArtistNames: List<String> = listOf(),
	val albumArtistSortNames: List<String> = listOf(),
	val genreNames: List<String> = listOf()
)

data class AudioProperties(
	val mimeType: String,
	val durationMs: Long,
	val bitrateKbps: Int,
	val sampleRateHz: Int,
	val channelCount: Int = 0,
	val bitDepth: Int = 0
)

data class CoverRef(val id: String)

class LocalFile(
	val uri: Uri,
	val path: LocalPath,
	val mimeType: String,
	val size: Long,
	val folderCoverUri: Uri? = null,
	val resolveAddedMs: suspend () -> Long? = { null }
)

data class ExtractedAudio(
	val file: LocalFile,
	val properties: AudioProperties,
	val tags: ParsedTags,
	val coverId: String?,
	val addedMs: Long
)

sealed interface CacheRead {
	data class Hit(val audio: ExtractedAudio) : CacheRead
	data class Stale(val addedMs: Long) : CacheRead
	data object Miss : CacheRead
}

private const val KEY_SEPARATOR = '\u001f'

internal fun buildIdentityKey(vararg parts: Any?): String =
	parts.joinToString(KEY_SEPARATOR.toString()) { it?.toString() ?: "" }

data class PreSong(
	val name: Name.Known,
	val track: Int?,
	val disc: Disc?,
	val date: Date?,
	val uri: Uri,
	val path: LocalPath,
	val format: Format,
	val size: Long,
	val durationMs: Long,
	val bitrateKbps: Int,
	val sampleRateHz: Int,
	val bitDepth: Int?,
	val channelCount: Int?,
	val replayGainAdjustment: ReplayGainAdjustment,
	val addedMs: Long,
	val cover: CoverRef?,
	val preAlbum: PreAlbum,
	val preArtists: List<PreArtist>,
	val preGenres: List<PreGenre>
)

data class PreAlbum(
	val musicBrainzId: UUID?,
	val name: Name,
	val rawName: String?,
	val preArtists: PreArtistsFrom
) {
	val albumId =
		if (musicBrainzId != null) {
			"local:mb:$musicBrainzId"
		} else {
			val digest = MessageDigest.getInstance("SHA-256")
			fun put(value: String?) {
				if (value != null) digest.update(
					value.lowercase().toByteArray()
				) else digest.update(byteArrayOf(0))
			}
			put(rawName)
			preArtists.preArtists.mapNotNull { it.rawName }.forEach(::put)
			"local:" + digest.digest().take(16).joinToString("") { "%02x".format(it) }
		}

	val albumArtistRawNamesKey =
		preArtists.preArtists.mapNotNull { it.rawName }.joinToString(KEY_SEPARATOR.toString())

	val identityKey =
		buildIdentityKey(
			musicBrainzId,
			name,
			rawName,
			preArtists::class.simpleName,
			preArtists.preArtists.joinToString(KEY_SEPARATOR.toString()) {
				buildIdentityKey(it.musicBrainzId, it.name, it.rawName)
			}
		)
}

sealed interface PreArtistsFrom {
	val preArtists: List<PreArtist>

	data class Individual(override val preArtists: List<PreArtist>) : PreArtistsFrom
	data class Album(override val preArtists: List<PreArtist>) : PreArtistsFrom
}

data class PreArtist(val musicBrainzId: UUID?, val name: Name, val rawName: String?) {
	val identityKey = buildIdentityKey(musicBrainzId, name, rawName)
}

data class PreGenre(val name: Name, val rawName: String?)
