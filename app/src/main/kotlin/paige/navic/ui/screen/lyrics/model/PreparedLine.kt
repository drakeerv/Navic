/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.ui.screen.lyrics.model

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.ResolvedTextDirection
import paige.navic.domain.model.lyrics.LyricsLine
import paige.navic.domain.model.lyrics.LyricsWord
import kotlin.math.max
import kotlin.math.min

data class CharWindow(
	val charIndex: Int,
	val startMs: Long,
	val endMs: Long,
	val box: Rect,
	val glyph: TextLayoutResult
)

data class WordSegment(
	val word: LyricsWord,
	val startMs: Long,
	val endMs: Long,
	val startIndex: Int,
	val endIndex: Int,
	val charWindows: List<CharWindow>,
	val bounds: Rect,
	val isRtl: Boolean
)

data class UncoveredSegment(
	val startIndex: Int,
	val endIndex: Int,
	val bounds: Rect
)

class PreparedLine(
	val line: LyricsLine,
	val textLayoutResult: TextLayoutResult,
	val wordSegments: List<WordSegment>,
	val uncoveredSegments: List<UncoveredSegment>,
	val isAccepted: Boolean,
	private val knotTimes: LongArray = LongArray(0),
	private val knotPos: FloatArray = FloatArray(0)
) {
	/** fractional char index being sung at time t, easing in before and out after the line */
	fun headAt(t: Long): Float {
		val n = knotTimes.size
		if (n == 0) return -10f
		if (t <= knotTimes[0]) return knotPos[0] - ((knotTimes[0] - t) / 150f).coerceAtMost(4f)
		if (t >= knotTimes[n - 1]) return knotPos[n - 1] + ((t - knotTimes[n - 1]) / 150f).coerceAtMost(3f)
		var lo = 0
		var hi = n - 1
		while ((hi - lo) > 1) {
			val mid = (lo + hi) ushr 1
			if (knotTimes[mid] <= t) lo = mid else hi = mid
		}
		val t0 = knotTimes[lo]
		val t1 = knotTimes[hi]
		val f = if (t1 > t0) ((t - t0).toFloat() / (t1 - t0)).coerceIn(0f, 1f) else 1f
		return knotPos[lo] + ((knotPos[hi] - knotPos[lo]) * f)
	}
}

fun prepareLine(
	line: LyricsLine,
	layout: TextLayoutResult,
	measurer: TextMeasurer,
	style: TextStyle
): PreparedLine {
	val text = line.text
	val words = line.words
	if (text.isEmpty() || words.isNullOrEmpty()) {
		return PreparedLine(
			line = line,
			textLayoutResult = layout,
			wordSegments = emptyList(),
			uncoveredSegments = emptyList(),
			isAccepted = false,
		)
	}

	val sortedWords = words.sortedBy { word -> word.time }
	data class MatchedRange(
		val word: LyricsWord,
		var start: Int,
		var end: Int,
	)

	val matched = mutableListOf<MatchedRange>()
	var cursor = 0
	for (word in sortedWords) {
		val trimmed = word.text.trim()
		if (trimmed.isEmpty()) continue
		val idx = text.indexOf(trimmed, startIndex = cursor, ignoreCase = true)
		if (idx == -1) continue
		val matchEnd = idx + trimmed.length - 1
		cursor = matchEnd + 1
		matched.add(MatchedRange(word, idx, matchEnd))
	}

	if (matched.isEmpty()) {
		return PreparedLine(
			line = line,
			textLayoutResult = layout,
			wordSegments = emptyList(),
			uncoveredSegments = emptyList(),
			isAccepted = false,
		)
	}

	for (k in matched.indices) {
		val prevEnd = if (k > 0) matched[k - 1].end else -1
		val nextStart = if (k < matched.size - 1) matched[k + 1].start else text.length

		var s = matched[k].start
		while (s - 1 > prevEnd && !text[s - 1].isWhitespace()) {
			s--
		}
		matched[k].start = s

		var e = matched[k].end
		while (e + 1 < nextStart && !text[e + 1].isWhitespace()) {
			e++
		}
		matched[k].end = e
	}

	val totalNonSpace = text.count { !it.isWhitespace() }
	val coveredIndices = mutableSetOf<Int>()
	for (m in matched) {
		for (i in m.start..m.end) {
			if (!text[i].isWhitespace()) {
				coveredIndices.add(i)
			}
		}
	}

	val isAccepted = totalNonSpace > 0 && (coveredIndices.size.toFloat() / totalNonSpace.toFloat()) >= 0.5f
	if (!isAccepted) {
		return PreparedLine(
			line = line,
			textLayoutResult = layout,
			wordSegments = emptyList(),
			uncoveredSegments = emptyList(),
			isAccepted = false
		)
	}

	val wordSegments = mutableListOf<WordSegment>()
	for (m in matched) {
		val wordStartMs = m.word.time.inWholeMilliseconds
		val wordDur = max(1L, m.word.duration.inWholeMilliseconds)
		val wordEndMs = wordStartMs + wordDur

		val windows = mutableListOf<CharWindow>()
		var totalW = 0f
		var i = m.start
		while (i <= m.end) {
			if (i > m.start && Character.isLowSurrogate(text[i]) && Character.isHighSurrogate(text[i - 1])) {
				i++
				continue
			}
			val box = layout.getBoundingBox(i)
			totalW += box.width.coerceAtLeast(1f)
			i++
		}

		if (totalW <= 0f) totalW = 1f

		var accW = 0f
		i = m.start
		while (i <= m.end) {
			if (i > m.start && Character.isLowSurrogate(text[i]) && Character.isHighSurrogate(text[i - 1])) {
				i++
				continue
			}
			val cpLen = if (Character.isHighSurrogate(text[i]) && i + 1 < text.length) 2 else 1
			val box = layout.getBoundingBox(i)
			val w = box.width.coerceAtLeast(1f)
			val cStart = wordStartMs + (accW / totalW * wordDur).toLong()
			accW += w
			val cEnd = maxOf(cStart + 1L, wordStartMs + (accW / totalW * wordDur).toLong())
			val glyph = measurer.measure(text.substring(i, i + cpLen), style)
			windows.add(CharWindow(i, cStart, cEnd, box, glyph))
			i++
		}

		var minL = Float.MAX_VALUE
		var minT = Float.MAX_VALUE
		var maxR = -Float.MAX_VALUE
		var maxB = -Float.MAX_VALUE
		for (w in windows) {
			minL = min(minL, w.box.left)
			minT = min(minT, w.box.top)
			maxR = max(maxR, w.box.right)
			maxB = max(maxB, w.box.bottom)
		}

		val bounds = if (windows.isNotEmpty()) Rect(minL, minT, maxR, maxB) else Rect.Zero
		val isRtl = layout.getBidiRunDirection(m.start) == ResolvedTextDirection.Rtl

		wordSegments.add(
			WordSegment(
				word = m.word,
				startMs = wordStartMs,
				endMs = wordEndMs,
				startIndex = m.start,
				endIndex = m.end,
				charWindows = windows,
				bounds = bounds,
				isRtl = isRtl
			)
		)
	}

	val uncoveredSegments = mutableListOf<UncoveredSegment>()
	var uncovStart: Int? = null
	for (idx in text.indices) {
		val isCovered = coveredIndices.contains(idx)
		val isSpace = text[idx].isWhitespace()
		if (!isCovered && !isSpace) {
			if (uncovStart == null) uncovStart = idx
		} else {
			if (uncovStart != null) {
				val uncovEnd = idx - 1
				var minL = Float.MAX_VALUE
				var minT = Float.MAX_VALUE
				var maxR = -Float.MAX_VALUE
				var maxB = -Float.MAX_VALUE
				for (ci in uncovStart..uncovEnd) {
					val box = layout.getBoundingBox(ci)
					minL = min(minL, box.left)
					minT = min(minT, box.top)
					maxR = max(maxR, box.right)
					maxB = max(maxB, box.bottom)
				}
				uncoveredSegments.add(UncoveredSegment(uncovStart, uncovEnd, Rect(minL, minT, maxR, maxB)))
				uncovStart = null
			}
		}
	}
	if (uncovStart != null) {
		val uncovEnd = text.length - 1
		var minL = Float.MAX_VALUE
		var minT = Float.MAX_VALUE
		var maxR = -Float.MAX_VALUE
		var maxB = -Float.MAX_VALUE
		for (ci in uncovStart..uncovEnd) {
			val box = layout.getBoundingBox(ci)
			minL = min(minL, box.left)
			minT = min(minT, box.top)
			maxR = max(maxR, box.right)
			maxB = max(maxB, box.bottom)
		}
		uncoveredSegments.add(UncoveredSegment(uncovStart, uncovEnd, Rect(minL, minT, maxR, maxB)))
	}

	val kt = ArrayList<Long>()
	val kp = ArrayList<Float>()
	var lastT = Long.MIN_VALUE
	for (seg in wordSegments) {
		for (cw in seg.charWindows) {
			val s = maxOf(cw.startMs, lastT)
			val e = maxOf(cw.endMs, s)
			kt.add(s)
			kp.add(cw.charIndex.toFloat())
			kt.add(e)
			kp.add(cw.charIndex + 1f)
			lastT = e
		}
	}

	return PreparedLine(
		line = line,
		textLayoutResult = layout,
		wordSegments = wordSegments,
		uncoveredSegments = uncoveredSegments,
		isAccepted = true,
		knotTimes = kt.toLongArray(),
		knotPos = kp.toFloatArray()
	)
}
