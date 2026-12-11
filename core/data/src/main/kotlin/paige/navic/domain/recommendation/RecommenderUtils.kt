/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.domain.recommendation

import paige.navic.database.entity.SongEntity
import kotlin.math.abs
import kotlin.math.min
import kotlin.random.Random

fun artistKey(artistId: String?, artistName: String?): String =
	artistId?.takeIf { it.isNotEmpty() } ?: artistName.orEmpty().trim().lowercase()

fun artistKey(s: SongEntity): String = artistKey(s.artistId, s.artistName)

internal inline fun SongEntity.tagSet(extract: (SongEntity) -> List<String>): Set<String> =
	extract(this).map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()

fun extractGenres(genre: String?, genres: List<String>): Set<String> =
	genres.ifEmpty { listOfNotNull(genre) }.map { it.trim().lowercase() }.filter { it.isNotEmpty() }
		.toSet()

internal fun overlap(profile: Map<String, Double>, tags: Set<String>): Double {
	if (tags.isEmpty()) return 0.0
	val share = 1.0 / tags.size
	return tags.sumOf { min(profile[it] ?: 0.0, share) }
}

internal fun yearScore(profileYear: Double?, year: Int?): Double {
	if (profileYear == null || year == null) return RecommenderConfig.MISSING_DATA_VALUE
	return (1.0 - abs(year - profileYear) / 20.0).coerceIn(0.0, 1.0)
}

internal fun bpmScore(profileBpm: Double?, bpm: Int?): Double {
	if (profileBpm == null || bpm == null || bpm <= 0 || profileBpm <= 0) return RecommenderConfig.MISSING_DATA_VALUE
	val b = bpm.toDouble()
	val diff = listOf(b, b * 2, b / 2).minOf { abs(it - profileBpm) } / profileBpm
	return (1.0 - diff / 0.3).coerceIn(0.0, 1.0)
}

internal fun <T> pickWeighted(items: List<T>, weightOf: (T) -> Double): T {
	val total = items.sumOf { weightOf(it).coerceAtLeast(1e-6) }
	var r = Random.nextDouble() * total
	for (item in items) {
		r -= weightOf(item).coerceAtLeast(1e-6)
		if (r <= 0) return item
	}
	return items.last()
}
