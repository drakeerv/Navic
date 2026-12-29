/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.database.query

import androidx.room3.RoomRawQuery
import paige.navic.domain.model.DomainFilter

fun toGenreSqlQuery(
	filters: Set<DomainFilter> = emptySet(),
	musicFolderId: String? = null
): RoomRawQuery {
	fun buildAlbumScope(tableAlias: String, args: MutableList<Any>): String {
		val conditions = mutableListOf(genreMatchSql(tableAlias, "GenreEntity.genreName"))
		if (filters.contains(DomainFilter.Downloaded)) {
			conditions.add(
				"NOT EXISTS (" +
					"SELECT 1 FROM SongEntity s " +
					"WHERE s.belongsToAlbumId = $tableAlias.albumId " +
					"AND s.songId NOT IN (SELECT songId FROM DownloadEntity WHERE status = 'DOWNLOADED')" +
					")"
			)
		}
		if (musicFolderId != null) {
			conditions.add("$tableAlias.musicFolderId = ?")
			args.add(musicFolderId)
		}
		return conditions.joinToString(" AND ")
	}

	val args = mutableListOf<Any>()
	val firstCoverScope = buildAlbumScope("a", args)
	val secondCoverScope = buildAlbumScope("a", args)
	val joinScope = buildAlbumScope("AlbumEntity", args)

	val sql = "SELECT GenreEntity.genreName, GenreEntity.songCount, " +
		"COUNT(AlbumEntity.albumId) AS albumCount, " +
		"(SELECT a.coverArtId FROM AlbumEntity a " +
		"WHERE $firstCoverScope AND a.coverArtId IS NOT NULL LIMIT 1) AS firstCoverArtId, " +
		"(SELECT a.coverArtId FROM AlbumEntity a " +
		"WHERE $secondCoverScope AND a.coverArtId IS NOT NULL LIMIT 1 OFFSET 1) AS secondCoverArtId " +
		"FROM GenreEntity " +
		"JOIN AlbumEntity ON $joinScope " +
		"GROUP BY GenreEntity.genreName " +
		"ORDER BY albumCount DESC, GenreEntity.genreName COLLATE NOCASE ASC"
	return createRoomRawQuery(sql, args)
}
