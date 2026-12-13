/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.domain.server.navidrome.api.domain

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@Serializable
data class NavidromeAlbum(
	val id: String,
	val libraryId: Int? = null,
	val name: String? = null,
	val albumArtistId: String? = null,
	val albumArtist: String? = null,
	val imageHash: String? = null,
	val songCount: Int? = null,
	val duration: Double? = null,
	val size: Long? = null,
	val minYear: Int? = null,
	val maxYear: Int? = null,
	val date: String? = null,
	val genre: String? = null,
	val genres: List<NavidromeGenreRef>? = null,
	val discs: Map<String, String>? = null,
	val explicitStatus: String? = null,
	val compilation: Boolean? = null,
	val tags: Map<String, List<String>>? = null,
	val participants: Map<String, List<NavidromeParticipant>>? = null,
	val rating: Int? = null,
	val averageRating: Double? = null,
	val starred: Boolean? = null,
	val starredAt: String? = null,
	val playCount: Int? = null,
	val playDate: String? = null,
	val createdAt: String? = null,
	val updatedAt: String? = null
)

@Serializable
data class NavidromeSong(
	val id: String,
	val libraryId: Int? = null,
	val title: String? = null,
	val album: String? = null,
	val albumId: String? = null,
	val albumArtistId: String? = null,
	val albumArtist: String? = null,
	val artistId: String? = null,
	val artist: String? = null,
	val libraryPath: String? = null,
	val path: String? = null,
	val folderId: String? = null,
	val imageHash: String? = null,
	val hasCoverArt: Boolean? = null,
	val trackNumber: Int? = null,
	val discNumber: Int? = null,
	val year: Int? = null,
	val date: String? = null,
	val size: Long? = null,
	val suffix: String? = null,
	val duration: Double? = null,
	val bitRate: Int? = null,
	val sampleRate: Int? = null,
	val bitDepth: Int? = null,
	val channels: Int? = null,
	val genre: String? = null,
	val genres: List<NavidromeGenreRef>? = null,
	val explicitStatus: String? = null,
	val compilation: Boolean? = null,
	val tags: Map<String, List<String>>? = null,
	val participants: Map<String, List<NavidromeParticipant>>? = null,
	val rgAlbumGain: Double? = null,
	val rgAlbumPeak: Double? = null,
	val rgTrackGain: Double? = null,
	val rgTrackPeak: Double? = null,
	val rating: Int? = null,
	val averageRating: Double? = null,
	val starred: Boolean? = null,
	val starredAt: String? = null,
	val playCount: Int? = null,
	val playDate: String? = null,
	val bpm: Int? = null,
	val mbzRecordingID: String? = null,
	val bookmarkPosition: Int? = null,
	val createdAt: String? = null,
	val updatedAt: String? = null
) {
	val absolutePath: String?
		get() {
			val path = path ?: return null
			val root = libraryPath ?: return path
			val separator = if (root.contains('\\')) "\\" else "/"
			return root.trimEnd('/', '\\') + separator + path.trimStart('/', '\\')
		}
}

@Serializable
data class NavidromeArtist(
	val id: String,
	val name: String? = null,
	val albumCount: Int? = null,
	val songCount: Int? = null,
	val imageHash: String? = null,
	val biography: String? = null,
	val smallImageUrl: String? = null,
	val mediumImageUrl: String? = null,
	val largeImageUrl: String? = null,
	val externalUrl: String? = null,
	val orderArtistName: String? = null,
	val rating: Int? = null,
	val starred: Boolean? = null,
	val starredAt: String? = null,
	val playCount: Int? = null,
	val createdAt: String? = null,
	val updatedAt: String? = null
)

@Serializable
data class NavidromeGenre(val id: String, val name: String)

@Serializable
data class NavidromeGenreRef(val id: String? = null, val name: String)

/** participants are grouped by role: albumartist, artist, composer, performer, ... */
@Serializable
data class NavidromeParticipant(
	val id: String? = null,
	val name: String? = null,
	val missing: Boolean? = null
)

@Serializable
data class NavidromePlaylist(
	val id: String,
	val name: String? = null,
	val comment: String? = null,
	val duration: Double? = null,
	val size: Long? = null,
	val songCount: Int? = null,
	val ownerName: String? = null,
	val ownerId: String? = null,
	val public: Boolean? = null,
	val path: String? = null,
	val sync: Boolean? = null,
	val uploadedImage: String? = null,
	val imageHash: String? = null,
	val imageAbsent: Boolean? = null,
	val createdAt: String? = null,
	val updatedAt: String? = null,
	val rules: JsonElement? = null,
	val evaluatedAt: String? = null
)
