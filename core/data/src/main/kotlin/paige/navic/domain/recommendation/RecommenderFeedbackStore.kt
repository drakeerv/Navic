/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.domain.recommendation

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import paige.navic.core.common.util.Logger
import paige.navic.database.dao.FeedbackDao
import paige.navic.database.entity.FeedbackEntity
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.pow
import kotlin.math.tanh
import kotlin.time.Clock

class RecommenderFeedbackStore(
	private val feedbackDao: FeedbackDao,
	scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
) {
	private data class Entry(val raw: Double, val at: Long)

	private val cache = ConcurrentHashMap<String, Entry>()
	private val loaded = CompletableDeferred<Unit>()

	init {
		scope.launch {
			val now = Clock.System.now().toEpochMilliseconds()
			var stale = emptyList<Pair<String, Entry>>()
			try {
				val all = feedbackDao.getAllFeedback()
				all.forEach {
					cache[it.key] = Entry(it.score, it.updatedAt)
				}
				stale = cache.entries
					.filter { kotlin.math.abs(decayed(it.key, it.value, now)) < 0.05 }
					.map { it.key to it.value }
			} catch (e: CancellationException) {
				throw e
			} catch (e: Exception) {
				Logger.e("RecommenderFeedbackStore", "load failed: ${e.message}")
			} finally {
				loaded.complete(Unit)
			}

			if (stale.isNotEmpty()) {
				stale.chunked(500).forEach { chunk ->
					val removed = chunk.filter { [k, e] -> cache.remove(k, e) }.map { it.first }
					if (removed.isEmpty()) return@forEach
					try {
						feedbackDao.deleteFeedbackKeys(removed)
					} catch (e: CancellationException) {
						throw e
					} catch (e: Exception) {
						Logger.e("RecommenderFeedbackStore", "prune failed: ${e.message}")
					}
				}
			}
		}
	}

	suspend fun awaitLoaded() {
		loaded.await()
	}

	private fun halfLifeFor(key: String): Double = if (key.startsWith("song:")) 5.0 else 14.0

	private fun decayed(key: String, e: Entry?, now: Long): Double {
		if (e == null) return 0.0
		val days = ((now - e.at).toDouble() / 86_400_000.0).coerceAtLeast(0.0)
		return e.raw * 0.5.pow(days / halfLifeFor(key))
	}

	fun effective(key: String, now: Long = Clock.System.now().toEpochMilliseconds()): Double {
		val entry = cache[key]
		return decayed(key, entry, now)
	}

	suspend fun applyDeltas(
		deltas: Map<String, Double>,
		now: Long = Clock.System.now().toEpochMilliseconds()
	) {
		loaded.await()
		if (deltas.isEmpty()) return

		val rows = deltas.mapNotNull { [k, d] ->
			val e = cache.compute(k) { _, old -> Entry(decayed(k, old, now) + d, now) }
				?: return@mapNotNull null
			FeedbackEntity(k, e.raw, e.at)
		}

		try {
			feedbackDao.upsertAll(rows)
		} catch (e: CancellationException) {
			throw e
		} catch (e: Exception) {
			Logger.e("RecommenderFeedbackStore", "persist failed: ${e.message}")
		}
	}

	fun multiplier(key: String, now: Long = Clock.System.now().toEpochMilliseconds()): Double {
		val entry = cache[key]
		val eff = decayed(key, entry, now)
		return 1.0 + 0.5 * tanh(eff / 2.0)
	}

	fun candidateMultiplier(
		songId: String,
		artistKey: String,
		genres: Set<String>,
		now: Long = Clock.System.now().toEpochMilliseconds()
	): Double {
		val a = if (artistKey.isNotBlank()) multiplier("artist:$artistKey", now) else 1.0
		val g = if (genres.isEmpty()) 1.0 else genres.map { multiplier("genre:$it", now) }.average()
		val s = if (songId.isNotBlank()) multiplier("song:$songId", now) else 1.0
		return (a * g * s).coerceIn(0.2, 1.6)
	}

	suspend fun recordSkip(
		songId: String,
		artistKey: String,
		genres: Set<String>,
		isAutoFilled: Boolean,
		now: Long = Clock.System.now().toEpochMilliseconds()
	) {
		val scale = if (isAutoFilled) 1.0 else 0.5
		val deltas = mutableMapOf<String, Double>()

		if (songId.isNotBlank()) {
			deltas["song:$songId"] = -2.0 * scale
		}
		if (artistKey.isNotBlank()) {
			deltas["artist:$artistKey"] = -1.0 * scale
		}
		if (genres.isNotEmpty()) {
			val genreDelta = (-0.5 / genres.size.toDouble()) * scale
			genres.forEach { genre ->
				deltas["genre:$genre"] = genreDelta
			}
		}

		applyDeltas(deltas, now)
	}

	suspend fun recordListen(
		artistKey: String,
		genres: Set<String>,
		completed: Boolean,
		isAutoFilled: Boolean = false,
		now: Long = Clock.System.now().toEpochMilliseconds()
	) {
		val scale = if (isAutoFilled) 0.5 else 1.0
		val artistDelta = (if (completed) +0.6 else +0.4) * scale
		val genreBase = (if (completed) +0.3 else +0.2) * scale

		val deltas = mutableMapOf<String, Double>()

		if (artistKey.isNotBlank()) {
			deltas["artist:$artistKey"] = artistDelta
		}
		if (genres.isNotEmpty()) {
			val genreDelta = genreBase / genres.size.toDouble()
			genres.forEach { genre ->
				deltas["genre:$genre"] = genreDelta
			}
		}

		applyDeltas(deltas, now)
	}

	fun getTopLikedArtistKeys(
		limit: Int = 2,
		now: Long = Clock.System.now().toEpochMilliseconds()
	): List<String> {
		return cache.entries
			.asSequence()
			.filter { it.key.startsWith("artist:") }
			.map { [key, entry] ->
				val artist = key.removePrefix("artist:")
				val score = decayed(key, entry, now)
				artist to score
			}
			.filter { it.second > 1.5 }
			.sortedByDescending { it.second }
			.take(limit)
			.map { it.first }
			.toList()
	}
}
