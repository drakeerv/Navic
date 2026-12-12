/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

@file:OptIn(ExperimentalMaterial3Api::class)

package paige.navic.ui.screen.queue

import android.annotation.SuppressLint
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import paige.navic.R
import paige.navic.core.navigation.LocalNavStack
import paige.navic.core.navigation.Screen
import paige.navic.core.ui.component.snackbar.NavicSnackBar
import paige.navic.core.ui.component.snackbar.SwipeableSnackBarHost
import paige.navic.database.entity.QueueSong
import paige.navic.designsystem.theme.preferredFont
import paige.navic.di.LocalSetSheetGesturesEnabled
import paige.navic.di.LocalSheetState
import paige.navic.domain.manager.ui.SnackBarManager
import paige.navic.domain.model.settings.QueueInfoType
import paige.navic.domain.model.snackbars.SnackBarEvent
import paige.navic.icons.Icons
import paige.navic.icons.outlined.PlaylistAdd
import paige.navic.playback.PlayerRepository
import paige.navic.preferences.PreferenceManager
import paige.navic.ui.component.sheet.ModalBottomSheet
import paige.navic.ui.component.sheet.SheetDragHandle
import paige.navic.ui.screen.playlist.sheet.PlaylistEditSheet
import paige.navic.ui.screen.queue.component.SongList
import paige.navic.ui.screen.queue.viewmodel.QueueViewModel
import kotlin.time.Duration.Companion.milliseconds

@SuppressLint("LocalContextGetResourceValueCall")
@Composable
fun QueueSheet(onDismissRequest: () -> Unit) {
	val viewModel = koinViewModel<QueueViewModel>()
	val player = koinInject<PlayerRepository>()

	val playerState by player.uiState.collectAsStateWithLifecycle()
	val queueState by player.queueState.collectAsStateWithLifecycle()

	val queue = queueState.displaySongs()
	val activeIndex = queueState.displayIndex(playerState.currentIndex)

	val sheetState = rememberBottomSheetState(
		initialValue = SheetValue.Hidden,
		enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
	)
	var sheetGesturesEnabled by remember { mutableStateOf(true) }
	val setSheetGesturesEnabled: (Boolean) -> Unit = { sheetGesturesEnabled = it }

	val downloadedSongs by viewModel.downloadedSongs.collectAsStateWithLifecycle()
	val haptic = LocalHapticFeedback.current
	val preferenceManager = koinInject<PreferenceManager>()
	val backStack = LocalNavStack.current
	var playlistDialogShown by rememberSaveable { mutableStateOf(false) }

	val snackBarState = remember { SnackbarHostState() }
	val snackBarManager = koinInject<SnackBarManager>()
	val context = LocalContext.current

	LaunchedEffect(Unit) {
		snackBarManager.events.collectLatest { event ->
			if (event !is SnackBarEvent.Actionable) return@collectLatest

			val actionLabelRes = event.actionLabelRes
			val actionLabel = actionLabelRes?.let { context.getString(it) }
			val duration = if (actionLabelRes != null) {
				SnackbarDuration.Long
			} else {
				SnackbarDuration.Short
			}
			val result = snackBarState.showSnackbar(
				message = with(context) {
					resources.getString(
						event.resource,
						*event.args.toTypedArray()
					)
				},
				actionLabel = actionLabel,
				duration = duration
			)
			if (result == SnackbarResult.ActionPerformed) {
				event.onAction?.invoke(context)
			}
		}
	}

	CompositionLocalProvider(
		LocalSheetState provides sheetState,
		LocalSetSheetGesturesEnabled provides setSheetGesturesEnabled
	) {
		ModalBottomSheet(
			onDismissRequest = onDismissRequest,
			sheetState = sheetState,
			sheetGesturesEnabled = sheetGesturesEnabled,
			dragHandle = {
				SheetDragHandle(
					color = MaterialTheme.colorScheme.primary,
					verticalPadding = 5.dp
				)
			}
		) {
			Box(modifier = Modifier.fillMaxSize()) {
				Column(modifier = Modifier.fillMaxSize()) {
					if (queue.isNotEmpty()) {
						Row(
							modifier = Modifier
								.fillMaxWidth()
								.padding(horizontal = 24.dp, vertical = 8.dp),
							horizontalArrangement = Arrangement.SpaceBetween,
							verticalAlignment = Alignment.CenterVertically
						) {
							Row(
								modifier = Modifier
									.weight(1f)
									.clickable {
										preferenceManager.queueInfoType =
											when (preferenceManager.queueInfoType) {
												QueueInfoType.Full -> QueueInfoType.Remaining
												QueueInfoType.Remaining -> QueueInfoType.Full
											}
									},
								verticalAlignment = Alignment.CenterVertically
							) {
								QueueInfoText(
									player = player,
									queue = queue,
									currentIndex = activeIndex
								)
							}
							Row(
								modifier = Modifier.padding(start = 8.dp),
								horizontalArrangement = Arrangement.spacedBy(8.dp),
								verticalAlignment = Alignment.CenterVertically
							) {
								IconButton(
									onClick = { playlistDialogShown = true },
									colors = IconButtonDefaults.filledTonalIconButtonColors(),
									modifier = Modifier.height(36.dp)
								) {
									Icon(
										Icons.Outlined.PlaylistAdd,
										contentDescription = stringResource(R.string.action_save_as_playlist),
										modifier = Modifier.size(20.dp)
									)
								}
								FilledTonalButton(
									onClick = {
										haptic.performHapticFeedback(HapticFeedbackType.LongPress)
										val currentSize = queue.size
										player.clearQueue()
										if (currentSize <= 1) {
											backStack.remove(Screen.NowPlaying)
										}
									},
									colors = ButtonDefaults.filledTonalButtonColors(),
									contentPadding = PaddingValues(
										horizontal = 12.dp,
										vertical = 8.dp
									),
									modifier = Modifier.height(36.dp)
								) {
									Text(stringResource(R.string.action_clear_queue))
								}
							}
						}
					}

					SongList(
						modifier = Modifier
							.fillMaxSize()
							.navigationBarsPadding(),
						pagingData = viewModel.queue,
						songCount = queueState.size,
						sheetState = sheetState,
						currentIndex = activeIndex,
						currentSongId = playerState.currentSong?.id,
						isPaused = playerState.isPaused,
						downloadedSongs = downloadedSongs,
						onPlay = { index ->
							if (activeIndex != index) {
								player.playAt(
									index = queueState.normalIndex(index),
									restart = true
								)
							}
						},
						onRemove = { index ->
							haptic.performHapticFeedback(HapticFeedbackType.LongPress)
							player.removeFromQueue(index)
						},
						onMove = { from, to ->
							haptic.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
							player.moveQueueItem(from, to)
						},
						setSheetGesturesEnabled = setSheetGesturesEnabled
					)
				}

				Box(
					modifier = Modifier
						.align(Alignment.BottomCenter)
						.navigationBarsPadding()
						.padding(bottom = 16.dp)
				) {
					SwipeableSnackBarHost(
						hostState = snackBarState
					) { snackBarData, offset ->
						NavicSnackBar(
							snackBarData = snackBarData,
							modifier = Modifier.offset(x = offset)
						)
					}
				}
			}
		}
	}

	if (playlistDialogShown) {
		PlaylistEditSheet(
			playlistId = null,
			songIds = queue.map { it.id }.toPersistentList(),
			onDismissRequest = { playlistDialogShown = false },
			onCreated = { playlist ->
				if (backStack.contains(Screen.NowPlaying)) backStack.remove(Screen.NowPlaying)
				backStack.add(Screen.CollectionDetail(playlist.id))
			}
		)
	}
}

@Composable
private fun QueueInfoText(
	player: PlayerRepository,
	queue: List<QueueSong>,
	currentIndex: Int
) {
	val preferenceManager = koinInject<PreferenceManager>()
	val queueInfoType = preferenceManager.queueInfoType

	val songCountText = when (queueInfoType) {
		QueueInfoType.Full -> pluralStringResource(R.plurals.count_songs, queue.size, queue.size)
		QueueInfoType.Remaining -> pluralStringResource(
			R.plurals.count_remaining_songs,
			queue.size - currentIndex,
			queue.size - currentIndex
		)
	}
	val totalMillis = remember(queue) {
		queue.sumOf { it.duration.inWholeMilliseconds } // ms because precision
	}
	// duration of all songs that are before the current index
	val pastMillis = remember(queue, currentIndex) {
		queue.take(currentIndex.coerceIn(0, queue.size))
			.sumOf { it.duration.inWholeMilliseconds }
	}
	val currentTrackMillis = remember(queue, currentIndex) {
		queue.getOrNull(currentIndex)?.duration?.inWholeMilliseconds ?: 0L
	}

	val elapsedMillis by remember(player, currentTrackMillis) {
		player.uiState.map {
			(it.progress * currentTrackMillis).toLong() / 1000 * 1000
		}.distinctUntilChanged()
	}.collectAsStateWithLifecycle(
		initialValue = 0
	)
	val durationText = remember(
		queueInfoType,
		totalMillis,
		pastMillis,
		elapsedMillis
	) {
		var remainingMillis = totalMillis

		if (queueInfoType == QueueInfoType.Remaining) {
			// deduct previous durations plus current elapsed duration
			remainingMillis -= pastMillis + elapsedMillis

			// wow, that's confusing as shit for some reason
		}

		// then we format manually because Duration.toString() doesn't let u disable decimals
		val totalSeconds = remainingMillis.milliseconds.inWholeSeconds
		val hours = totalSeconds / 3600
		val minutes = (totalSeconds % 3600) / 60
		val seconds = totalSeconds % 60

		buildString {
			if (hours > 0) append("${hours}h ")
			if (minutes > 0 || hours > 0) append("${minutes}m ")
			append("${seconds}s")
		}
	}
	val formattedDurationText = when (queueInfoType) {
		QueueInfoType.Full -> durationText
		QueueInfoType.Remaining -> stringResource(R.string.info_duration_left, durationText)
	}

	Column {
		Text(
			text = songCountText,
			style = MaterialTheme.typography.titleMedium,
			fontWeight = FontWeight.SemiBold,
			fontFamily = FontFamily.preferredFont(round = 100f),
			color = MaterialTheme.colorScheme.onSurfaceVariant,
			textAlign = TextAlign.Start,
			maxLines = 1,
			overflow = TextOverflow.Ellipsis
		)
		Text(
			text = formattedDurationText,
			style = MaterialTheme.typography.titleSmall,
			fontWeight = FontWeight.SemiBold,
			fontFamily = FontFamily.preferredFont(round = 100f),
			color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
			textAlign = TextAlign.Start,
			maxLines = 1,
			overflow = TextOverflow.Ellipsis
		)
	}
}
