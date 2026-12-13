/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.database.mapper

import paige.navic.database.entity.ArtistEntity
import paige.navic.domain.model.DomainArtist

fun ArtistEntity.toDomainModel() = DomainArtist(
	id = this.artistId,
	name = this.name,
	albumCount = this.albumCount,
	coverArtId = this.coverArtId,
	artistImageUrl = this.artistImageUrl,
	starredAt = this.starredAt,
	userRating = this.userRating,
	sortName = this.sortName,
	musicBrainzId = this.musicBrainzId,
	externalUrl = this.externalUrl,
	listeners = this.listeners,
	location = this.location,
	bornYear = this.bornYear,
	yearsActive = this.yearsActive,
	genres = this.genres,
	metadataFetchedAt = this.metadataFetchedAt,
	roles = this.roles,
	biography = this.biography,
	similarArtistIds = this.similarArtistIds,
	musicFolderId = this.musicFolderId
)

fun DomainArtist.toEntity() = ArtistEntity(
	artistId = this.id,
	name = this.name,
	albumCount = this.albumCount,
	coverArtId = this.coverArtId,
	artistImageUrl = this.artistImageUrl,
	starredAt = this.starredAt,
	userRating = this.userRating,
	sortName = this.sortName,
	musicBrainzId = this.musicBrainzId,
	externalUrl = this.externalUrl,
	listeners = this.listeners,
	location = this.location,
	bornYear = this.bornYear,
	yearsActive = this.yearsActive,
	genres = this.genres,
	metadataFetchedAt = this.metadataFetchedAt,
	roles = this.roles,
	biography = this.biography,
	similarArtistIds = this.similarArtistIds,
	musicFolderId = this.musicFolderId
)
