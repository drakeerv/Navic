/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.domain.model.lyrics

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

@Serializable
enum class LyricsSyncType(val rank: Int) {
	UNSYNCED(0),
	LINE_SYNCED(1),
	WORD_SYNCED(2)
}

fun List<LyricsLine>.syncType(): LyricsSyncType = when {
	any { !it.words.isNullOrEmpty() } -> LyricsSyncType.WORD_SYNCED
	any { it.time != null } -> LyricsSyncType.LINE_SYNCED
	else -> LyricsSyncType.UNSYNCED
}

@Immutable
data class LyricsCandidate(
	val id: String,
	val providerKey: String,
	val providerName: String,
	val title: String? = null,
	val subtitle: String? = null,
	val durationMs: Long? = null,
	val lines: List<LyricsLine>,
	val rawContent: String,
	val syncType: LyricsSyncType = lines.syncType()
) {
	fun toResult(): LyricsResult = LyricsResult(
		lines = lines,
		providerName = providerName,
		rawContent = rawContent,
		syncType = syncType
	)
}
