/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.domain.local

import androidx.core.text.isDigitsOnly

// multi-value tag separators

interface Separators {
	fun split(strings: List<String>): List<String>

	companion object {
		fun from(chars: String) =
			if (chars.isNotEmpty()) CharSeparators(chars.toSet()) else NoSeparators
	}
}

private data class CharSeparators(private val chars: Set<Char>) : Separators {
	override fun split(strings: List<String>) =
		if (strings.size == 1) splitImpl(strings.first()) else strings

	private fun splitImpl(string: String) =
		string.splitEscaped { chars.contains(it) }.correctWhitespace()
}

private object NoSeparators : Separators {
	override fun split(strings: List<String>) = strings
}

internal fun String.splitEscaped(selector: (Char) -> Boolean): List<String> {
	val split = mutableListOf<String>()
	val current = StringBuilder()
	var i = 0
	while (i < length) {
		val a = get(i)
		val b = getOrNull(i + 1)
		if (selector(a)) {
			split.add(current.toString())
			current.clear()
			i++
			continue
		}
		if (b != null && a == '\\' && selector(b)) {
			current.append(b)
			i += 2
		} else {
			current.append(a)
			i++
		}
	}
	if (current.isNotEmpty()) split.add(current.toString())
	return split
}

internal fun String.correctWhitespace() = trim().ifBlank { null }

internal fun List<String>.correctWhitespace() = mapNotNull { it.correctWhitespace() }

// property map access

private class TagProperties(propertyMap: Map<String, List<String>>) {
	private val map: Map<String, List<String>> =
		buildMap {
			for ((key, values) in propertyMap) {
				val upper = key.uppercase()
				put(upper, getOrElse(upper) { emptyList() } + values)
			}
		}

	fun get(vararg keys: String): List<String>? =
		keys.firstNotNullOfOrNull { map[it.uppercase()]?.takeIf { values -> values.isNotEmpty() } }

	fun first(vararg keys: String): String? = get(*keys)?.firstOrNull()

	fun bool(vararg keys: String): Boolean = get(*keys) == listOf("1")
}

internal fun lyricsOf(propertyMap: Map<String, List<String>>): String? =
	TagProperties(propertyMap)
		.get(
			"LYRICS",
			"UNSYNCEDLYRICS",
			"©LYR",
			"USLT",
			"----:COM.APPLE.ITUNES:LYRICS",
			"TXXX:LYRICS"
		)
		?.firstOrNull()
		?.takeIf { it.isNotBlank() }

object TagParser {
	fun parse(propertyMap: Map<String, List<String>>, durationMs: Long): ParsedTags {
		val tags = TagProperties(propertyMap)
		val compilation = tags.bool(
			"COMPILATION",
			"ITUNESCOMPILATION",
			"CPIL",
			"TXXX:COMPILATION",
			"TXXX:ITUNESCOMPILATION",
			"----:COM.APPLE.ITUNES:COMPILATION",
			"----:COM.APPLE.ITUNES:ITUNESCOMPILATION"
		)
		var artistMusicBrainzIds = tags.get(
			"MUSICBRAINZ_ARTISTID",
			"MUSICBRAINZ ARTIST ID",
			"----:COM.APPLE.ITUNES:MUSICBRAINZ ARTIST ID",
			"----:COM.APPLE.ITUNES:MUSICBRAINZ_ARTISTID",
			"TXXX:MUSICBRAINZ ARTIST ID",
			"TXXX:MUSICBRAINZ_ARTISTID"
		) ?: listOf()
		var artistNames = tags.get(
			"ARTISTS",
			"ARTIST",
			"©ART",
			"TPE1",
			"----:COM.APPLE.ITUNES:ARTISTS",
			"----:COM.APPLE.ITUNES:ARTIST",
			"TXXX:ARTISTS",
			"TXXX:ARTIST"
		)
		var artistSortNames = tags.get(
			"ARTISTSSORT",
			"ARTISTS_SORT",
			"ARTISTS SORT",
			"ARTISTSORT",
			"ARTIST SORT",
			"SOAR",
			"TSOP",
			"----:COM.APPLE.ITUNES:ARTISTSSORT",
			"----:COM.APPLE.ITUNES:ARTISTS_SORT",
			"----:COM.APPLE.ITUNES:ARTISTS SORT",
			"----:COM.APPLE.ITUNES:ARTISTSORT",
			"TXXX:ARTISTSSORT",
			"TXXX:ARTISTS_SORT",
			"TXXX:ARTISTS SORT",
			"TXXX:ARTISTSORT"
		) ?: listOf()
		if (artistNames == null) {
			artistMusicBrainzIds = tags.get(
				"MUSICBRAINZ_COMPOSERID",
				"MUSICBRAINZ COMPOSER ID",
				"TXXX:MUSICBRAINZ COMPOSER ID",
				"TXXX:MUSICBRAINZ_COMPOSERID"
			) ?: listOf()
			artistNames = tags.get(
				"COMPOSERS",
				"COMPOSER",
				"©WRT",
				"TCOM",
				"TXXX:COMPOSERS",
				"TXXX:COMPOSER"
			) ?: listOf()
			artistSortNames = tags.get(
				"COMPOSERSSORT",
				"COMPOSERS_SORT",
				"COMPOSERS SORT",
				"COMPOSERSORT",
				"COMPOSER SORT",
				"SOCO",
				"TSOC",
				"TXXX:COMPOSERSSORT",
				"TXXX:COMPOSERS_SORT",
				"TXXX:COMPOSERS SORT",
				"TXXX:COMPOSERSORT"
			) ?: listOf()
		}
		return ParsedTags(
			durationMs = durationMs,
			replayGainTrackAdjustment = parseReplayGainTrack(tags),
			replayGainAlbumAdjustment = parseReplayGainAlbum(tags),
			replayGainTrackPeak = parseReplayGainPeak(
				tags.get(
					"REPLAYGAIN_TRACK_PEAK",
					"----:COM.APPLE.ITUNES:REPLAYGAIN_TRACK_PEAK",
					"TXXX:REPLAYGAIN_TRACK_PEAK"
				)
			),
			replayGainAlbumPeak = parseReplayGainPeak(
				tags.get(
					"REPLAYGAIN_ALBUM_PEAK",
					"----:COM.APPLE.ITUNES:REPLAYGAIN_ALBUM_PEAK",
					"TXXX:REPLAYGAIN_ALBUM_PEAK"
				)
			),
			name = tags.first("TITLE", "©NAM", "©TRK", "TIT2"),
			sortName = tags.first("TITLESORT", "TITLE SORT", "SONM", "TSOT"),
			track = parsePosition(
				tags.get("TRACKNUMBER"),
				tags.get("TOTALTRACKS", "TRACKTOTAL", "TRACKC", "TRCK")
			),
			disc = parsePosition(
				tags.get("DISCNUMBER"),
				tags.get("TOTALDISCS", "DISCTOTAL", "DISCC", "TPOS")
			),
			subtitle = tags.first("DISCSUBTITLE", "DISC SUBTITLE", "TSST"),
			date = parseDate(tags),
			albumMusicBrainzId = tags.first(
				"MUSICBRAINZ_ALBUMID",
				"MUSICBRAINZ ALBUM ID",
				"----:COM.APPLE.ITUNES:MUSICBRAINZ ALBUM ID",
				"----:COM.APPLE.ITUNES:MUSICBRAINZ_ALBUMID",
				"TXXX:MUSICBRAINZ ALBUM ID",
				"TXXX:MUSICBRAINZ_ALBUMID"
			),
			albumName = tags.first("ALBUM", "©ALB", "TALB"),
			albumSortName = tags.first("ALBUMSORT", "ALBUM SORT", "SOAL", "TSOA"),
			artistMusicBrainzIds = artistMusicBrainzIds,
			artistNames = artistNames,
			artistSortNames = artistSortNames,
			albumArtistMusicBrainzIds = tags.get(
				"MUSICBRAINZ_ALBUMARTISTID",
				"MUSICBRAINZ ALBUM ARTIST ID",
				"----:COM.APPLE.ITUNES:MUSICBRAINZ ALBUM ARTIST ID",
				"----:COM.APPLE.ITUNES:MUSICBRAINZ_ALBUMARTISTID",
				"TXXX:MUSICBRAINZ ALBUM ARTIST ID",
				"TXXX:MUSICBRAINZ_ALBUMARTISTID"
			) ?: listOf(),
			albumArtistNames = tags.get(
				"ALBUMARTISTS",
				"ALBUM_ARTISTS",
				"ALBUM ARTISTS",
				"ALBUMARTIST",
				"ALBUM ARTIST",
				"----:COM.APPLE.ITUNES:ALBUMARTISTS",
				"----:COM.APPLE.ITUNES:ALBUM_ARTISTS",
				"----:COM.APPLE.ITUNES:ALBUM ARTISTS",
				"AART",
				"----:COM.APPLE.ITUNES:ALBUMARTIST",
				"----:COM.APPLE.ITUNES:ALBUM ARTIST",
				"TPE2",
				"TXXX:ALBUMARTISTS",
				"TXXX:ALBUM_ARTISTS",
				"TXXX:ALBUM ARTISTS",
				"TXXX:ALBUMARTIST",
				"TXXX:ALBUM ARTIST"
			) ?: listOf("Various Artists").takeIf { compilation } ?: listOf(),
			albumArtistSortNames = tags.get(
				"ALBUMARTISTSSORT",
				"ALBUMARTISTS_SORT",
				"ALBUMARTISTS SORT",
				"ALBUMARTISTSORT",
				"ALBUM ARTIST SORT",
				"ALBUMARTIST SORT",
				"----:COM.APPLE.ITUNES:ALBUMARTISTSSORT",
				"----:COM.APPLE.ITUNES:ALBUMARTISTS_SORT",
				"----:COM.APPLE.ITUNES:ALBUMARTISTS SORT",
				"----:COM.APPLE.ITUNES:ALBUMARTISTSORT",
				"SOAA",
				"TSO2",
				"TXXX:ALBUMARTISTSSORT",
				"TXXX:ALBUMARTISTS_SORT",
				"TXXX:ALBUMARTISTS SORT",
				"TXXX:ALBUMARTISTSORT"
			) ?: listOf(),
			genreNames = tags.get("GENRE", "©GEN", "TCON", "GNRE") ?: listOf()
		)
	}

	private fun parsePosition(pos: List<String>?, total: List<String>?): Int? {
		val posStr = pos?.firstOrNull() ?: return null
		val parsed = posStr.toIntOrNull()
		return if (parsed != null) {
			transformPositionField(parsed, total?.firstOrNull()?.toIntOrNull())
		} else {
			posStr.parseSlashPositionField()
		}
	}

	private fun transformPositionField(pos: Int?, total: Int?) =
		if (pos != null && (pos > 0 || total?.positiveOrNull() != null)) pos else null

	private fun String.parseSlashPositionField() =
		split('/', limit = 2).let {
			transformPositionField(it[0].toIntOrNull(), it.getOrNull(1)?.toIntOrNull())
		}

	private fun parseDate(tags: TagProperties): Date? {
		tags.first("ORIGINALDATE", "DATE", "YEAR", "©DAY", "TDOR", "TDRC", "TDRL")?.let { raw ->
			Date.from(raw.trim())?.let { return it }
		}
		val year = tags.first("TORY", "TYER")?.toIntOrNull() ?: return null
		val tdat = tags.first("TDAT")
		return if (tdat != null && tdat.length == 4 && tdat.isDigitsOnly()) {
			val mm = tdat.substring(0..1).toInt()
			val dd = tdat.substring(2..3).toInt()
			val time = tags.first("TIME")
			if (time != null && time.length == 4 && time.isDigitsOnly()) {
				Date.from(year, mm, dd, time.substring(0..1).toInt(), time.substring(2..3).toInt())
			} else {
				Date.from(year, mm, dd)
			}
		} else {
			Date.from(year)
		}
	}

	private val REPLAYGAIN_FILTER_REGEX by lazy { Regex("[^\\d.-]") }

	private fun parseReplayGainTrack(tags: TagProperties): Float? =
		tags.get("R128_TRACK_GAIN", "R128 TRACK GAIN")?.parseR128Adjustment()
			?: tags.get(
				"REPLAYGAIN_TRACK_GAIN",
				"REPLAYGAIN TRACK GAIN",
				"----:COM.APPLE.ITUNES:REPLAYGAIN_TRACK_GAIN",
				"TXXX:REPLAYGAIN_TRACK_GAIN"
			)?.parseReplayGainAdjustment()

	private fun parseReplayGainAlbum(tags: TagProperties): Float? =
		tags.get("R128_ALBUM_GAIN", "R128 ALBUM GAIN")?.parseR128Adjustment()
			?: tags.get(
				"REPLAYGAIN_ALBUM_GAIN",
				"REPLAYGAIN ALBUM GAIN",
				"----:COM.APPLE.ITUNES:REPLAYGAIN_ALBUM_GAIN",
				"TXXX:REPLAYGAIN_ALBUM_GAIN"
			)?.parseReplayGainAdjustment()

	private fun List<String>.parseR128Adjustment() =
		first().replace(REPLAYGAIN_FILTER_REGEX, "").toFloatOrNull()?.run { this / 256f + 5 }

	private fun List<String>.parseReplayGainAdjustment() =
		first().replace(REPLAYGAIN_FILTER_REGEX, "").toFloatOrNull()?.nonZeroOrNull()

	private fun parseReplayGainPeak(values: List<String>?): Float? =
		values?.firstOrNull()
			?.replace(REPLAYGAIN_FILTER_REGEX, "")
			?.toFloatOrNull()
			?.takeIf { it >= 0f }
}

// tag interpretation

internal fun parseId3GenreNames(values: List<String>): List<String> {
	if (values.size != 1) {
		return values.map { value -> value.parseId3v1Genre() ?: value }
	}
	val value = values.first()
	value.parseId3v1Genre()?.let { return listOf(it) }
	return parseId3v2Genre(value) ?: listOf(value)
}

private fun String.parseId3v1Genre(): String? = when (this) {
	"CR" -> "Cover"
	"RX" -> "Remix"
	else -> null
}

private val id3v2GenreRe by lazy { Regex("((?:\\((\\d+|RX|CR)\\))*)(.+)?") }

private fun parseId3v2Genre(value: String): List<String>? {
	val groups = (id3v2GenreRe.matchEntire(value) ?: return null).groupValues
	val genres = mutableSetOf<String>()
	val genreIds = groups.getOrNull(1)
	if (!genreIds.isNullOrEmpty()) {
		val ids = genreIds.substring(1, genreIds.lastIndex).split(")(")
		for (id in ids) {
			id.parseId3v1Genre()?.let(genres::add)
		}
	}
	val genreName = groups.getOrNull(3)
	if (!genreName.isNullOrEmpty()) {
		if (genreName.startsWith("((")) genres.add(genreName.substring(1)) else genres.add(genreName)
	}
	if (genres.size == 1 && genres.first() == value) return null
	return genres.toList()
}

internal class TagInterpreter(
	private val separators: Separators
) {
	private val naming = Naming.simple()

	fun interpret(song: ExtractedAudio): PreSong {
		val tags = song.tags
		val individualPreArtists =
			makePreArtists(tags.artistMusicBrainzIds, tags.artistNames, tags.artistSortNames)
		val albumPreArtists =
			makePreArtists(
				tags.albumArtistMusicBrainzIds,
				tags.albumArtistNames,
				tags.albumArtistSortNames
			)
		val preAlbum = makePreAlbum(tags, song.file, individualPreArtists, albumPreArtists)
		val rawArtists =
			individualPreArtists.ifEmpty { albumPreArtists }.ifEmpty { listOf(unknownPreArtist()) }
		val rawGenres =
			makePreGenres(tags).ifEmpty { listOf(unknownPreGenre()) }

		val fileName = requireNotNull(song.file.path.name)
		val songNameOrFileWithoutExtCorrect = tags.name ?: fileName.substringBeforeLast(".")

		return PreSong(
			uri = song.file.uri,
			path = song.file.path,
			size = song.file.size,
			format = Format.infer(song.file.mimeType, song.properties.mimeType),
			addedMs = song.addedMs,
			name = naming.name(
				songNameOrFileWithoutExtCorrect,
				tags.sortName,
				Placeholder.ALBUM
			) as Name.Known,
			track = tags.track,
			disc = tags.disc?.let { Disc(it, tags.subtitle) },
			date = tags.date,
			durationMs = tags.durationMs,
			bitrateKbps = song.properties.bitrateKbps,
			sampleRateHz = song.properties.sampleRateHz,
			bitDepth = song.properties.bitDepth.takeIf { it > 0 },
			channelCount = song.properties.channelCount.takeIf { it > 0 },
			replayGainAdjustment = ReplayGainAdjustment(
				track = tags.replayGainTrackAdjustment,
				album = tags.replayGainAlbumAdjustment,
				trackPeak = tags.replayGainTrackPeak,
				albumPeak = tags.replayGainAlbumPeak
			),
			preAlbum = preAlbum,
			preArtists = rawArtists,
			preGenres = rawGenres,
			cover = song.coverId?.let(::CoverRef)
		)
	}

	private fun makePreAlbum(
		tags: ParsedTags,
		file: LocalFile,
		individualPreArtists: List<PreArtist>,
		albumPreArtists: List<PreArtist>
	): PreAlbum {
		val name = tags.albumName ?: file.path.directory.name ?: ""
		return PreAlbum(
			musicBrainzId = tags.albumMusicBrainzId?.toUuidOrNull(),
			name = naming.name(name, tags.albumSortName, Placeholder.ALBUM),
			rawName = name,
			preArtists = PreArtistsFrom.Album(albumPreArtists).takeIf { it.preArtists.isNotEmpty() }
				?: PreArtistsFrom.Individual(
					individualPreArtists.ifEmpty { listOf(unknownPreArtist()) }
				)
		)
	}

	private fun makePreArtists(
		rawMusicBrainzIds: List<String>,
		rawNames: List<String>,
		rawSortNames: List<String>
	): List<PreArtist> {
		val musicBrainzIds = separators.split(rawMusicBrainzIds)
		val names = separators.split(rawNames)
		val sortNames = separators.split(rawSortNames)
		return names.mapIndexed { i, name ->
			makePreArtist(musicBrainzIds.getOrNull(i), name, sortNames.getOrNull(i))
		}
	}

	private fun makePreArtist(
		musicBrainzId: String?,
		rawName: String?,
		sortName: String?
	): PreArtist {
		val name = naming.name(rawName, sortName, Placeholder.ARTIST)
		return PreArtist(musicBrainzId?.toUuidOrNull(), name, rawName)
	}

	private fun unknownPreArtist() = PreArtist(null, Name.Unknown(Placeholder.ARTIST), null)

	private fun makePreGenres(tags: ParsedTags): List<PreGenre> {
		val genreNames = parseId3GenreNames(tags.genreNames)
			.takeIf { it.isNotEmpty() }
			?.let { separators.split(it) }
			?: separators.split(tags.genreNames)
		return genreNames.map { makePreGenre(it) }
	}

	private fun makePreGenre(rawName: String?) =
		PreGenre(naming.name(rawName, null, Placeholder.GENRE), rawName)

	private fun unknownPreGenre() = PreGenre(Name.Unknown(Placeholder.GENRE), null)
}
