/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.ui.component.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ListItem
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.dp
import org.koin.compose.koinInject
import paige.navic.core.ui.component.MarqueeText
import paige.navic.database.entity.DownloadEntity
import paige.navic.domain.model.DomainSong
import paige.navic.preferences.PreferenceManager
import paige.navic.ui.util.buildSongInfoString

@Composable
fun SongRow(
	modifier: Modifier = Modifier,
	song: DomainSong,
	onClick: () -> Unit,
	onLongClick: () -> Unit,
	download: DownloadEntity? = null,
	selected: Boolean? = null,
	onSelectedChange: (() -> Unit)? = null
) {
	val preferenceManager = koinInject<PreferenceManager>()
	val state = rememberSongRowState(song = song, download = download)

	ListItem(
		modifier = modifier
			.width(400.dp)
			.alpha(if (state.isExplicit) .5f else 1f),
		onClick = onClick,
		onLongClick = onLongClick,
		enabled = !state.isExplicit,
		verticalAlignment = Alignment.CenterVertically,
		content = {
			SongTitle(song = song, marquee = false, maxLines = 2)
		},
		supportingContent = {
			Column {
				MarqueeText(
					buildSongInfoString(
						song = song,
						showPlayCount = true
					)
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
			Row(verticalAlignment = Alignment.CenterVertically) {
				SongRowIndicators(
					download = download,
					downloadProgress = state.downloadProgress,
					isStarred = song.starredAt != null,
					isExplicit = state.isExplicit,
					maybeUnavailable = state.maybeUnavailable,
					isDownloadUnavailable = state.isDownloadUnavailable,
					isCurrentTrack = state.isCurrentTrack,
					isPlaying = state.isPlaying
				)
			}
		}
	)
}
