/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.ui.screen.nowPlaying.component

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.koinInject
import paige.navic.playback.PlayerRepository
import paige.navic.ui.component.common.CoverArt
import paige.navic.ui.component.common.CoverArtPlaceholderIcon

@Composable
fun NowPlayingArtwork(
	modifier: Modifier = Modifier,
	onClick: (() -> Unit)?,
	isLandscape: Boolean,
	coverArtId: String?
) {
	val player = koinInject<PlayerRepository>()
	val playerState by player.uiState.collectAsStateWithLifecycle()

	val padding by animateDpAsState(
		targetValue = if (playerState.isPaused)
			48.dp
		else 16.dp
	)
	CoverArt(
		coverArtId = coverArtId,
		placeholderIcon = CoverArtPlaceholderIcon.Song,
		modifier = modifier
			.aspectRatio(1f)
			.then(if (isLandscape) Modifier.fillMaxHeight() else Modifier.fillMaxSize())
			.padding(padding),
		shadowElevation = 8.dp,
		onClick = onClick
	)
}
