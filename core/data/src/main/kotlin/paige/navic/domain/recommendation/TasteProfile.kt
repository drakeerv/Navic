/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.domain.recommendation

import paige.navic.database.entity.SongEntity

class TasteProfile(
	val genres: Map<String, Double>,
	val moods: Map<String, Double>,
	val artists: Map<String, Double>,
	val year: Double?,
	val bpm: Double?
) {
	companion object {
		fun build(seeds: List<SongEntity>, weights: List<Double>): TasteProfile {
			fun distribution(tagsPerSeed: List<Set<String>>): Map<String, Double> {
				val acc = mutableMapOf<String, Double>()
				tagsPerSeed.forEachIndexed { i, tags ->
					if (tags.isNotEmpty()) tags.forEach {
						acc[it] = (acc[it] ?: 0.0) + weights[i] / tags.size
					}
				}
				val total = acc.values.sum()
				return if (total > 0) acc.mapValues { it.value / total } else emptyMap()
			}

			fun weightedMean(values: List<Double?>): Double? {
				var sum = 0.0
				var w = 0.0
				values.forEachIndexed { i, v ->
					if (v != null) {
						sum += v * weights[i]
						w += weights[i]
					}
				}
				return if (w > 0) sum / w else null
			}

			return TasteProfile(
				genres = distribution(seeds.map { s ->
					s.tagSet {
						it.genres.ifEmpty {
							listOfNotNull(
								it.genre
							)
						}
					}
				}),
				moods = distribution(seeds.map { s -> s.tagSet { it.moods } }),
				artists = distribution(seeds.map { s ->
					artistKey(s).let {
						if (it.isEmpty()) emptySet() else setOf(
							it
						)
					}
				}),
				year = weightedMean(seeds.map { it.year?.toDouble() }),
				bpm = weightedMean(seeds.map { it.bpm?.takeIf { b -> b > 0 }?.toDouble() })
			)
		}
	}
}
