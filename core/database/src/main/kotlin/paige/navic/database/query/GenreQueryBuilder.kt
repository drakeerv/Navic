/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.database.query

import androidx.room3.RoomRawQuery
import paige.navic.domain.model.DomainFilter

fun toGenreSqlQuery(filters: Set<DomainFilter> = emptySet()): RoomRawQuery {
	val albumMatch =
		"(AlbumEntity.genre = GenreEntity.genreName " +
			"OR AlbumEntity.genres LIKE '%' || GenreEntity.genreName || '%')"
	val downloadedMatch = if (filters.contains(DomainFilter.Downloaded)) {
		" AND EXISTS (" +
			"SELECT 1 FROM AlbumEntity WHERE $albumMatch " +
			"AND NOT EXISTS (" +
			"SELECT 1 FROM SongEntity s WHERE s.belongsToAlbumId = AlbumEntity.albumId " +
			"AND s.songId NOT IN (SELECT songId FROM DownloadEntity WHERE status = 'DOWNLOADED')" +
			"))"
	} else {
		""
	}
	val sql = "SELECT GenreEntity.*, " +
		"(SELECT AlbumEntity.coverArtId FROM AlbumEntity " +
		"WHERE $albumMatch AND AlbumEntity.coverArtId IS NOT NULL LIMIT 1) AS firstCoverArtId, " +
		"(SELECT AlbumEntity.coverArtId FROM AlbumEntity " +
		"WHERE $albumMatch AND AlbumEntity.coverArtId IS NOT NULL LIMIT 1 OFFSET 1) AS secondCoverArtId " +
		"FROM GenreEntity WHERE EXISTS (" +
		"SELECT 1 FROM AlbumEntity WHERE $albumMatch" +
		")$downloadedMatch ORDER BY albumCount DESC"
	return createRoomRawQuery(sql, emptyList())
}
