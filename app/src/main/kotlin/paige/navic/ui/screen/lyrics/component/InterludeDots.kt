/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.ui.screen.lyrics.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.pow
import kotlin.math.sin

@Composable
fun InterludeDots(
	startMs: Long,
	endMs: Long,
	clock: State<Long>,
	modifier: Modifier = Modifier,
) {
	val dotColor = MaterialTheme.colorScheme.primary

	Canvas(
		modifier = modifier
			.fillMaxWidth()
			.height(80.dp),
	) {
		val t = clock.value
		val durMs = (endMs - startMs).coerceAtLeast(1L)
		if ((t < startMs) || (t >= endMs)) return@Canvas

		val elapsedMs = (t - startMs).coerceIn(0L, durMs)
		val elapsedS = elapsedMs / 1000f
		val durS = durMs / 1000f
		val period = durS / ceil(durS / 1.5f)
		val wave = sin(3f * PI.toFloat() / 2f - (elapsedS / period) * 2f * PI.toFloat()) / 20f + 1f
		val radius = 6.dp.toPx() * wave

		val fadeIn = (elapsedMs / 500f).coerceIn(0f, 1f)
		val expoOut = (1f - 2.0.pow(-10.0 * elapsedMs / 2000.0)).toFloat()
		val fadeOut = ((durMs - elapsedMs) / 750f).coerceIn(0f, 1f)
		val envelope = fadeIn * expoOut * fadeOut

		val tail = (durMs - 750L).coerceAtLeast(1L)
		val spacing = 19.dp.toPx()
		val centerX = size.width / 2f
		val centerY = size.height / 2f

		for (i in 0..2) {
			val dotAlpha = (((elapsedMs - i * (tail / 3f)) * 3f / tail) * 0.75f).coerceIn(0.25f, 1f) * envelope
			drawCircle(
				color = dotColor.copy(alpha = dotAlpha.coerceIn(0f, 1f)),
				radius = radius,
				center = Offset(centerX + (i - 1) * spacing, centerY),
			)
		}
	}
}
