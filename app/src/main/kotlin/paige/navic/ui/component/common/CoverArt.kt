/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.ui.component.common

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import coil3.compose.AsyncImage
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.crossfade
import org.koin.compose.koinInject
import paige.navic.core.ui.modifier.fakeShadow
import paige.navic.domain.manager.session.SessionManager
import paige.navic.icons.Icons
import paige.navic.icons.outlined.Album
import paige.navic.icons.outlined.Artist
import paige.navic.icons.outlined.Note
import paige.navic.icons.outlined.PlaylistPlay
import paige.navic.icons.outlined.Radio
import paige.navic.preferences.PreferenceManager
import coil3.compose.LocalPlatformContext as LocalCoilPlatformContext

enum class CoverArtPlaceholderIcon {
	None, Artist, Song, Album, Playlist, Radio
}

@Composable
fun CoverArt(
	modifier: Modifier = Modifier,
	coverArtId: String?,
	coverVersion: String? = null,
	isArtist: Boolean = false,
	// only Subsonic prefixes IDs so placeholderIcon will have to be specified manually in most call sites, annoyingly
	// sometimes the placeholder icon might also not want to be shown, like in the artist detail screen
	placeholderIcon: CoverArtPlaceholderIcon = when {
		isArtist || coverArtId?.startsWith("ar-") == true -> CoverArtPlaceholderIcon.Artist
		coverArtId?.startsWith("al-") == true -> CoverArtPlaceholderIcon.Album
		coverArtId?.startsWith("tr-") == true -> CoverArtPlaceholderIcon.Song
		coverArtId?.startsWith("ir-") == true -> CoverArtPlaceholderIcon.Radio
		else -> CoverArtPlaceholderIcon.Playlist
	},
	contentScale: ContentScale = if (isArtist) ContentScale.Crop else ContentScale.Fit,
	contentDescription: String? = null,
	onClick: (() -> Unit)? = null,
	onLongClick: (() -> Unit)? = null,
	onLoad: (() -> Unit)? = null,
	square: Boolean = true,
	crossfadeMs: Int = 500,
	shadowElevation: Dp = 0.dp,
	fakeShadowElevation: Dp = 0.dp,
	rotationZ: Float = 0f,
	interactionSource: MutableInteractionSource? = null,
	shape: Shape? = null,
	allowHardware: Boolean = true
) {
	val coilPlatformContext = LocalCoilPlatformContext.current

	val imageLoader = koinInject<ImageLoader>()
	val sessionManager = koinInject<SessionManager>()
	val preferenceManager = koinInject<PreferenceManager>()

	val shape = shape ?: if (isArtist) {
		preferenceManager.artistImageShape.shape
	} else {
		preferenceManager.coverArtShape.shape
	}

	val model = remember(coverArtId, coverVersion, allowHardware) {
		val cacheKey = listOfNotNull(coverArtId, coverVersion).joinToString("_")
		ImageRequest.Builder(coilPlatformContext)
			.data(coverArtId?.let { sessionManager.getCoverArtUrl(it) })
			.memoryCacheKey(cacheKey)
			.diskCacheKey(cacheKey)
			.diskCachePolicy(CachePolicy.ENABLED)
			.memoryCachePolicy(CachePolicy.ENABLED)
			.crossfade(crossfadeMs)
			.allowHardware(allowHardware)
			.build()
	}

	val commonModifier = modifier
		.then(if (square) Modifier.aspectRatio(1f) else Modifier)
		.then(
			if (shadowElevation > 0.dp) Modifier.shadow(shadowElevation, shape)
			else Modifier
		)
		.fakeShadow(fakeShadowElevation, rotationZ, shape = shape)
		.graphicsLayer {
			this.rotationZ = rotationZ
			clip = true
			this.shape = shape
		}
		.background(MaterialTheme.colorScheme.surfaceContainer)
		.then(
			if (onClick != null)
				Modifier.combinedClickable(
					onClick = onClick,
					onLongClick = onLongClick,
					interactionSource = interactionSource
				)
			else Modifier
		)
		.then(
			if (interactionSource != null)
				Modifier.indication(interactionSource, ripple())
			else Modifier
		)

	if (coverArtId.isNullOrBlank()) {
		return Box(commonModifier) {
			val icon = when (placeholderIcon) {
				CoverArtPlaceholderIcon.None -> return@Box
				CoverArtPlaceholderIcon.Artist -> Icons.Outlined.Artist
				CoverArtPlaceholderIcon.Song -> Icons.Outlined.Note
				CoverArtPlaceholderIcon.Album -> Icons.Outlined.Album
				CoverArtPlaceholderIcon.Playlist -> Icons.Outlined.PlaylistPlay
				CoverArtPlaceholderIcon.Radio -> Icons.Outlined.Radio
			}
			Icon(
				imageVector = icon,
				contentDescription = null,
				modifier = Modifier
					.align(Alignment.Center)
					.fillMaxWidth(0.5f)
					.fillMaxHeight(0.5f),
				tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
			)
		}
	}
	AsyncImage(
		model = model,
		imageLoader = imageLoader,
		contentDescription = contentDescription,
		modifier = commonModifier,
		contentScale = contentScale,
		onSuccess = { onLoad?.invoke() }
	)
}
