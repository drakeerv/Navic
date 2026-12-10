/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.ui.screen.artist.component

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import paige.navic.R
import paige.navic.core.ui.component.MarqueeText
import paige.navic.core.ui.component.StarredTitle
import paige.navic.ui.component.common.CoverArt
import paige.navic.ui.screen.artist.truncateText

@Composable
fun ArtistDetailScreenHeading(
	artistName: String,
	starred: Boolean,
	coverArtId: String?,
	coverVersion: String? = null,
	subtitle: String?,
	innerPadding: PaddingValues,
	scrolled: Boolean,
	onReadStatusBarLuminance: ((Float) -> Unit)? = null,
	onReadMoreClick: (() -> Unit)? = null
) {
	val layoutDirection = LocalLayoutDirection.current
	val progress by animateFloatAsState(if (scrolled) 0f else 1f)
	val graphicsLayer = rememberGraphicsLayer()
	val density = LocalDensity.current
	val statusBarHeightPx = with(density) { WindowInsets.statusBars.getTop(this) }
	val onLuminance by rememberUpdatedState(onReadStatusBarLuminance)
	var imageLoadCount by remember(coverArtId) { mutableStateOf(0) }

	LaunchedEffect(graphicsLayer, coverArtId, statusBarHeightPx, imageLoadCount) {
		if (statusBarHeightPx <= 0 || onLuminance == null) return@LaunchedEffect
		withFrameNanos { }
		delay(700)
		val bitmap = runCatching { graphicsLayer.toImageBitmap() }.getOrNull()
			?: return@LaunchedEffect
		val height = minOf(statusBarHeightPx, bitmap.height)
		if (height <= 0) return@LaunchedEffect

		val pixels = bitmap.toPixelMap()
		val stepX = maxOf(1, bitmap.width / 32)
		val stepY = maxOf(1, height / 8)
		var total = 0.0
		var count = 0
		var y = 0
		while (y < height) {
			var x = 0
			while (x < bitmap.width) {
				total += pixels[x, y].luminance()
				count++
				x += stepX
			}
			y += stepY
		}
		if (count > 0) onLuminance?.invoke((total / count).toFloat())
	}

	BoxWithConstraints(
		modifier = Modifier
			.fillMaxWidth()
			.drawWithContent {
				graphicsLayer.record(
					density = this,
					layoutDirection = this.layoutDirection,
					size = IntSize(size.width.toInt(), size.height.toInt())
				) {
					this@drawWithContent.drawContent()
				}
				drawLayer(graphicsLayer)
			}
	) {
		Box(
			modifier = Modifier
				.fillMaxWidth()
				.height((400.dp / (maxWidth / 300.dp)) + innerPadding.calculateTopPadding())
				.background(MaterialTheme.colorScheme.surfaceContainer)
		) {
			CoverArt(
				coverArtId = coverArtId,
				coverVersion = coverVersion,
				isArtist = true,
				modifier = Modifier.fillMaxSize(),
				shape = RectangleShape,
				square = false,
				onLoad = { imageLoadCount++ }
			)
			Box(
				modifier = Modifier
					.fillMaxSize()
					.background(
						Brush.linearGradient(
							0.025f to MaterialTheme.colorScheme.background,
							1.0f to Color.Transparent,
							start = Offset(0f, Float.POSITIVE_INFINITY),
							end = Offset(0f, 0f)
						)
					)
			)

			Column(
				modifier = Modifier
					.align(Alignment.BottomStart)
					.padding(horizontal = 20.dp)
					.padding(start = innerPadding.calculateStartPadding(layoutDirection))
					.padding(end = innerPadding.calculateEndPadding(layoutDirection)),
				verticalArrangement = Arrangement.spacedBy(8.dp)
			) {
				subtitle?.takeIf { it.isNotBlank() }?.let { bioText ->
					val isLongBio = bioText.length > 150 || bioText.contains("\n")
					val previewText = if (isLongBio) truncateText(bioText, 150) else bioText

					Column(
						modifier = Modifier
							.fillMaxWidth()
							.widthIn(max = 500.dp),
						verticalArrangement = Arrangement.spacedBy(4.dp)
					) {
						Text(
							text = buildAnnotatedString {
								append(previewText)
								if (isLongBio && onReadMoreClick != null) {
									append(" ")
									withLink(
										LinkAnnotation.Clickable(
											tag = "bio",
											styles = null,
											linkInteractionListener = { _ ->
												onReadMoreClick()
											}
										)
									) {
										append(stringResource(R.string.action_more))
									}
								}
							},
							style = MaterialTheme.typography.bodySmall,
							color = MaterialTheme.colorScheme.onSurface,
							maxLines = 3,
							overflow = TextOverflow.Ellipsis
						)
					}
				}
				StarredTitle(
					starred = starred,
					modifier = Modifier
						.fillMaxWidth()
						.alpha(progress)
						.scale(progress)
				) {
					MarqueeText(
						text = artistName,
						style = MaterialTheme.typography.displaySmall.copy(
							fontWeight = FontWeight.Bold,
						),
						modifier = Modifier.weight(1f)
					)
				}
			}
		}
	}
}
