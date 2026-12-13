/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.core.ui.component

import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.util.Log
import androidx.compose.runtime.Composable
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

		this.drawWithContent {
			val originalWidth = this.drawContext.size.width.toInt()
			val originalHeight = this.drawContext.size.height.toInt()

			if (originalWidth <= 0 || originalHeight <= 0) {
				drawContent()
				return@drawWithContent
			}

			val pad = ceil(radius.toPx()).toInt().coerceAtLeast(0)
			val paddedWidth = originalWidth + pad * 2
			val paddedHeight = originalHeight + pad * 2

			val contentBitmap = createBitmap(paddedWidth, paddedHeight)
			val androidCanvas = Canvas(contentBitmap).apply {
				translate(pad.toFloat(), pad.toFloat())
			}
			val offscreenCanvas = androidx.compose.ui.graphics.Canvas(androidCanvas)

			// render this fuckass fuck offscreen
			drawIntoCanvas {
				drawContext.canvas.let { originalCanvas ->
					drawContext.canvas = offscreenCanvas
					drawContent()
					drawContext.canvas = originalCanvas
				}
			}

			val finalOutput = runCatching {
				GlesBlur.blur(contentBitmap, radius.value, 0.3f)
			}.onFailure {
				Log.w("NavicBlur", "gles blur failed, drawing unblurred :(", it)
			}.getOrNull()

			val output = finalOutput ?: contentBitmap
			drawIntoCanvas { canvas ->
				canvas.nativeCanvas.drawBitmap(
					output,
					Rect(0, 0, output.width, output.height),
					Rect(-pad, -pad, originalWidth + pad, originalHeight + pad),
					Paint(Paint.FILTER_BITMAP_FLAG)
				)
			}

			contentBitmap.recycle()
			finalOutput?.recycle()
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
