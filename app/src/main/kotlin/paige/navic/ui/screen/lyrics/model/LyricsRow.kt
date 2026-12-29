/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.ui.screen.lyrics.model

import paige.navic.domain.model.lyrics.LyricsLine

sealed class LyricsRow {
	abstract val startMs: Long
	abstract val endMs: Long?

	data class Line(
		val line: LyricsLine,
		val originalIndex: Int,
		override val startMs: Long,
		override val endMs: Long?,
	) : LyricsRow()

	data class Interlude(
		override val startMs: Long,
		override val endMs: Long,
	) : LyricsRow()
}

fun buildLyricsRows(lyrics: List<LyricsLine>?, isSynced: Boolean): List<LyricsRow> {
	if (lyrics.isNullOrEmpty()) return emptyList()
	if (!isSynced) {
		return lyrics.mapIndexed { index, line ->
			LyricsRow.Line(
				line = line,
				originalIndex = index,
				startMs = 0L,
				endMs = null,
			)
		}
	}

	val rows = mutableListOf<LyricsRow>()
	val firstStart = lyrics.first().time?.inWholeMilliseconds ?: 0L
	if (firstStart > 5000L) {
		rows.add(LyricsRow.Interlude(startMs = 0L, endMs = firstStart))
	}

	for (i in lyrics.indices) {
		val line = lyrics[i]
		val startMs = line.time?.inWholeMilliseconds ?: 0L
		val lineEndMs = line.words?.takeIf { it.isNotEmpty() }?.maxOfOrNull { word ->
			(word.time + word.duration).inWholeMilliseconds
		}
		rows.add(
			LyricsRow.Line(
				line = line,
				originalIndex = i,
				startMs = startMs,
				endMs = lineEndMs,
			)
		)

		if ((lineEndMs != null) && (i < lyrics.size - 1)) {
			val nextStartMs = lyrics[i + 1].time?.inWholeMilliseconds ?: 0L
			if (nextStartMs - lineEndMs > 5000L) {
				rows.add(LyricsRow.Interlude(startMs = lineEndMs, endMs = nextStartMs))
			}
		}
	}
	return rows
}
