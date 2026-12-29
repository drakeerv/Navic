/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.domain.model.lyrics

import androidx.compose.runtime.Immutable

@Immutable
data class LyricsResult(
	val lines: List<LyricsLine>,
	val providerName: String,
	val rawContent: String? = null,
	val syncType: LyricsSyncType = lines.syncType()
) {
	val isSynced: Boolean = lines.any { it.time != null }
}
