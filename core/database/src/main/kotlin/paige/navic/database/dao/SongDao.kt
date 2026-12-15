/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.database.dao

import androidx.paging.PagingSource
import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import androidx.room3.RawQuery
import androidx.room3.RoomRawQuery
import androidx.room3.Transaction
import androidx.room3.Upsert
import kotlinx.coroutines.flow.Flow
import paige.navic.core.common.util.Logger
import paige.navic.database.entity.QueueSong
import paige.navic.database.entity.SongEntity
import paige.navic.database.entity.SongPlayHistoryEntity
import kotlin.time.Duration
import kotlin.time.Instant

data class SongAnnotationRow(
	val songId: String,
	val starredAt: Instant?,
	val userRating: Int?,
	val playCount: Int,
	val averageRating: Float?,
	val moods: List<String>
)

data class SongPathRow(
	val songId: String,
	val filePath: String?,
	val duration: Duration
)

@Dao
interface SongDao {
	@RawQuery
	fun getPagedSongsByQuery(query: RoomRawQuery): PagingSource<Int, SongEntity>

	@Query(
		"""
		SELECT s.* FROM SongEntity s
		INNER JOIN PlaylistSongCrossRef ps ON s.songId = ps.songId
		WHERE ps.playlistId = :playlistId
		ORDER BY ps.position ASC
	"""
	)
	fun getPagedSongsByPlaylistId(playlistId: String): PagingSource<Int, SongEntity>

	@RawQuery
	suspend fun getSongIdsByQuery(query: RoomRawQuery): List<String>

	@RawQuery
	suspend fun getQueueSongsByQuery(query: RoomRawQuery): List<QueueSong>

	@Query("SELECT songId, starredAt, userRating, playCount, averageRating, moods FROM SongEntity WHERE songId IN (:ids)")
	suspend fun getSongAnnotations(ids: List<String>): List<SongAnnotationRow>

	@Query("SELECT * FROM SongEntity WHERE songId = :songId LIMIT 1")
	suspend fun getSongById(songId: String): SongEntity?

	@Query("SELECT * FROM SongEntity WHERE filePath = :filePath LIMIT 1")
	suspend fun getSongByFilePath(filePath: String): SongEntity?

	@Query("SELECT songId, filePath, duration FROM SongEntity")
	suspend fun getAllSongPaths(): List<SongPathRow>

	@Query("SELECT songId AS id, title, artistName, artistId, albumTitle, belongsToAlbumId AS albumId, artists, albumArtists, duration, coverArtId, filePath, fileExtension, bitRate, bitDepth, sampleRate, year, playCount, isExternal, explicitStatus, replayGain FROM SongEntity WHERE songId = :songId LIMIT 1")
	suspend fun getPlayableSongById(songId: String): QueueSong?

	@Query("SELECT * FROM SongEntity ORDER BY artistName COLLATE NOCASE, albumTitle COLLATE NOCASE, discNumber, trackNumber, title COLLATE NOCASE LIMIT :limit OFFSET :offset")
	suspend fun getSongsPage(limit: Int, offset: Int): List<SongEntity>

	@Query("SELECT songId AS id, title, artistName, artistId, albumTitle, belongsToAlbumId AS albumId, artists, albumArtists, duration, coverArtId, filePath, fileExtension, bitRate, bitDepth, sampleRate, year, playCount, isExternal, explicitStatus, replayGain FROM SongEntity ORDER BY artistName COLLATE NOCASE, albumTitle COLLATE NOCASE, discNumber, trackNumber, title COLLATE NOCASE LIMIT :limit OFFSET :offset")
	suspend fun getPlayableSongsPage(limit: Int, offset: Int): List<QueueSong>

	@Query("SELECT * FROM SongEntity WHERE starredAt IS NOT NULL ORDER BY starredAt DESC, title COLLATE NOCASE LIMIT :limit OFFSET :offset")
	suspend fun getStarredSongsPage(limit: Int, offset: Int): List<SongEntity>

	@Query("SELECT songId AS id, title, artistName, artistId, albumTitle, belongsToAlbumId AS albumId, artists, albumArtists, duration, coverArtId, filePath, fileExtension, bitRate, bitDepth, sampleRate, year, playCount, isExternal, explicitStatus, replayGain FROM SongEntity WHERE starredAt IS NOT NULL ORDER BY starredAt DESC, title COLLATE NOCASE LIMIT :limit OFFSET :offset")
	suspend fun getStarredPlayableSongsPage(limit: Int, offset: Int): List<QueueSong>

	@Query("SELECT SongEntity.songId AS id, SongEntity.title, SongEntity.artistName, SongEntity.artistId, SongEntity.albumTitle, SongEntity.belongsToAlbumId AS albumId, SongEntity.artists, SongEntity.albumArtists, SongEntity.duration, SongEntity.coverArtId, SongEntity.filePath, SongEntity.fileExtension, SongEntity.bitRate, SongEntity.bitDepth, SongEntity.sampleRate, SongEntity.year, SongEntity.playCount, SongEntity.isExternal, SongEntity.explicitStatus, SongEntity.replayGain FROM SongEntity INNER JOIN SongPlayHistoryEntity ON SongPlayHistoryEntity.songId = SongEntity.songId ORDER BY SongPlayHistoryEntity.playedAt DESC, SongEntity.title COLLATE NOCASE LIMIT :limit OFFSET :offset")
	suspend fun getRecentlyPlayedSongsPage(limit: Int, offset: Int): List<QueueSong>

	@Query("SELECT COUNT(*) FROM SongEntity")
	fun getSongCountFlow(): Flow<Int>

	@Upsert
	suspend fun insertSong(song: SongEntity)

	@Upsert
	suspend fun insertSongs(songs: List<SongEntity>)

	@Insert(onConflict = OnConflictStrategy.IGNORE)
	suspend fun insertSongsIgnoringConflicts(songs: List<SongEntity>)

	@Query("UPDATE SongEntity SET coverArtId = (SELECT AlbumEntity.coverArtId FROM AlbumEntity WHERE AlbumEntity.albumId = SongEntity.belongsToAlbumId) WHERE belongsToAlbumId IS NOT NULL AND (coverArtId IS NULL OR coverArtId = '' OR coverArtId LIKE 'al-%') AND EXISTS (SELECT 1 FROM AlbumEntity WHERE AlbumEntity.albumId = SongEntity.belongsToAlbumId AND AlbumEntity.coverArtId IS NOT NULL AND AlbumEntity.coverArtId != '')")
	suspend fun backfillAlbumCoverArtIds()

	@Upsert
	suspend fun recordPlay(play: SongPlayHistoryEntity)

	@Query("SELECT SUM(playCount) FROM SongEntity")
	fun getTotalPlayCount(): Flow<Int?>

	@Query("SELECT SUM(duration * playCount) FROM SongEntity")
	fun getTotalListeningTime(): Flow<Long?>

	@Query("SELECT * FROM SongEntity WHERE playCount > 0 ORDER BY (duration * playCount) DESC LIMIT :limit")
	fun getTopSongs(limit: Int): Flow<List<SongEntity>>

	@Query("SELECT * FROM SongEntity WHERE playCount > 0 ORDER BY playCount DESC LIMIT :limit")
	fun getTopSongsByPlayCount(limit: Int): Flow<List<SongEntity>>

	@Query("SELECT * FROM SongEntity WHERE starredAt IS NOT NULL")
	fun getStarredSongs(): Flow<List<SongEntity>>

	@Query(
		"""
		SELECT songId AS id, title, artistName, artistId, albumTitle, belongsToAlbumId AS albumId, artists, albumArtists, duration, coverArtId, filePath, fileExtension, bitRate, bitDepth, sampleRate, year, playCount, isExternal, explicitStatus, replayGain FROM SongEntity WHERE songId IN (
			SELECT songId FROM SongEntity WHERE starredAt IS NOT NULL
			UNION
			SELECT songId FROM SongEntity WHERE belongsToAlbumId IN (SELECT albumId FROM AlbumEntity WHERE starredAt IS NOT NULL)
			UNION
			SELECT songId FROM PlaylistSongCrossRef WHERE playlistId IN (SELECT playlistId FROM PlaylistEntity WHERE starredAt IS NOT NULL)
			UNION
			SELECT songId FROM SongEntity WHERE artistId IN (SELECT artistId FROM ArtistEntity WHERE starredAt IS NOT NULL)
		)
		ORDER BY title COLLATE NOCASE ASC
	"""
	)
	fun getAllStarredSongsFlow(): Flow<List<QueueSong>>

	@Query(
		"""
		SELECT DISTINCT songId FROM (
			SELECT songId FROM SongEntity WHERE starredAt IS NOT NULL
			UNION
			SELECT songId FROM SongEntity WHERE belongsToAlbumId IN (SELECT albumId FROM AlbumEntity WHERE starredAt IS NOT NULL)
			UNION
			SELECT songId FROM PlaylistSongCrossRef WHERE playlistId IN (SELECT playlistId FROM PlaylistEntity WHERE starredAt IS NOT NULL)
			UNION
			SELECT songId FROM SongEntity WHERE artistId IN (SELECT artistId FROM ArtistEntity WHERE starredAt IS NOT NULL)
		)
	"""
	)
	fun getAllStarredSongIdsFlow(): Flow<List<String>>

	@Query("SELECT belongsToAlbumId FROM SongEntity WHERE playCount > 0 GROUP BY belongsToAlbumId ORDER BY SUM(duration * playCount) DESC LIMIT :limit")
	fun getTopAlbumIds(limit: Int): Flow<List<String>>

	@Query("SELECT belongsToAlbumId FROM SongEntity WHERE playCount > 0 GROUP BY belongsToAlbumId ORDER BY SUM(playCount) DESC LIMIT :limit")
	fun getTopAlbumIdsByPlayCount(limit: Int): Flow<List<String>>

	@Query("SELECT artistId FROM SongEntity WHERE playCount > 0 GROUP BY artistId ORDER BY SUM(duration * playCount) DESC LIMIT :limit")
	fun getTopArtistIds(limit: Int): Flow<List<String>>

	@Query("SELECT artistId FROM SongEntity WHERE playCount > 0 GROUP BY artistId ORDER BY SUM(playCount) DESC LIMIT :limit")
	fun getTopArtistIdsByPlayCount(limit: Int): Flow<List<String>>

	@Query("SELECT SUM(playCount) FROM SongEntity WHERE artistId = :artistId")
	fun getArtistPlayCount(artistId: String): Flow<Int?>

	@Query("SELECT SUM(duration * playCount) FROM SongEntity WHERE artistId = :artistId")
	fun getArtistListeningTime(artistId: String): Flow<Long?>

	@Query("SELECT SUM(duration * playCount) FROM SongEntity WHERE belongsToAlbumId = :albumId")
	fun getAlbumListeningTime(albumId: String): Flow<Long?>

	@Query("SELECT * FROM SongEntity WHERE belongsToAlbumId = :albumId")
	suspend fun getSongsByAlbumId(albumId: String): List<SongEntity>

	@Query(
		"""
		SELECT * FROM SongEntity 
		WHERE (artistId = :artistId OR (artistName IS NOT NULL AND LOWER(artistName) = LOWER(:artistName)) OR artists LIKE '%' || :artistId || '^' || :artistName || '%')
		AND (belongsToAlbumId IS NULL OR belongsToAlbumId NOT IN (:excludedAlbumIds))
		ORDER BY playCount DESC, LOWER(title) ASC
	"""
	)
	suspend fun getAppearsOnSongsForArtistInternal(
		artistId: String,
		artistName: String,
		excludedAlbumIds: List<String>
	): List<SongEntity>

	@Query(
		"""
		SELECT * FROM SongEntity 
		WHERE (artistId = :artistId OR (artistName IS NOT NULL AND LOWER(artistName) = LOWER(:artistName)) OR artists LIKE '%' || :artistId || '^' || :artistName || '%')
		ORDER BY playCount DESC, LOWER(title) ASC
	"""
	)
	suspend fun getAppearsOnSongsForArtistAll(
		artistId: String,
		artistName: String
	): List<SongEntity>

	@Transaction
	suspend fun getAppearsOnSongsForArtist(
		artistId: String,
		artistName: String,
		excludedAlbumIds: List<String>
	): List<SongEntity> {
		return if (excludedAlbumIds.isEmpty()) {
			getAppearsOnSongsForArtistAll(artistId, artistName)
		} else {
			getAppearsOnSongsForArtistInternal(artistId, artistName, excludedAlbumIds)
		}
	}

	@Query("DELETE FROM SongEntity WHERE songId = :songId")
	suspend fun deleteSong(songId: String)

	// TODO
	@Query("SELECT EXISTS(SELECT 1 FROM SongEntity WHERE songId = :songId AND starredAt IS NOT NULL)")
	suspend fun isSongStarred(songId: String): Boolean

	@Query("SELECT userRating FROM SongEntity WHERE songId = :songId")
	suspend fun getSongRating(songId: String): Int?

	@Query("UPDATE SongEntity SET starredAt = :starredAt WHERE songId = :songId")
	suspend fun updateSongStarredAt(songId: String, starredAt: Instant?)

	@Query("UPDATE SongEntity SET userRating = :userRating WHERE songId = :songId")
	suspend fun updateSongRating(songId: String, userRating: Int?)

	@Query("UPDATE SongEntity SET playCount = playCount + 1 WHERE songId = :songId")
	suspend fun incrementPlayCount(songId: String)

	@Query("DELETE FROM SongEntity")
	suspend fun clearAllSongs()

	@Query("DELETE FROM SongPlayHistoryEntity")
	suspend fun clearAllPlayHistory()

	@Query("SELECT songId FROM SongEntity")
	suspend fun getAllSongIds(): List<String>

	@Query("SELECT * FROM SongEntity WHERE songId IN (:ids)")
	suspend fun getSongsByIds(ids: List<String>): List<SongEntity>

	@Query("SELECT songId FROM SongEntity WHERE songId IN (:ids)")
	suspend fun getExistingSongIds(ids: List<String>): List<String>

	@Query("SELECT songId AS id, title, artistName, artistId, albumTitle, belongsToAlbumId AS albumId, artists, albumArtists, duration, coverArtId, filePath, fileExtension, bitRate, bitDepth, sampleRate, year, playCount, isExternal, explicitStatus, replayGain FROM SongEntity WHERE songId IN (:ids)")
	suspend fun getQueueSongsByIds(ids: List<String>): List<QueueSong>

	@Query(
		"""
		SELECT songId AS id, title, artistName, artistId, albumTitle, belongsToAlbumId AS albumId, artists, albumArtists, duration, coverArtId, filePath, fileExtension, bitRate, bitDepth, sampleRate, year, playCount, isExternal, explicitStatus, replayGain FROM SongEntity
		WHERE (:downloadedOnly = 0 OR songId IN (SELECT songId FROM DownloadEntity WHERE status = 'DOWNLOADED' AND filePath IS NOT NULL))
		ORDER BY RANDOM() LIMIT :count
		"""
	)
	suspend fun getRandomSongsList(count: Int, downloadedOnly: Boolean = false): List<QueueSong>

	@Query(
		"""
		SELECT songId AS id, title, artistName, artistId, albumTitle, belongsToAlbumId AS albumId, artists, albumArtists, duration, coverArtId, filePath, fileExtension, bitRate, bitDepth, sampleRate, year, playCount, isExternal, explicitStatus, replayGain FROM SongEntity
		WHERE songId NOT IN (:excludeIds)
		AND (:downloadedOnly = 0 OR songId IN (SELECT songId FROM DownloadEntity WHERE status = 'DOWNLOADED' AND filePath IS NOT NULL))
		ORDER BY RANDOM() LIMIT :count
		"""
	)
	suspend fun getRandomSongsListExcluding(
		count: Int,
		excludeIds: List<String>,
		downloadedOnly: Boolean = false
	): List<QueueSong>

	@Query("SELECT * FROM SongEntity WHERE title LIKE '%' || :query || '%' COLLATE NOCASE LIMIT :limit OFFSET :offset")
	suspend fun searchSongsPage(query: String, limit: Int, offset: Int): List<SongEntity>

	@Query("SELECT songId AS id, title, artistName, artistId, albumTitle, belongsToAlbumId AS albumId, artists, albumArtists, duration, coverArtId, filePath, fileExtension, bitRate, bitDepth, sampleRate, year, playCount, isExternal, explicitStatus, replayGain FROM SongEntity WHERE title LIKE '%' || :query || '%' COLLATE NOCASE LIMIT :limit OFFSET :offset")
	suspend fun searchPlayableSongsPage(query: String, limit: Int, offset: Int): List<QueueSong>

	@Query("SELECT * FROM SongEntity WHERE title LIKE '%' || :query || '%' COLLATE NOCASE")
	suspend fun searchSongsList(query: String): List<SongEntity>

	@Query("SELECT COUNT(*) FROM SongEntity WHERE title LIKE '%' || :query || '%' COLLATE NOCASE")
	suspend fun searchSongCount(query: String): Int

	@Query(
		"""
		SELECT * FROM SongEntity
		WHERE belongsToAlbumId = :albumId
		ORDER BY discNumber, trackNumber, title COLLATE NOCASE
		LIMIT :limit OFFSET :offset
	"""
	)
	suspend fun getAlbumSongs(albumId: String, limit: Int, offset: Int): List<SongEntity>

	@Query(
		"""
		SELECT songId AS id, title, artistName, artistId, albumTitle, belongsToAlbumId AS albumId, artists, albumArtists, duration, coverArtId, filePath, fileExtension, bitRate, bitDepth, sampleRate, year, playCount, isExternal, explicitStatus, replayGain FROM SongEntity
		WHERE belongsToAlbumId = :albumId
		ORDER BY discNumber, trackNumber, title COLLATE NOCASE
		LIMIT :limit OFFSET :offset
	"""
	)
	suspend fun getAlbumPlayableSongs(albumId: String, limit: Int, offset: Int): List<QueueSong>

	@Transaction
	suspend fun updateSongsByAlbumId(albumId: String, remoteSongs: List<SongEntity>) {
		val remoteIds = remoteSongs.map { it.songId }.toSet()
		getSongsByAlbumId(albumId).forEach { localSong ->
			if (localSong.songId !in remoteIds) {
				Logger.w("SongDao", "song ${localSong.songId} no longer belongs to album $albumId")
				deleteSong(localSong.songId)
			}
		}
		insertSongs(remoteSongs)
	}

	@Transaction
	suspend fun deleteObsoleteSongs(remoteIds: Set<String>) {
		getAllSongIds().forEach { localId ->
			if (localId !in remoteIds) {
				Logger.w("SongDao", "song $localId no longer exists remotely")
				deleteSong(localId)
			}
		}
	}

	@Query(
		"""
		SELECT * FROM SongEntity
		WHERE (
			(:artistId != '' AND artistId = :artistId)
			OR (:artistName != '' AND artistName IS NOT NULL AND LOWER(artistName) = LOWER(:artistName))
		)
		AND songId NOT IN (:excludeIds)
		AND (:downloadedOnly = 0 OR songId IN (SELECT songId FROM DownloadEntity WHERE status = 'DOWNLOADED' AND filePath IS NOT NULL))
		ORDER BY RANDOM()
		LIMIT :limit
	"""
	)
	suspend fun getRecommendationCandidatesByArtist(
		artistId: String,
		artistName: String,
		excludeIds: List<String>,
		limit: Int = 30,
		downloadedOnly: Boolean = false
	): List<SongEntity>

	@Query(
		"""
		SELECT * FROM SongEntity
		WHERE (genre LIKE '%' || :genreKeyword || '%' OR genres LIKE '%' || :genreKeyword || '%')
		AND songId NOT IN (:excludeIds)
		AND (:downloadedOnly = 0 OR songId IN (SELECT songId FROM DownloadEntity WHERE status = 'DOWNLOADED' AND filePath IS NOT NULL))
		ORDER BY RANDOM()
		LIMIT :limit
	"""
	)
	suspend fun getRecommendationCandidatesByGenre(
		genreKeyword: String,
		excludeIds: List<String>,
		limit: Int = 30,
		downloadedOnly: Boolean = false
	): List<SongEntity>

	@Query(
		"""
		SELECT DISTINCT ps2.songId
		FROM PlaylistSongCrossRef ps1
		JOIN PlaylistSongCrossRef ps2 ON ps1.playlistId = ps2.playlistId
		WHERE ps1.songId = :songId AND ps2.songId != :songId AND ps2.songId NOT IN (:excludeIds)
		AND (:downloadedOnly = 0 OR ps2.songId IN (SELECT songId FROM DownloadEntity WHERE status = 'DOWNLOADED' AND filePath IS NOT NULL))
		LIMIT :limit
	"""
	)
	suspend fun getCoOccurringSongIds(
		songId: String,
		excludeIds: List<String>,
		limit: Int = 30,
		downloadedOnly: Boolean = false
	): List<String>

	@Query(
		"""
		SELECT * FROM SongEntity
		WHERE songId NOT IN (:excludeIds)
		AND (:downloadedOnly = 0 OR songId IN (SELECT songId FROM DownloadEntity WHERE status = 'DOWNLOADED' AND filePath IS NOT NULL))
		ORDER BY RANDOM()
		LIMIT :limit
	"""
	)
	suspend fun getRecommendationPool(
		excludeIds: List<String>,
		limit: Int = 50,
		downloadedOnly: Boolean = false
	): List<SongEntity>
}
