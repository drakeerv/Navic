/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.ui.component.sheet

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import org.koin.compose.koinInject
import paige.navic.R
import paige.navic.core.ui.component.MarqueeText
import paige.navic.database.entity.DownloadStatus
import paige.navic.domain.model.DomainArtist
import paige.navic.domain.model.settings.DownloadDeletionType
import paige.navic.icons.Icons
import paige.navic.icons.brand.LastFM
import paige.navic.icons.brand.MusicBrainz
import paige.navic.icons.filled.Star
import paige.navic.icons.outlined.Close
import paige.navic.icons.outlined.Delete
import paige.navic.icons.outlined.Download
import paige.navic.icons.outlined.DownloadOff
import paige.navic.icons.outlined.External
import paige.navic.icons.outlined.PlaylistAdd
import paige.navic.icons.outlined.Queue
import paige.navic.icons.outlined.QueuePlayNext
import paige.navic.icons.outlined.Refresh
import paige.navic.icons.outlined.Star
import paige.navic.preferences.PreferenceManager
import paige.navic.ui.component.common.CoverArt
import paige.navic.ui.component.common.CoverArtPlaceholderIcon
import paige.navic.ui.component.dialog.DeleteDownloadTarget
import paige.navic.ui.component.dialog.LinkConfirmationDialog
import paige.navic.ui.component.dialog.rememberDownloadDeletionHandler

@Composable
fun ArtistSheet(
	onDismissRequest: () -> Unit,
	artist: DomainArtist,
	onPlayNext: (() -> Unit)? = null,
	onAddToQueue: (() -> Unit)? = null,
	onAddAllToPlaylist: (() -> Unit)? = null,
	starred: Boolean? = null,
	onSetStarred: ((Boolean) -> Unit)? = null,
	onRefreshMetadata: (() -> Unit)? = null,
	downloadStatus: DownloadStatus? = null,
	onDownloadAll: (() -> Unit)? = null,
	onCancelDownloadAll: (() -> Unit)? = null,
	onDeleteDownloadAll: (() -> Unit)? = null,
) {
	val preferenceManager = koinInject<PreferenceManager>()
	val downloadDeletionHandler = rememberDownloadDeletionHandler()
	val colors = ListItemDefaults.colors(
		containerColor = Color.Transparent,
		trailingIconColor = MaterialTheme.colorScheme.onSurface,
		headlineColor = MaterialTheme.colorScheme.onSurface
	)
	var linkToOpen by rememberSaveable { mutableStateOf<String?>(null) }

	ActionSheet(
		onDismissRequest = onDismissRequest,
		expandedOnly = false
	) {
		ListItem(
			leadingContent = {
				CoverArt(
					coverArtId = artist.coverArtId,
					coverVersion = artist.metadataFetchedAt?.toString(),
					placeholderIcon = CoverArtPlaceholderIcon.Artist,
					isArtist = true,
					modifier = Modifier.size(50.dp),
					shape = preferenceManager.artistImageShape.decreasedShape
				)
			},
			content = { MarqueeText(artist.name) },
			supportingContent = {
				Text(
					text = artist.albumCount.let {
						pluralStringResource(R.plurals.count_albums, it, it)
					}
				)
			},
			colors = colors
		)

		HorizontalDivider(Modifier.padding(horizontal = 8.dp, vertical = 2.dp))

		val externalUrl = artist.externalUrl
			?: artist.musicBrainzId?.let { "https://musicbrainz.org/artist/$it" }
		Column(Modifier.verticalScroll(rememberScrollState())) {
			if (starred != null && onSetStarred != null) {
				SheetActionItem(
					icon = if (starred) Icons.Filled.Star else Icons.Outlined.Star,
					label = stringResource(
						if (starred) R.string.action_remove_star else R.string.action_star
					),
					onDismissRequest = onDismissRequest,
					onClick = { onSetStarred(!starred) }
				)
			}

			if (onRefreshMetadata != null) {
				SheetActionItem(
					icon = Icons.Outlined.Refresh,
					label = stringResource(R.string.action_refresh_metadata),
					onDismissRequest = onDismissRequest,
					onClick = { onRefreshMetadata() }
				)
			}

			if (externalUrl != null) {
				val host = externalUrl.toUri().host.orEmpty()
				SheetActionItem(
					icon = when {
						host.endsWith("last.fm") -> Icons.Brand.LastFM
						host.endsWith("musicbrainz.org") -> Icons.Brand.MusicBrainz
						else -> Icons.Outlined.External
					},
					label = stringResource(
						when {
							host.endsWith("last.fm") -> R.string.action_view_on_lastfm
							host.endsWith("musicbrainz.org") -> R.string.action_view_on_musicbrainz
							else -> R.string.action_view_artist_profile
						}
					),
					onDismissRequest = onDismissRequest,
					onClick = { linkToOpen = externalUrl },
					dismissOnClick = false
				)
			}

			if (onPlayNext != null) {
				SheetActionItem(
					icon = Icons.Outlined.QueuePlayNext,
					label = stringResource(R.string.action_play_next),
					onDismissRequest = onDismissRequest,
					onClick = { onPlayNext() }
				)
			}

			if (onAddToQueue != null) {
				SheetActionItem(
					icon = Icons.Outlined.Queue,
					label = stringResource(R.string.action_add_to_queue),
					onDismissRequest = onDismissRequest,
					onClick = { onAddToQueue() }
				)
			}

			if (onAddAllToPlaylist != null) {
				SheetActionItem(
					icon = Icons.Outlined.PlaylistAdd,
					label = stringResource(R.string.action_add_to_playlist),
					onDismissRequest = onDismissRequest,
					onClick = { onAddAllToPlaylist() }
				)
			}

			if (downloadStatus != null) {
				when (downloadStatus) {
					DownloadStatus.DOWNLOADING -> SheetActionItem(
						icon = Icons.Outlined.Close,
						label = stringResource(R.string.action_cancel_download),
						onDismissRequest = onDismissRequest,
						onClick = { onCancelDownloadAll?.invoke() }
					)

					DownloadStatus.DOWNLOADED -> SheetActionItem(
						icon = Icons.Outlined.Delete,
						label = stringResource(R.string.action_delete_download),
						onDismissRequest = onDismissRequest,
						onClick = {
							downloadDeletionHandler.requestDelete(
								target = DeleteDownloadTarget.Collection(
									name = artist.name,
									songIds = emptyList(),
									type = DownloadDeletionType.ARTIST
								),
								onConfirmed = onDeleteDownloadAll
							)
						},
						dismissOnClick = false
					)

					DownloadStatus.FAILED -> SheetActionItem(
						icon = Icons.Outlined.DownloadOff,
						label = stringResource(R.string.info_download_failed),
						labelColor = MaterialTheme.colorScheme.error,
						iconTint = MaterialTheme.colorScheme.error,
						supportingContent = {
							Text(
								text = stringResource(R.string.info_click_to_retry),
								color = MaterialTheme.colorScheme.error,
								style = MaterialTheme.typography.labelSmall
							)
						},
						onDismissRequest = onDismissRequest,
						onClick = { onDownloadAll?.invoke() }
					)

					else -> SheetActionItem(
						icon = Icons.Outlined.Download,
						label = stringResource(R.string.action_download),
						onDismissRequest = onDismissRequest,
						onClick = { onDownloadAll?.invoke() }
					)
				}
			} else if (onDownloadAll != null) {
				SheetActionItem(
					icon = Icons.Outlined.Download,
					label = stringResource(R.string.action_download),
					onDismissRequest = onDismissRequest,
					onClick = { onDownloadAll() }
				)
			}
		}
	}

	LinkConfirmationDialog(
		linkToOpen = linkToOpen,
		onDismissRequest = { linkToOpen = null }
	)
}
