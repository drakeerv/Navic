/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.ui.screen.artist.component

import android.graphics.Bitmap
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import coil3.compose.LocalPlatformContext
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import org.koin.compose.koinInject
import paige.navic.R
import paige.navic.core.common.compat.PlatformSupport
import paige.navic.core.common.util.text.truncateText
import paige.navic.core.ui.component.MarqueeText
import paige.navic.core.ui.component.StarredTitle
import paige.navic.core.ui.component.backwardsCompatibleBlur
import paige.navic.core.ui.util.toImageBitmap
import paige.navic.di.CoilSingleton
import paige.navic.domain.manager.session.SessionManager
import paige.navic.ui.component.common.CoverArt
import paige.navic.ui.component.common.CoverArtPlaceholderIcon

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
	val coil = koinInject<CoilSingleton>().coilImageLoader
	val sessionManager = koinInject<SessionManager>()

	val layoutDirection = LocalLayoutDirection.current
	val progress by animateFloatAsState(if (scrolled) 0f else 1f)
	val onLuminance by rememberUpdatedState(onReadStatusBarLuminance)
	val platformContext = LocalPlatformContext.current

	val statusBarHeight = WindowInsets.statusBars
		.getTop(LocalDensity.current)

	LaunchedEffect(coverArtId, statusBarHeight) {
		if (statusBarHeight <= 0 || onLuminance == null) return@LaunchedEffect

		runCatching {
			val bitmap = coil.execute(
				ImageRequest.Builder(platformContext)
					.data(coverArtId?.let { sessionManager.getCoverArtUrl(it) })
					.memoryCacheKey(coverArtId)
					.diskCacheKey(coverArtId)
					.diskCachePolicy(CachePolicy.ENABLED)
					.memoryCachePolicy(CachePolicy.ENABLED)
					.build()
			)
				.image
				?.toImageBitmap()
				?.asAndroidBitmap()
				?.let {
					Bitmap.createBitmap(
						it,
						0,
						statusBarHeight,
						it.width,
						it.height - statusBarHeight
					)
				} ?: return@runCatching
			if (bitmap.height <= 0) return@runCatching

			val pixels = bitmap.asImageBitmap().toPixelMap()
			val stepX = maxOf(1, bitmap.width / 32)
			val stepY = maxOf(1, bitmap.height / 8)
			var total = 0.0
			var count = 0
			var y = 0
			while (y < bitmap.height) {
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
	}

	BoxWithConstraints(
		modifier = Modifier.fillMaxWidth()
	) {
		val headingHeight =
			(400.dp / (maxWidth / 300.dp)) + innerPadding.calculateTopPadding()
		val blurFade = Brush.verticalGradient(
			0f to Color.Transparent,
			0.6f to Color.Transparent,
			0.85f to Color.Black,
			1f to Color.Black
		)
		Box(
			modifier = Modifier
				.fillMaxWidth()
				.height(headingHeight)
				.background(MaterialTheme.colorScheme.surfaceContainer)
		) {
			CoverArt(
				coverArtId = coverArtId,
				coverVersion = coverVersion,
				placeholderIcon = CoverArtPlaceholderIcon.None,
				isArtist = true,
				modifier = Modifier.fillMaxSize(),
				shape = RectangleShape,
				square = false
			)
			Box(
				modifier = Modifier
					.fillMaxSize()
					.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
					.drawWithContent {
						drawContent()
						drawRect(brush = blurFade, blendMode = BlendMode.DstIn)
					}
					.backwardsCompatibleBlur(24.dp)
			) {
				CoverArt(
					coverArtId = coverArtId,
					coverVersion = coverVersion,
					placeholderIcon = CoverArtPlaceholderIcon.None,
					isArtist = true,
					modifier = Modifier.fillMaxSize(),
					shape = RectangleShape,
					square = false,
					// < s fallback blurs through a software canvas
					allowHardware = !PlatformSupport.IS_BITMAP_HARDWARE_RENDERING_BROKEN
				)
			}
			Box(
				modifier = Modifier
					.fillMaxSize()
					.background(
						Brush.verticalGradient(
							0.4f to Color.Transparent,
							0.9f to MaterialTheme.colorScheme.background.copy(alpha = 0.9f),
							1f to MaterialTheme.colorScheme.background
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
					val previewText = if (isLongBio) bioText.truncateText(limit = 150) else bioText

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
