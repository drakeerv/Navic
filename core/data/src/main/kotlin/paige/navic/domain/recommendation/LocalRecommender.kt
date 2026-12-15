/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.domain.recommendation

import paige.navic.core.common.util.Logger
import paige.navic.database.dao.SongDao
import paige.navic.database.entity.QueueSong
import paige.navic.database.entity.SongEntity
import paige.navic.database.entity.toQueueSong
import paige.navic.database.mapper.toDomainModel
import kotlin.math.pow
import kotlin.time.Clock

class LocalRecommender(
	private val songDao: SongDao,
	private val feedbackStore: RecommenderFeedbackStore? = null
) {
	suspend fun getRecommendationForSeeds(
		seedIds: List<String>,
		excludeIds: List<String>,
		downloadedOnly: Boolean = false
	): QueueSong? {
		feedbackStore?.awaitLoaded()
		val now = Clock.System.now().toEpochMilliseconds()
		val wanted = seedIds.distinct().take(10)
		val byId = songDao.getSongsByIds(wanted).associateBy { it.songId }
		val seeds = wanted.mapNotNull { byId[it] }
			.filter { (feedbackStore?.effective("song:${it.songId}", now) ?: 0.0) > -0.5 }
			.take(RecommenderConfig.MAX_SEEDS)

		val exclude = (excludeIds.takeLast(RecommenderConfig.MAX_EXCLUDE) + wanted).distinct()
		if (seeds.isEmpty()) return randomSong(exclude, downloadedOnly)

		val weights = RecommenderConfig.SEED_WEIGHTS.take(seeds.size)
		val profile = TasteProfile.build(seeds, weights)

		val candidates = mutableMapOf<String, SongEntity>()

		seeds.filter { it.artistId.isNotEmpty() || !it.artistName.isNullOrBlank() }
			.distinctBy { artistKey(it) }
			.take(2)
			.forEach { seed ->
				songDao.getRecommendationCandidatesByArtist(
					artistId = seed.artistId,
					artistName = seed.artistName.orEmpty(),
					excludeIds = exclude,
					limit = RecommenderConfig.CANDIDATES_PER_QUERY,
					downloadedOnly = downloadedOnly
				).forEach { candidates[it.songId] = it }
			}

		val likedArtistKeys = feedbackStore?.getTopLikedArtistKeys(limit = 2, now = now).orEmpty()
		likedArtistKeys.forEach { artistKey ->
			songDao.getRecommendationCandidatesByArtist(
				artistId = artistKey,
				artistName = artistKey,
				excludeIds = exclude,
				limit = 20,
				downloadedOnly = downloadedOnly
			).forEach { candidates[it.songId] = it }
		}

		profile.genres.entries.sortedByDescending { it.value }.take(3).forEach { [genre, _] ->
			songDao.getRecommendationCandidatesByGenre(
				genreKeyword = genre,
				excludeIds = exclude,
				limit = RecommenderConfig.CANDIDATES_PER_QUERY,
				downloadedOnly = downloadedOnly
			).forEach { candidates[it.songId] = it }
		}

		val coWeights = mutableMapOf<String, Double>()
		val coSeeds = seeds.take(3)
		coSeeds.forEachIndexed { i, seed ->
			songDao.getCoOccurringSongIds(
				seed.songId,
				exclude,
				limit = RecommenderConfig.CANDIDATES_PER_QUERY,
				downloadedOnly = downloadedOnly
			)
				.forEach { id -> coWeights[id] = (coWeights[id] ?: 0.0) + weights[i] }
		}
		val coTotal = weights.take(coSeeds.size).sum()
		if (coWeights.isNotEmpty()) {
			songDao.getSongsByIds(coWeights.keys.toList()).forEach { candidates[it.songId] = it }
		}

		if (candidates.size < 10) {
			songDao.getRecommendationPool(exclude, limit = 50, downloadedOnly = downloadedOnly)
				.forEach { candidates.putIfAbsent(it.songId, it) }
		}
		if (candidates.isEmpty()) return randomSong(exclude, downloadedOnly)

		val recentArtists = seeds.take(3).map { artistKey(it) }

		val scored = candidates.values.map { c ->
			val cGenres = extractGenres(c.genre, c.genres)
			val cArtistKey = artistKey(c)
			val feedbackMult =
				feedbackStore?.candidateMultiplier(c.songId, cArtistKey, cGenres, now) ?: 1.0

			val score = scoreCandidate(
				candidate = c,
				profile = profile,
				feedbackMultiplier = feedbackMult,
				recentArtists = recentArtists,
				coWeights = coWeights,
				coTotal = coTotal
			)

			c to score
		}

		val topFive = scored.sortedByDescending { it.second }.take(5)
		topFive.forEachIndexed { idx, [song, score] ->
			Logger.i(
				"LocalRecommender",
				"Top candidate $idx: ${song.title} - ${song.artistName} (score=%.3f)".format(score)
			)
		}

		val maxScore = scored.maxOf { it.second }
		if (maxScore <= 0.0) return scored.random().first.toDomainModel().toQueueSong()

		val pool = scored.sortedByDescending { it.second }
			.take(RecommenderConfig.TOP_N)
			.filter { it.second >= maxScore * 0.4 }

		val picked = pickWeighted(pool) { it.second * it.second }.first
		return picked.toDomainModel().toQueueSong()
	}

	private suspend fun randomSong(
		excludeIds: List<String> = emptyList(),
		downloadedOnly: Boolean = false
	): QueueSong? {
		return if (excludeIds.isNotEmpty()) {
			songDao.getRandomSongsListExcluding(1, excludeIds, downloadedOnly).firstOrNull()
				?: songDao.getRandomSongsList(1, downloadedOnly).firstOrNull()
		} else {
			songDao.getRandomSongsList(1, downloadedOnly).firstOrNull()
		}
	}
}

internal fun scoreCandidate(
	candidate: SongEntity,
	profile: TasteProfile,
	feedbackMultiplier: Double,
	recentArtists: List<String>,
	coWeights: Map<String, Double>,
	coTotal: Double
): Double {
	val cGenres = candidate.tagSet { it.genres.ifEmpty { listOfNotNull(it.genre) } }
	val cMoods = candidate.tagSet { it.moods }

	var sim = 0.0
	sim += RecommenderConfig.W_GENRE * (if (cGenres.isEmpty() || profile.genres.isEmpty()) RecommenderConfig.MISSING_DATA_VALUE
	else overlap(profile.genres, cGenres))
	sim += RecommenderConfig.W_MOOD * (if (cMoods.isEmpty() || profile.moods.isEmpty()) RecommenderConfig.MISSING_DATA_VALUE
	else overlap(profile.moods, cMoods))
	sim += RecommenderConfig.W_ARTIST * (profile.artists[artistKey(candidate)] ?: 0.0)
	sim += RecommenderConfig.W_COOCCUR * (if (coTotal > 0) (coWeights[candidate.songId]
		?: 0.0) / coTotal else 0.0).coerceIn(0.0, 1.0)
	sim += RecommenderConfig.W_YEAR * yearScore(profile.year, candidate.year)
	sim += RecommenderConfig.W_BPM * bpmScore(profile.bpm, candidate.bpm)

	var pref = 0.0
	if (candidate.starredAt != null) pref += 0.05
	if ((candidate.userRating ?: 0) >= 4) pref += 0.06
	if (candidate.playCount > 5) pref += 0.04
	var score = sim * (1.0 + pref) * feedbackMultiplier

	val repeats = recentArtists.count { it == artistKey(candidate) }
	score *= RecommenderConfig.ARTIST_REPEAT_FACTOR.pow(repeats.toDouble())

	return score
}
