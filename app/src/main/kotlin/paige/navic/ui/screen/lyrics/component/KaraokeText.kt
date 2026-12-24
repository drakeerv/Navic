/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.ui.screen.lyrics.component

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.sp
import org.koin.compose.koinInject
import paige.navic.core.common.compat.PlatformSupport
import paige.navic.domain.model.lyrics.LyricsLine
import paige.navic.domain.model.settings.LyricsKaraokeMode
import paige.navic.preferences.PreferenceManager
import paige.navic.ui.screen.lyrics.model.PreparedLine
import paige.navic.ui.screen.lyrics.model.prepareLine
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import androidx.compose.ui.graphics.lerp as lerpColor

private const val RISE_EM = 0.06f
private const val FEATHER_EM = 0.35f
private const val GLOW_EM = 0.35f
private const val GLOW_ALPHA = 0.7f
private const val LIFT_EM = 0.02f
private const val CHAR_SCALE = 0.04f
private const val INACTIVE_ALPHA = 0.45f

private fun easeOutCubic(x: Float): Float {
	val f = (1f - x).coerceIn(0f, 1f)
	return 1f - f * f * f
}

private fun smoothstep(x: Float): Float {
	val c = x.coerceIn(0f, 1f)
	return c * c * (3f - 2f * c)
}

private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

private class HeadSmoother {
	private var v = Float.NaN
	private var lastT = Long.MIN_VALUE

	fun update(target: Float, t: Long, tauMs: Float = 140f): Float {
		val dt = (t - lastT).toFloat()
		v = if (v.isNaN() || dt < 0f || dt > 250f || abs(target - v) > 8f) {
			target
		} else {
			v + (target - v) * (1f - exp(-dt / tauMs))
		}
		lastT = t
		return v
	}
}

private fun lift(d: Float): Float {
	val w = if (d < 0f) 0.9f else 1.6f
	val x = d / w
	return exp(-x * x)
}

@Composable
fun LyricsScreenKaraokeText(
	line: LyricsLine,
	clock: State<Long>,
	progress: Float,
	isActive: Boolean,
	isSynced: Boolean,
	isSelecting: Boolean,
	isBeatByBeat: Boolean,
	onClick: () -> Unit,
	modifier: Modifier = Modifier,
) {
	val text = line.text
	val preferenceManager = koinInject<PreferenceManager>()
	val context = LocalContext.current
	val density = LocalDensity.current

	var textLayoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }

	val smoothProgress by animateFloatAsState(
		targetValue = progress,
		animationSpec = spring(stiffness = Spring.StiffnessLow, visibilityThreshold = 0.001f),
	)

	val lyricsBeatByBeat = preferenceManager.lyricsBeatByBeat
	val lyricsBrightInactive = preferenceManager.lyricsBrightInactive

	val isRtl = textLayoutResult?.let { layout ->
		(0 until layout.lineCount).any { lineIndex ->
			layout.getBidiRunDirection(layout.getLineStart(lineIndex)) == ResolvedTextDirection.Rtl
		}
	} ?: false

	val inactiveAlpha = when {
		!isSynced -> 1f
		lyricsBrightInactive -> 0.75f
		else -> INACTIVE_ALPHA
	}

	val alphaTransition by animateFloatAsState(
		targetValue = if (isActive) 1f else inactiveAlpha,
		animationSpec = spring(stiffness = Spring.StiffnessLow),
	)

	val afterglow = remember { Animatable(0f) }
	LaunchedEffect(isActive) {
		if (isActive) {
			afterglow.snapTo(1f)
		} else {
			afterglow.animateTo(0f, tween(durationMillis = 450))
		}
	}

	val accent = lerpColor(MaterialTheme.colorScheme.primary, Color.White, 0.15f)

	val textStyle = MaterialTheme.typography.headlineLargeEmphasized.copy(
		lineBreak = LineBreak(
			strategy = LineBreak.Strategy.HighQuality,
			strictness = LineBreak.Strictness.Strict,
			wordBreak = LineBreak.WordBreak.Phrase,
		),
	)

	BoxWithConstraints(modifier = modifier.clickable { onClick() }) {
		val maxW = constraints.maxWidth
		val textMeasurer = rememberTextMeasurer()

		val lineStyle = textStyle.copy(
			fontSize = 32.sp,
			lineHeight = 38.sp,
			fontWeight = FontWeight.ExtraBold,
			textAlign = if (isRtl) TextAlign.End else TextAlign.Start,
		)

		val preparedLine: PreparedLine? = remember(line, maxW, isRtl, isActive, isSelecting, isBeatByBeat) {
			if (!isActive || isSelecting || !isBeatByBeat || line.words.isNullOrEmpty()) {
				null
			} else {
				val layout = textMeasurer.measure(
					text = text,
					style = lineStyle,
					constraints = Constraints(minWidth = maxW, maxWidth = maxW),
				)
				prepareLine(line, layout, textMeasurer, lineStyle)
			}
		}

		val smoother = remember(preparedLine) { HeadSmoother() }

		val useCanvasPath = isActive && !isSelecting && lyricsBeatByBeat && isBeatByBeat && !isRtl && preparedLine?.isAccepted == true

		val effectiveMode = remember(preferenceManager.lyricsKaraokeMode) {
			when (preferenceManager.lyricsKaraokeMode) {
				LyricsKaraokeMode.Auto -> {
					if (PlatformSupport.SUPPORTS_COMPOSE_BLUR && !PlatformSupport.isLowRamDevice(context)) {
						LyricsKaraokeMode.Expressive
					} else {
						LyricsKaraokeMode.Simple
					}
				}
				LyricsKaraokeMode.Simple -> LyricsKaraokeMode.Simple
				LyricsKaraokeMode.Expressive -> LyricsKaraokeMode.Expressive
			}
		}

		Text(
			text = text,
			style = lineStyle,
			color = when {
				!isSynced -> Color.White
				isActive -> accent
				else -> lerpColor(
					accent.copy(alpha = alphaTransition.coerceIn(0f, 1f)),
					Color.White,
					afterglow.value,
				)
			},
			onTextLayout = { textLayoutResult = it },
			modifier = Modifier
				.fillMaxWidth()
				.alpha(if (useCanvasPath) 0f else 1f),
		)

		val activePreparedLine = preparedLine.takeIf { useCanvasPath }
		if (activePreparedLine != null) {
			val fontPx = with(density) { 32.sp.toPx() }
			val layout = activePreparedLine.textLayoutResult
			val heightDp = with(density) { layout.size.height.toDp() }

			Canvas(
				modifier = Modifier
					.fillMaxWidth()
					.height(heightDp),
			) {
				val t = clock.value
				val hot = Color.White
				val hotClear = hot.copy(alpha = 0f)
				val soft = FEATHER_EM * fontPx
				fun edgeBrush(edge: Float) = Brush.horizontalGradient(
					listOf(hot, hotClear),
					startX = edge - soft,
					endX = edge + soft,
				)

				val padX = 0.05f * fontPx
				val padY = 0.10f * fontPx

				fun clipBox(box: Rect): Rect = Rect(
					box.left - padX,
					box.top - padY,
					box.right + padX,
					box.bottom + padY,
				)

				val lineIsSimple = effectiveMode == LyricsKaraokeMode.Simple

				if (lineIsSimple) {
					for (seg in activePreparedLine.wordSegments) {
						val wordDur = max(1000L, seg.endMs - seg.startMs)
						val riseP = ((t - seg.startMs).toFloat() / wordDur).coerceIn(0f, 1f)
						val wordRiseY = -easeOutCubic(riseP) * RISE_EM * fontPx
						val wClip = clipBox(seg.bounds)

						val wp = ((t - seg.startMs).toFloat() / max(1L, seg.endMs - seg.startMs)).coerceIn(0f, 1f)
						val edgeX = lerp(seg.bounds.left - soft, seg.bounds.right + soft, wp)

						withTransform({ translate(0f, wordRiseY) }) {
							clipRect(wClip.left, wClip.top, wClip.right, wClip.bottom) {
								drawText(layout, color = accent)
								if (wp >= 1f) {
									drawText(layout, color = hot)
								} else if (wp > 0f) {
									drawText(layout, brush = edgeBrush(edgeX))
								}
							}
						}
					}
				} else {
					val headRaw = activePreparedLine.headAt(t)
					val headSmooth = smoother.update(headRaw, t)

					for (seg in activePreparedLine.wordSegments) {
						val wordGlow = smoothstep((t - seg.startMs + 100L) / 200f) *
							(1f - smoothstep((t - seg.endMs) / 350f))

						for (cw in seg.charWindows) {
							val box = cw.box
							val ci = cw.charIndex

							val fp = (headRaw - ci).coerceIn(0f, 1f)
							val k = lift(headSmooth - (ci + 0.5f))
							val risen = smoothstep((headSmooth - ci + 0.5f) / 1.5f)
							val y = -(RISE_EM * risen + LIFT_EM * k) * fontPx
							val scale = 1f + CHAR_SCALE * k

							withTransform(
								transformBlock = {
									translate(box.left, box.top + y)
									scale(scale, scale, pivot = Offset(box.width / 2f, box.height / 2f))
								},
							) {
								val glow = GLOW_ALPHA * wordGlow * fp
								if (glow > 0.01f) {
									drawText(
										cw.glyph,
										color = hot.copy(alpha = glow * 0.5f),
										shadow = Shadow(
											color = hot.copy(alpha = glow),
											blurRadius = GLOW_EM * fontPx,
										),
									)
								}
								drawText(cw.glyph, color = accent)
								when {
									fp >= 1f -> drawText(cw.glyph, color = hot)
									fp > 0f -> {
										val edge = lerp(-soft, box.width + soft, fp)
										drawText(cw.glyph, brush = edgeBrush(edge))
									}
								}
							}
						}
					}
				}

				for (uncov in activePreparedLine.uncoveredSegments) {
					val uClip = clipBox(uncov.bounds)
					clipRect(uClip.left, uClip.top, uClip.right, uClip.bottom) {
						drawText(layout, color = accent)
					}
				}
			}
		} else if (isActive) {
			Text(
				text = text,
				style = lineStyle,
				color = Color.White,
				modifier = Modifier
					.fillMaxWidth()
					.alpha(alphaTransition)
					.then(
						if (lyricsBeatByBeat && isBeatByBeat) {
							Modifier
								.graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
								.drawWithCache {
									onDrawWithContent {
										val layout = textLayoutResult ?: return@onDrawWithContent
										drawContent()

										val totalWidth = (0 until layout.lineCount).sumOf {
											(layout.getLineRight(it) - layout.getLineLeft(it)).toDouble()
										}.toFloat()

										val feather = 50f
										val adjustedTotalWidth = totalWidth + (feather * 2)
										val currentPixelTarget =
											(adjustedTotalWidth * smoothProgress) - feather

										var accumulatedWidth = 0f

										for (i in 0 until layout.lineCount) {
											val lineLeft = layout.getLineLeft(i)
											val lineRight = layout.getLineRight(i)
											val lineWidth = lineRight - lineLeft
											if (lineWidth <= 0f) continue

											val lineTop = layout.getLineTop(i)
											val lineBottom = layout.getLineBottom(i)
											val isRtlLine =
												layout.getBidiRunDirection(layout.getLineStart(i)) == ResolvedTextDirection.Rtl

											val startOffFadeIn =
												currentPixelTarget - accumulatedWidth - feather
											val endOfFadeIn =
												currentPixelTarget - accumulatedWidth + feather

											val startX = if (isRtlLine) lineRight else lineLeft
											val endX = if (isRtlLine) lineLeft else lineRight

											val brush = Brush.linearGradient(
												0.0f to Color.White,
												(startOffFadeIn / lineWidth).coerceIn(
													0f,
													1f,
												) to Color.White,
												(endOfFadeIn / lineWidth).coerceIn(
													0f,
													1f,
												) to Color.Transparent,
												1.0f to Color.Transparent,
												start = Offset(startX, 0f),
												end = Offset(endX, 0f),
											)

											drawRect(
												brush = brush,
												topLeft = Offset(lineLeft, lineTop),
												size = Size(lineWidth, lineBottom - lineTop),
												blendMode = BlendMode.SrcIn,
											)
											accumulatedWidth += lineWidth
										}
									}
								}
						} else {
							Modifier
						},
					),
			)
		}
	}
}
