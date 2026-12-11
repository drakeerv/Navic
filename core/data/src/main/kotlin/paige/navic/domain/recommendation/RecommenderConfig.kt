/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.domain.recommendation

object RecommenderConfig {
	const val MAX_SEEDS = 5
	const val MAX_EXCLUDE = 200
	const val CANDIDATES_PER_QUERY = 30
	const val TOP_N = 15

	val SEED_WEIGHTS = listOf(1.0, 0.6, 0.4, 0.25, 0.15)

	const val W_GENRE = 30.0
	const val W_MOOD = 15.0
	const val W_ARTIST = 15.0
	const val W_COOCCUR = 15.0
	const val W_YEAR = 15.0
	const val W_BPM = 10.0

	const val MISSING_DATA_VALUE = 0.3
	const val ARTIST_REPEAT_FACTOR = 0.65
}
