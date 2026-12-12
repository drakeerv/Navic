/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.ui.screen.song.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import paige.navic.core.ui.component.MarqueeText
import paige.navic.core.ui.component.SwipeToDismissBox
import paige.navic.database.entity.DownloadEntity
import paige.navic.domain.manager.session.DownloadManager
import paige.navic.domain.model.DomainSong
import paige.navic.icons.Icons
import paige.navic.icons.filled.Star
import paige.navic.preferences.PreferenceManager
import paige.navic.ui.component.common.CoverArt
import paige.navic.ui.component.common.CoverArtPlaceholderIcon
import paige.navic.ui.component.common.DownloadStatusIndicator
import paige.navic.ui.component.common.QueueSwipeBackground
import paige.navic.ui.component.common.SmallRatingRow
import paige.navic.ui.component.common.SongTitle
import paige.navic.ui.util.buildSongInfoString

@Composable
fun SongListScreenItem(
	modifier: Modifier,
	song: DomainSong,
	onClick: () -> Unit,
	onLongClick: () -> Unit,
	onPlayNext: () -> Unit,
	onAddToQueue: () -> Unit,
	download: DownloadEntity?,
	selected: Boolean? = null,
	onSelectedChange: (() -> Unit)? = null,
	swipeGesturesEnabled: Boolean = true
) {
	val dismissState = rememberSwipeToDismissBoxState()
	val scope = rememberCoroutineScope()
	val preferenceManager = koinInject<PreferenceManager>()
	val downloadManager = koinInject<DownloadManager>()
	val progressBySong by downloadManager.progressBySong.collectAsStateWithLifecycle()

	SwipeToDismissBox(
		modifier = modifier,
		state = dismissState,
		gesturesEnabled = swipeGesturesEnabled,
		onDismiss = {
			if (it == SwipeToDismissBoxValue.StartToEnd) onAddToQueue()
			if (it == SwipeToDismissBoxValue.EndToStart) onPlayNext()
			scope.launch { dismissState.reset() }
		},
		backgroundContent = {
			QueueSwipeBackground(
				dismissDirection = dismissState.dismissDirection,
				shape = RectangleShape
			)
		}
	) {
		ListItem(
			colors = ListItemDefaults.colors(containerColor = Color.Transparent),
			onClick = onClick,
			onLongClick = onLongClick,
			verticalAlignment = Alignment.CenterVertically,
			content = {
				SongTitle(song)
			},
			supportingContent = {
				Column {
					MarqueeText(
						buildSongInfoString(song, showAlbum = false, showYear = false)
					)
					val userRating = song.userRating
					if (userRating != null && userRating != 0) {
						SmallRatingRow(rating = userRating)
					}
				}
			},
			leadingContent = {
				Row(
					verticalAlignment = Alignment.CenterVertically,
					horizontalArrangement = Arrangement.spacedBy(12.dp)
				) {
					selected?.let { checked ->
						Checkbox(
							checked = checked,
							onCheckedChange = { onSelectedChange?.invoke() }
						)
					}
					CoverArt(
						coverArtId = song.coverArtId,
						placeholderIcon = CoverArtPlaceholderIcon.Song,
						modifier = Modifier.size(50.dp),
						shape = preferenceManager.coverArtShape.decreasedShape
					)
				}
			},
			trailingContent = {
				if (song.starredAt != null) {
					Icon(
						Icons.Filled.Star,
						null,
						modifier = Modifier.size(16.dp)
					)
				}
				if (download != null) {
					DownloadStatusIndicator(
						status = download.status,
						progress = progressBySong[song.id]?.percent
					)
				}
			}
		)
	}
}
