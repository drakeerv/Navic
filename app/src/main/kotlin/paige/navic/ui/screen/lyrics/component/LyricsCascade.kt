/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.ui.screen.lyrics.component

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameMillis
import kotlinx.coroutines.flow.first

private const val DURATION_MS = 600f
private const val STAGGER_MS = 45L
private const val MAX_STEPS = 7
private val Easing = CubicBezierEasing(0.3f, 0f, 0.2f, 1f)

@Stable
class LyricsCascade {
	private class Pulse(val distance: Float, val anchor: Int) {
		var startMs = -1L
	}

	private val pulses = mutableStateListOf<Pulse>()
	private var now by mutableLongStateOf(0L)

	fun push(distance: Float, anchor: Int) {
		if (distance != 0f) pulses.add(Pulse(distance, anchor))
	}

	fun clear() = pulses.clear()

	fun offsetFor(index: Int): Float {
		val time = now
		var sum = 0f
		for (p in pulses) {
			val step = (index - p.anchor + 1).coerceIn(0, MAX_STEPS)
			val elapsed = if (p.startMs < 0L) 0L else time - p.startMs - step * STAGGER_MS
			val x = (elapsed / DURATION_MS).coerceIn(0f, 1f)
			sum += p.distance * (1f - Easing.transform(x))
		}
		return sum
	}

	suspend fun run() {
		while (true) {
			snapshotFlow { pulses.isNotEmpty() }.first { it }
			while (pulses.isNotEmpty()) {
				withFrameMillis { frame ->
					pulses.forEach { if (it.startMs < 0L) it.startMs = frame }
					now = frame
					pulses.removeAll { frame - it.startMs > DURATION_MS + MAX_STEPS * STAGGER_MS }
				}
			}
		}
	}
}

@Composable
fun rememberLyricsCascade(): LyricsCascade {
	val cascade = remember { LyricsCascade() }
	LaunchedEffect(cascade) { cascade.run() }
	return cascade
}
