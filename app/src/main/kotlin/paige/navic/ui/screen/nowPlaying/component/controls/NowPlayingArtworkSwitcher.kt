/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.ui.screen.nowPlaying.component.controls

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.dropUnlessResumed
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import paige.navic.R
import paige.navic.core.navigation.LocalNavStack
import paige.navic.core.navigation.Screen
import paige.navic.domain.model.settings.CoverArtTapAction
import paige.navic.playback.PlayerRepository
import paige.navic.preferences.PreferenceManager
import paige.navic.ui.screen.nowPlaying.component.NowPlayingArtwork

private val SlideSpec = spring<Float>(stiffness = Spring.StiffnessMediumLow)
private const val FlingVelocity = 800f

@Composable
fun NowPlayingArtworkSwitcher(
	modifier: Modifier = Modifier,
	isLandscape: Boolean
) {
	val backStack = LocalNavStack.current
	val preferenceManager = koinInject<PreferenceManager>()
	val player = koinInject<PlayerRepository>()
	val playerState by player.uiState.collectAsStateWithLifecycle()
	val queueState by player.queueState.collectAsStateWithLifecycle()
	val activeIndex = queueState.displayIndex(playerState.currentIndex)
	val tapAction = preferenceManager.nowPlayingCoverArtAction
	val nextLabel = stringResource(R.string.action_next_song)
	val previousLabel = stringResource(R.string.action_previous_song)
	val scope = rememberCoroutineScope()

	BoxWithConstraints(modifier = modifier.clipToBounds()) {
		val pageWidth = constraints.maxWidth.toFloat()
		val displayIds = queueState.displayIds
		var offset by remember { mutableFloatStateOf(0f) }
		var shownIndex by remember { mutableIntStateOf(activeIndex.coerceAtLeast(0)) }
		var lastSongId by remember { mutableStateOf(playerState.currentSong?.id) }
		var slideJob by remember { mutableStateOf<Job?>(null) }

		fun songAt(slot: Int) =
			displayIds.getOrNull(shownIndex + slot)?.let(queueState.songsById::get)

		fun slideTo(target: Float, initialVelocity: Float = 0f, onEnd: (() -> Unit)? = null) {
			slideJob?.cancel()
			slideJob = scope.launch {
				animate(
					initialValue = offset,
					targetValue = target,
					initialVelocity = initialVelocity,
					animationSpec = SlideSpec
				) { value, _ -> offset = value }
				onEnd?.invoke()
			}
		}

		LaunchedEffect(activeIndex, displayIds.size) {
			val songId = playerState.currentSong?.id
			val sameSong = songId != null && songId == lastSongId
			lastSongId = songId

			if (activeIndex < 0) {
				slideJob?.cancel()
				shownIndex = 0
				offset = 0f
				return@LaunchedEffect
			}
			if (activeIndex == shownIndex) return@LaunchedEffect

			// shuffle/reorder only moves the index of the song already on screen
			if (sameSong) {
				slideJob?.cancel()
				shownIndex = activeIndex
				offset = 0f
				return@LaunchedEffect
			}

			offset = if (activeIndex > shownIndex) pageWidth else -pageWidth
			shownIndex = activeIndex
			slideTo(0f)
		}

		val hasPrevious = shownIndex > 0
		val hasNext = shownIndex + 1 < displayIds.size

		val dragState = rememberDraggableState { delta ->
			slideJob?.cancel()
			val min = if (hasNext) -pageWidth else 0f
			val max = if (hasPrevious) pageWidth else 0f
			offset = (offset + delta).coerceIn(min, max)
		}

		Box(
			modifier = Modifier
				.fillMaxSize()
				.draggable(
					state = dragState,
					orientation = Orientation.Horizontal,
					enabled = preferenceManager.swipeToSkip,
					onDragStopped = { velocity ->
						val threshold = pageWidth / 3f
						when {
							(velocity < -FlingVelocity || offset < -threshold) && hasNext ->
								slideTo(-pageWidth, initialVelocity = velocity) {
									shownIndex += 1
									offset = 0f
									player.next()
								}

							(velocity > FlingVelocity || offset > threshold) && hasPrevious ->
								slideTo(pageWidth, initialVelocity = velocity) {
									shownIndex -= 1
									offset = 0f
									player.previous()
								}

							else -> slideTo(0f, initialVelocity = velocity)
						}
					}
				)
				.semantics {
					customActions = listOf(
						CustomAccessibilityAction(nextLabel) {
							player.next()
							true
						},
						CustomAccessibilityAction(previousLabel) {
							player.previous()
							true
						}
					)
				}
		) {
			for (slot in -1..1) {
				val song = songAt(slot)
				val isRadio = song?.id?.startsWith("radio_") == true
				Box(
					modifier = Modifier
						.fillMaxSize()
						.graphicsLayer { translationX = slot * pageWidth + offset },
					contentAlignment = Alignment.Center
				) {
					NowPlayingArtwork(
						coverArtId = song?.coverArtId,
						isLandscape = isLandscape,
						onClick = if (slot == 0 && tapAction != CoverArtTapAction.Disabled && !isRadio) {
							dropUnlessResumed {
								when (tapAction) {
									CoverArtTapAction.ShowLyrics -> backStack.add(Screen.Lyrics)
								}
							}
						} else null
					)
				}
			}
		}
	}
}
