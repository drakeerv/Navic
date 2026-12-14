/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.core.ui.component

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.createBitmap
import org.koin.compose.koinInject
import paige.navic.core.common.compat.PlatformSupport
import paige.navic.preferences.PreferenceManager
import kotlin.math.ceil
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.Canvas as ComposeCanvas

private const val BLUR_RENDER_SCALE = 0.3f

@Composable
fun allowsBlurHardware(): Boolean {
	val preferenceManager = koinInject<PreferenceManager>()
	return !PlatformSupport.IS_BITMAP_HARDWARE_RENDERING_BROKEN && !preferenceManager.forceGlesBlur
}

@SuppressLint("UnnecessaryComposedModifier")
fun Modifier.backwardsCompatibleBlur(radius: Dp): Modifier {
	return this.composed {
		val forceGles = koinInject<PreferenceManager>().forceGlesBlur

		if (PlatformSupport.SUPPORTS_COMPOSE_BLUR && !forceGles) {
			return@composed Modifier.blur(radius, BlurredEdgeTreatment.Unbounded)
		}

		val scratch = remember { BlurScratch() }

		this@composed.drawWithContent {
			@Suppress("UNUSED_VARIABLE")
			val revision = scratch.revision.intValue

			val originalWidth = this.drawContext.size.width.toInt()
			val originalHeight = this.drawContext.size.height.toInt()

			if (originalWidth <= 0 || originalHeight <= 0) {
				drawContent()
				return@drawWithContent
			}

			val pad = ceil(radius.toPx()).toInt().coerceAtLeast(0)
			val bitmapWidth = ceil(originalWidth * BLUR_RENDER_SCALE).toInt().coerceAtLeast(1)
			val bitmapHeight = ceil(originalHeight * BLUR_RENDER_SCALE).toInt().coerceAtLeast(1)
			val bitmapPad = (pad * BLUR_RENDER_SCALE).roundToInt()

			val offscreen = if (scratch.takeNudge()) {
				null
			} else {
				scratch.begin(
					bitmapWidth + bitmapPad * 2,
					bitmapHeight + bitmapPad * 2,
					bitmapPad,
					BLUR_RENDER_SCALE
				)
			}

			if (offscreen != null) {
				// render this fuckass fuck offscreen
				drawIntoCanvas {
					drawContext.canvas.let { originalCanvas ->
						drawContext.canvas = offscreen
						drawContent()
						drawContext.canvas = originalCanvas
					}
				}
				scratch.submit(radius.value)
			}

			val output = scratch.latest ?: scratch.lastContent ?: return@drawWithContent
			drawIntoCanvas { canvas ->
				canvas.nativeCanvas.drawBitmap(
					output,
					Rect(0, 0, output.width, output.height),
					Rect(-pad, -pad, originalWidth + pad, originalHeight + pad),
					scratch.paint
				)
			}
		}
	}
}

private class BlurScratch {
	private val lock = Any()
	private var content: Bitmap? = null
	private var androidCanvas: Canvas? = null
	private var composeCanvas: ComposeCanvas? = null
	private val outputs = arrayOfNulls<Bitmap>(2)
	private var latestIndex = -1
	private var busy = false
	private var nudge = false
	private var sequence = 0

	val revision = mutableIntStateOf(0)

	val paint = Paint(Paint.FILTER_BITMAP_FLAG)

	val latest: Bitmap?
		get() = synchronized(lock) { outputs.getOrNull(latestIndex) }

	val lastContent: Bitmap?
		get() = synchronized(lock) { content }

	fun takeNudge(): Boolean = synchronized(lock) {
		val pending = nudge
		nudge = false
		pending
	}

	fun begin(w: Int, h: Int, pad: Int, scale: Float): ComposeCanvas? {
		synchronized(lock) {
			if (busy) return null
			var current = content
			if (current == null || current.width != w || current.height != h) {
				current = createBitmap(w, h)
				val android = Canvas(current)
				content = current
				androidCanvas = android
				composeCanvas = ComposeCanvas(android)
			}
			current.eraseColor(android.graphics.Color.TRANSPARENT)
			androidCanvas!!.apply {
				setMatrix(null)
				translate(pad.toFloat(), pad.toFloat())
				scale(scale, scale)
			}
			return composeCanvas
		}
	}

	fun submit(radius: Float) {
		val input: Bitmap
		val target: Bitmap
		val slot: Int
		val token: Int
		synchronized(lock) {
			val current = content ?: return
			slot = if (latestIndex == 0) 1 else 0
			var out = outputs[slot]
			if (out == null || out.width != current.width || out.height != current.height) {
				out = createBitmap(current.width, current.height)
				outputs[slot] = out
			}
			input = current
			target = out
			token = ++sequence
			busy = true
		}
		GlesBlur.submit(input, radius, target) { ok ->
			var wake = false
			synchronized(lock) {
				if (ok && token == sequence) {
					latestIndex = slot
					nudge = true
					wake = true
				}
				busy = false
			}
			if (wake) revision.intValue++
		}
	}
}

/*
 * if we're running android < 12, this basically fixes the issue where
 * blend rotation doesn't update in real time (it only did if you interacted with the now playing screen)
 */
@Composable
fun PlatformLayerComposable(
	modifier: Modifier,
	content: @Composable (() -> Unit)
) {
	AndroidView(
		factory = { context ->
			ComposeView(context)
		},
		update = { composeView ->
			composeView.setContent(content)
		},
		modifier = modifier,
	)
}
