/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.domain.server.local.mappers

import android.webkit.MimeTypeMap
import paige.navic.database.entity.LocalScanArtistEntity
import paige.navic.database.entity.LocalScanGenreEntity
import paige.navic.database.entity.LocalScanSongEntity
import paige.navic.domain.local.Name
import paige.navic.domain.local.PreArtist
import paige.navic.domain.local.PreArtistsFrom
import paige.navic.domain.local.PreGenre
import paige.navic.domain.local.PreSong
import paige.navic.domain.local.localSongId
import kotlin.time.Duration.Companion.milliseconds

internal const val ROLE_TRACK = 0
internal const val ROLE_ALBUM = 1

fun PreSong.toLocalScanSong(): LocalScanSongEntity {
	val album = preAlbum
	return LocalScanSongEntity(
		songId = localSongId(uri),
		title = name.raw,
		track = track,
		discNumber = disc?.number,
		discSubtitle = disc?.name,
		year = date?.year,
		duration = durationMs.milliseconds,
		bitrateKbps = bitrateKbps,
		sampleRateHz = sampleRateHz,
		bitDepth = bitDepth,
		audioChannelCount = channelCount,
		replayGainAlbum = replayGainAdjustment.album,
		replayGainTrack = replayGainAdjustment.track,
		replayGainAlbumPeak = replayGainAdjustment.albumPeak,
		replayGainTrackPeak = replayGainAdjustment.trackPeak,
		fileSize = size,
		mimeType = format.mimeType,
		fileExtension = MimeTypeMap.getSingleton().getExtensionFromMimeType(format.mimeType),
		filePath = uri.toString(),
		addedMs = addedMs,
		coverId = cover?.id,
		albumOccurrenceKey = album.identityKey,
		albumNameKey = album.rawName?.lowercase().orEmpty(),
		albumMbid = album.musicBrainzId?.toString(),
		albumArtistSource = if (album.preArtists is PreArtistsFrom.Album) 1 else 0,
		albumArtistRawNamesKey = album.albumArtistRawNamesKey,
		albumArtistIdentityKey = album.preArtists.preArtists.joinToString("\u001f") {
			it.identityKey
		},
		albumId = album.albumId,
		albumDisplayName = album.name.knownRaw(),
		albumRawName = album.rawName
	)
}

fun PreArtist.toLocalScanArtist(scanSongId: Long, role: Int, position: Int) =
	LocalScanArtistEntity(
		scanSongId = scanSongId,
		role = role,
		position = position,
		occurrenceKey = identityKey,
		nameKey = rawName?.lowercase().orEmpty(),
		mbid = musicBrainzId?.toString(),
		rawName = rawName,
		displayName = name.knownRaw(),
		sortName = name.knownSort()
	)

fun PreGenre.toLocalScanGenre(scanSongId: Long, position: Int) =
	LocalScanGenreEntity(
		scanSongId = scanSongId,
		position = position,
		genreKey = rawName?.lowercase().orEmpty(),
		rawName = rawName,
		displayName = name.knownRaw()
	)

internal fun Name.knownRaw(): String? = (this as? Name.Known)?.raw

internal fun Name.knownSort(): String? = (this as? Name.Known)?.sort
