/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.domain.server.navidrome.api

import paige.navic.domain.model.DomainAlbum
import paige.navic.domain.model.DomainArtist
import paige.navic.domain.model.DomainContributor
import paige.navic.domain.model.DomainDiscTitle
import paige.navic.domain.model.DomainExplicitStatus
import paige.navic.domain.model.DomainGenre
import paige.navic.domain.model.DomainPlaylist
import paige.navic.domain.model.DomainReplayGain
import paige.navic.domain.model.DomainSong
import paige.navic.domain.model.DomainSongArtist
import paige.navic.domain.server.navidrome.api.domain.NavidromeAlbum
import paige.navic.domain.server.navidrome.api.domain.NavidromeArtist
import paige.navic.domain.server.navidrome.api.domain.NavidromeGenre
import paige.navic.domain.server.navidrome.api.domain.NavidromeParticipant
import paige.navic.domain.server.navidrome.api.domain.NavidromePlaylist
import paige.navic.domain.server.navidrome.api.domain.NavidromeSong
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

private val NAVIGABLE_ROLES = listOf("composer", "performer", "lyricist", "arranger")

/** navidrome omits empty fields, so a missing timestamp is just "never". */
private fun String?.toInstantOrNull(): Instant? =
	this?.takeIf(String::isNotBlank)?.let { runCatching { Instant.parse(it) }.getOrNull() }

private fun Double?.toDuration(): Duration = (this ?: 0.0).coerceAtLeast(0.0).seconds

/**
 * older navidrome versions don't expose imageHash in the native api; they version artwork ids
 * with the unix timestamp in hex instead, matching ArtworkID.String()
 */
private fun artworkId(
	prefix: String,
	id: String,
	imageHash: String?,
	updatedAt: String?
): String {
	val suffix = imageHash?.takeIf(String::isNotBlank)
		?: updatedAt.toInstantOrNull()?.epochSeconds?.toString(16)
	return if (suffix != null) "$prefix-${id}_$suffix" else "$prefix-$id"
}

fun NavidromeAlbum.toDomain(songs: List<DomainSong> = emptyList()): DomainAlbum {
	val coverArtId = artworkId("al", id, imageHash, updatedAt)
	val year = maxYear?.takeIf { it > 0 } ?: minYear?.takeIf { it > 0 }

	return DomainAlbum(
		id = id,
		name = name,
		artistName = albumArtist,
		artistId = albumArtistId.orEmpty(),
		displayArtist = albumArtist,
		year = year,
		coverArtId = coverArtId,
		genre = genre?.takeIf(String::isNotBlank) ?: genres?.firstOrNull()?.name,
		genres = genres.orEmpty().map { it.name },
		songCount = songCount ?: 0,
		duration = duration.toDuration(),
		createdAt = createdAt.toInstantOrNull() ?: Instant.DISTANT_PAST,
		starredAt = starredAt.toInstantOrNull().takeIf { starred == true },
		lastPlayedAt = playDate.toInstantOrNull(),
		playCount = playCount ?: 0,
		userRating = rating,
		version = null,
		musicBrainzId = tags.orEmpty()["musicbrainz_albumid"]?.firstOrNull(),
		songs = songs,
		isExternal = false,
		discTitles = discs.orEmpty()
			.filterValues(String::isNotBlank)
			.map { [disc, title] ->
				DomainDiscTitle(disc.toIntOrNull() ?: 1, title, coverArtId)
			}
			.sortedBy { it.disc },
		musicFolderId = libraryId?.takeIf { it > 0 }?.toString()
	)
}

fun NavidromeSong.toDomain(): DomainSong {
	val albumCoverId = albumId?.let { albumId ->
		imageHash?.let { "al-${albumId}_$it" } ?: "al-$albumId"
	}
	val coverArtId = if (hasCoverArt == true) {
		artworkId("mf", id, imageHash, updatedAt)
	} else {
		albumCoverId
	}

	val artists = participants.orEmpty()["artist"].toSongArtists().ifEmpty {
		listOfNotNull(artistId?.let { DomainSongArtist(it, artist.orEmpty()) })
	}
	val albumArtists = participants.orEmpty()["albumartist"].toSongArtists().ifEmpty {
		listOfNotNull(albumArtistId?.let { DomainSongArtist(it, albumArtist.orEmpty()) })
	}

	val replayGain = if (rgAlbumGain != null || rgTrackGain != null) {
		DomainReplayGain(
			albumGain = rgAlbumGain?.toFloat(),
			albumPeak = rgAlbumPeak?.toFloat(),
			trackGain = rgTrackGain?.toFloat(),
			trackPeak = rgTrackPeak?.toFloat()
		)
	} else {
		null
	}

	return DomainSong(
		id = id,
		title = title.orEmpty(),
		artistName = artist ?: albumArtist,
		artistId = artistId ?: albumArtistId.orEmpty(),
		albumTitle = album,
		albumId = albumId,
		parentId = folderId,
		comment = tags.orEmpty()["comment"]?.firstOrNull(),
		trackNumber = trackNumber,
		discNumber = discNumber,
		isrc = tags.orEmpty()["isrc"].orEmpty(),
		year = year?.takeIf { it > 0 },
		genre = genre?.takeIf(String::isNotBlank) ?: genres?.firstOrNull()?.name,
		genres = genres.orEmpty().map { it.name },
		moods = emptyList(),
		duration = duration.toDuration(),
		bpm = bpm ?: tags.orEmpty()["bpm"]?.firstOrNull()?.toIntOrNull(),
		contributors = NAVIGABLE_ROLES.flatMap { role ->
			participants.orEmpty()[role].toSongArtists().map { artist ->
				DomainContributor(
					role.replaceFirstChar(Char::uppercase),
					null,
					artist.id,
					artist.name
				)
			}
		},
		playCount = playCount ?: 0,
		userRating = rating,
		averageRating = averageRating?.toFloat(),
		bitRate = bitRate,
		bitDepth = bitDepth,
		sampleRate = sampleRate,
		audioChannelCount = channels,
		replayGain = replayGain,
		fileSize = size ?: 0,
		fileExtension = suffix,
		mimeType = null,
		filePath = absolutePath,
		starredAt = starredAt.toInstantOrNull().takeIf { starred == true },
		coverArtId = coverArtId,
		musicBrainzId = mbzRecordingID ?: tags.orEmpty()["musicbrainz_trackid"]?.firstOrNull(),
		explicitStatus = when (explicitStatus) {
			"explicit" -> DomainExplicitStatus.Explicit
			"clean" -> DomainExplicitStatus.Clean
			else -> DomainExplicitStatus.Unknown
		},
		artists = artists,
		albumArtists = albumArtists,
		isExternal = false,
		musicFolderId = libraryId?.takeIf { it > 0 }?.toString()
	)
}

private fun List<NavidromeParticipant>?.toSongArtists(): List<DomainSongArtist> =
	this.orEmpty().mapNotNull { participant ->
		val id = participant.id ?: return@mapNotNull null
		val name = participant.name ?: return@mapNotNull null
		DomainSongArtist(id, name)
	}

fun NavidromeArtist.toDomain(): DomainArtist = DomainArtist(
	id = id,
	name = name.orEmpty(),
	albumCount = albumCount ?: 0,
	coverArtId = artworkId("ar", id, imageHash, updatedAt),
	artistImageUrl = smallImageUrl ?: mediumImageUrl ?: largeImageUrl,
	starredAt = starredAt.toInstantOrNull().takeIf { starred == true },
	userRating = rating,
	sortName = orderArtistName,
	musicBrainzId = null,
	externalUrl = externalUrl,
	biography = biography
)

fun NavidromePlaylist.toDomain(songs: List<DomainSong> = emptyList()): DomainPlaylist =
	DomainPlaylist(
		id = id,
		name = name.orEmpty(),
		owner = ownerName,
		comment = comment,
		coverArtId = "pl-$id",
		songCount = songCount ?: 0,
		duration = duration.toDuration(),
		createdAt = createdAt.toInstantOrNull() ?: Instant.DISTANT_PAST,
		modifiedAt = updatedAt.toInstantOrNull() ?: createdAt.toInstantOrNull()
		?: Instant.DISTANT_PAST,
		public = public,
		// smart playlists are the only ones navidrome keeps read only
		readOnly = rules != null,
		allowedUsers = emptyList(),
		validUntil = null,
		starredAt = null,
		songs = songs
	)

fun NavidromeGenre.toDomain(): DomainGenre = DomainGenre(
	name = name,
	albumCount = 0,
	songCount = 0,
	coverArtIds = emptyList()
)
