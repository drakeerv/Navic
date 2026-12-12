/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.ui.screen.collection.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import paige.navic.core.common.util.text.toHoursMinutesSeconds
import paige.navic.core.ui.component.MarqueeText
import paige.navic.core.ui.component.SegmentedListItem
import paige.navic.core.ui.component.SegmentedListItemDefaults
import paige.navic.core.ui.component.SwipeToDismissBox
import paige.navic.database.entity.DownloadEntity
import paige.navic.domain.model.DomainSong
import paige.navic.icons.Icons
import paige.navic.icons.outlined.SdCard
import paige.navic.ui.component.common.CoverArt
import paige.navic.ui.component.common.CoverArtPlaceholderIcon
import paige.navic.ui.component.common.QueueSwipeBackground
import paige.navic.ui.component.common.SmallRatingRow
import paige.navic.ui.component.common.SongRowIndicators
import paige.navic.ui.component.common.SongTitle
import paige.navic.ui.component.common.rememberSongRowState
import paige.navic.ui.component.dialog.QueueDuplicateActionDialog
import paige.navic.ui.component.dialog.rememberQueueDuplicateAction
import paige.navic.ui.util.buildSongInfoString

@Composable
fun CollectionDetailScreenSongRow(
	song: DomainSong,
	index: Int,
	count: Int,
	isPlaylist: Boolean = false, // if it should show cover art
	onClick: (() -> Unit),
	onLongClick: (() -> Unit),
	onPlayNext: (() -> Unit),
	onAddToQueue: (() -> Unit),
	isStarred: Boolean,
	download: DownloadEntity? = null,
	showArtist: Boolean = true,
	selected: Boolean? = null,
	onSelectedChange: (() -> Unit)? = null,
	swipeGesturesEnabled: Boolean = true
) {
	val state = rememberSongRowState(song = song, download = download)

	val dismissState = rememberSwipeToDismissBoxState()
	val scope = rememberCoroutineScope()

	val queueDuplicateAction = rememberQueueDuplicateAction(song)

	SwipeToDismissBox(
		modifier = Modifier.padding(horizontal = 16.dp, vertical = 1.5.dp),
		state = dismissState,
		gesturesEnabled = swipeGesturesEnabled && !state.isExplicit,
		onDismiss = {
			if (it == SwipeToDismissBoxValue.StartToEnd) {
				queueDuplicateAction.request(playNext = false, action = onAddToQueue)
			}
			if (it == SwipeToDismissBoxValue.EndToStart) {
				queueDuplicateAction.request(playNext = true, action = onPlayNext)
			}
			scope.launch { dismissState.reset() }
		},
		backgroundContent = {
			QueueSwipeBackground(
				dismissDirection = dismissState.dismissDirection,
				shape = MaterialTheme.shapes.largeIncreased
			)
		}
	) {
		SegmentedListItem(
			modifier = Modifier.heightIn(69.dp), // navic gone sexual
			enabled = !state.isExplicit,
			contentPadding = PaddingValues(14.dp),
			onClick = onClick,
			onLongClick = onLongClick,
			shapes = SegmentedListItemDefaults.segmentedShapes(
				index = index,
				count = count,
				dismissDirection = dismissState.dismissDirection
			),
			verticalAlignment = Alignment.CenterVertically,
			leadingContent = {
				Row(
					horizontalArrangement = Arrangement.spacedBy(8.dp),
					verticalAlignment = Alignment.CenterVertically,
				) {
					selected?.let { checked ->
						Checkbox(
							checked = checked,
							onCheckedChange = { onSelectedChange?.invoke() }
						)
					}
					when {
						isPlaylist -> CoverArt(
							modifier = Modifier.size(48.dp),
							coverArtId = song.coverArtId,
							placeholderIcon = CoverArtPlaceholderIcon.Song,
							shape = MaterialTheme.shapes.small
						)

						selected == null -> Text(
							text = song.trackNumber?.toString() ?: "-",
							modifier = Modifier.width(25.dp),
							style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
							fontWeight = FontWeight(400),
							maxLines = 1,
							textAlign = TextAlign.Center,
							autoSize = TextAutoSize.StepBased(6.sp, 13.sp)
						)
					}
				}
			},
			content = {
				Column {
					SongTitle(song)
					if (showArtist) {
						MarqueeText(
							text = buildSongInfoString(
								song = song,
								showYear = false,
								showAlbum = false
							),
							style = MaterialTheme.typography.bodySmall
						)
					}
					val userRating = song.userRating
					if (userRating != null && userRating != 0) {
						SmallRatingRow(rating = userRating)
					}
				}
			},
			trailingContent = {
				Row(verticalAlignment = Alignment.CenterVertically) {
					SongRowIndicators(
						download = download,
						downloadProgress = state.downloadProgress,
						isStarred = isStarred,
						isExplicit = state.isExplicit,
						maybeUnavailable = state.maybeUnavailable,
						isDownloadUnavailable = state.isDownloadUnavailable,
						isCurrentTrack = state.isCurrentTrack,
						isPlaying = state.isPlaying,
						starSpacing = 6.dp,
						storageUnavailableIcon = Icons.Outlined.SdCard
					)
					song.duration.toHoursMinutesSeconds().let {
						Text(
							text = it,
							style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
							fontWeight = FontWeight(400),
							fontSize = 13.sp,
							color = MaterialTheme.colorScheme.onSurfaceVariant,
							maxLines = 1
						)
					}
				}
			}
		)
	}

	QueueDuplicateActionDialog(
		action = queueDuplicateAction,
		onPlayNext = onPlayNext,
		onAddToQueue = onAddToQueue
	)
}
