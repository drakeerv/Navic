/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.ui.component.sheet

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import paige.navic.R
import paige.navic.core.ui.component.MarqueeText
import paige.navic.database.entity.DownloadStatus
import paige.navic.domain.manager.session.DownloadManager
import paige.navic.domain.manager.session.SessionManager
import paige.navic.domain.manager.session.canUserShare
import paige.navic.domain.manager.session.isJellyfin
import paige.navic.domain.manager.session.isNavidrome
import paige.navic.domain.manager.session.supportsDownloads
import paige.navic.domain.manager.session.supportsRatings
import paige.navic.domain.model.DomainAlbum
import paige.navic.domain.model.DomainAlbumInfo
import paige.navic.domain.model.DomainPlaylist
import paige.navic.domain.model.DomainSongCollection
import paige.navic.icons.Icons
import paige.navic.icons.brand.LastFM
import paige.navic.icons.brand.MusicBrainz
import paige.navic.icons.filled.Star
import paige.navic.icons.outlined.Artist
import paige.navic.icons.outlined.Close
import paige.navic.icons.outlined.Delete
import paige.navic.icons.outlined.Download
import paige.navic.icons.outlined.DownloadOff
import paige.navic.icons.outlined.ImageArrowUp
import paige.navic.icons.outlined.PlaylistAdd
import paige.navic.icons.outlined.PlaylistRemove
import paige.navic.icons.outlined.Queue
import paige.navic.icons.outlined.QueuePlayNext
import paige.navic.icons.outlined.Share
import paige.navic.icons.outlined.Star
import paige.navic.preferences.PreferenceManager
import paige.navic.ui.component.common.CoverArt
import paige.navic.ui.component.common.CoverArtPlaceholderIcon
import paige.navic.ui.component.common.RatingRow
import paige.navic.ui.component.dialog.DeleteDownloadTarget
import paige.navic.ui.component.dialog.LinkConfirmationDialog
import paige.navic.ui.component.dialog.rememberDownloadDeletionHandler
import paige.navic.ui.theme.ThemeConstants

@Composable
fun CollectionSheet(
	onDismissRequest: () -> Unit,
	collection: DomainSongCollection,
	albumInfo: DomainAlbumInfo? = null,
	onShare: (() -> Unit)? = null,
	onUploadCover: (() -> Unit)? = null,
	onRemoveCover: (() -> Unit)? = null,
	onPlayNext: (() -> Unit)? = null,
	onAddToQueue: (() -> Unit)? = null,
	onAddAllToPlaylist: (() -> Unit)? = null,
	onViewArtist: (() -> Unit)? = null,
	starred: Boolean? = null,
	onSetStarred: ((Boolean) -> Unit)? = null,
	onDelete: (() -> Unit)? = null,
	rating: Int? = null,
	onSetRating: ((Int) -> Unit)? = null,
	isImageAbsent: Boolean = false
) {
	val downloadManager = koinInject<DownloadManager>()
	val preferenceManager = koinInject<PreferenceManager>()
	val sessionManager = koinInject<SessionManager>()
	val scope = rememberCoroutineScope()
	val downloadStatus by downloadManager
		.getCollectionDownloadStatus(collection.songs.map { it.id })
		.collectAsStateWithLifecycle(initialValue = DownloadStatus.NOT_DOWNLOADED)

	val colors = ListItemDefaults.colors(
		containerColor = Color.Transparent,
		trailingIconColor = MaterialTheme.colorScheme.onSurface,
		headlineColor = MaterialTheme.colorScheme.onSurface
	)
	var linkToOpen by rememberSaveable { mutableStateOf<String?>(null) }
	val canEditCover = collection is DomainPlaylist &&
		collection.readOnly != true &&
		(sessionManager.isNavidrome() || sessionManager.isJellyfin())
	val downloadDeletionHandler = rememberDownloadDeletionHandler()

	ActionSheet(
		onDismissRequest = onDismissRequest,
		expandedOnly = false
	) {
		ListItem(
			leadingContent = {
				CoverArt(
					coverArtId = collection.coverArtId,
					coverVersion = (collection as? DomainPlaylist)
						?.modifiedAt
						?.toEpochMilliseconds()
						?.toString(),
					placeholderIcon = when (collection) {
						is DomainPlaylist -> CoverArtPlaceholderIcon.Playlist
						else -> CoverArtPlaceholderIcon.Album
					},
					modifier = Modifier.size(50.dp),
					shape = preferenceManager.coverArtShape.decreasedShape
				)
			},
			content = { MarqueeText(collection.name.orEmpty()) },
			supportingContent = {
				MarqueeText(
					listOfNotNull(
						(collection as? DomainAlbum)?.artistName,
						(collection as? DomainPlaylist)?.comment,
						(collection as? DomainAlbum)?.genre,
						(collection as? DomainAlbum)?.year,
						collection.songCount.let {
							pluralStringResource(R.plurals.count_songs, it, it)
						}
					).joinToString(" • ")
				)
			},
			colors = colors
		)
		if (rating != null && onSetRating != null && preferenceManager.enableRatings && sessionManager.supportsRatings()) {
			RatingRow(
				rating = rating,
				setRating = onSetRating
			)
			Spacer(Modifier.height(14.dp))
		}

		HorizontalDivider(Modifier.padding(horizontal = 8.dp, vertical = 2.dp))

		val lastFmUrl = albumInfo?.lastFmUrl
		val musicBrainzId = albumInfo?.musicBrainzId
		Column(
			modifier = Modifier
				.verticalScroll(rememberScrollState())
				.padding(top = ThemeConstants.TopSpacer)
		) {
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

			if (lastFmUrl != null) {
				SheetActionItem(
					icon = Icons.Brand.LastFM,
					label = stringResource(R.string.action_view_on_lastfm),
					onDismissRequest = onDismissRequest,
					onClick = { linkToOpen = lastFmUrl },
					dismissOnClick = false
				)
			}

			if (musicBrainzId != null) {
				SheetActionItem(
					icon = Icons.Brand.MusicBrainz,
					label = stringResource(R.string.action_view_on_musicbrainz),
					onDismissRequest = onDismissRequest,
					onClick = { linkToOpen = "https://musicbrainz.org/release/$musicBrainzId" },
					dismissOnClick = false
				)
			}

			if (onShare != null && sessionManager.canUserShare()) {
				SheetActionItem(
					icon = Icons.Outlined.Share,
					label = stringResource(R.string.action_share),
					onDismissRequest = onDismissRequest,
					onClick = onShare
				)
			}

			if (canEditCover && onUploadCover != null) {
				SheetActionItem(
					icon = Icons.Outlined.ImageArrowUp,
					label = stringResource(
						if (isImageAbsent) {
							R.string.action_upload_cover
						} else {
							R.string.action_replace_cover
						}
					),
					onDismissRequest = onDismissRequest,
					onClick = { onUploadCover() }
				)
			}

			if (canEditCover && onRemoveCover != null && !isImageAbsent) {
				SheetActionItem(
					icon = Icons.Outlined.Delete,
					label = stringResource(R.string.action_remove_cover),
					onDismissRequest = onDismissRequest,
					onClick = { onRemoveCover() }
				)
			}

			if (onPlayNext != null) {
				SheetActionItem(
					icon = Icons.Outlined.QueuePlayNext,
					label = stringResource(R.string.action_play_next),
					onDismissRequest = onDismissRequest,
					onClick = { onPlayNext() },
					enabled = collection.songs.isNotEmpty()
				)
			}

			if (onAddToQueue != null) {
				SheetActionItem(
					icon = Icons.Outlined.Queue,
					label = stringResource(R.string.action_add_to_queue),
					onDismissRequest = onDismissRequest,
					onClick = { onAddToQueue() },
					enabled = collection.songs.isNotEmpty()
				)
			}

			if (onAddAllToPlaylist != null) {
				SheetActionItem(
					icon = Icons.Outlined.PlaylistAdd,
					label = stringResource(R.string.action_add_to_playlist),
					onDismissRequest = onDismissRequest,
					onClick = { onAddAllToPlaylist() },
					enabled = collection.songs.isNotEmpty()
				)
			}

			if (onViewArtist != null) {
				SheetActionItem(
					icon = Icons.Outlined.Artist,
					label = stringResource(R.string.action_view_artist),
					onDismissRequest = onDismissRequest,
					onClick = { onViewArtist() }
				)
			}

			if (sessionManager.supportsDownloads()) when (downloadStatus) {
				DownloadStatus.DOWNLOADING -> SheetActionItem(
					icon = Icons.Outlined.Close,
					label = stringResource(R.string.action_cancel_download),
					onDismissRequest = onDismissRequest,
					onClick = {
						downloadManager.cancelCollectionDownload(collection.songs.map { it.id })
					}
				)

				DownloadStatus.DOWNLOADED -> SheetActionItem(
					icon = Icons.Outlined.Delete,
					label = stringResource(R.string.action_delete_download),
					onDismissRequest = onDismissRequest,
					onClick = {
						downloadDeletionHandler.requestDelete(
							DeleteDownloadTarget.Collection.of(
								collection
							)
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
					onClick = {
						scope.launch {
							downloadManager.downloadCollection(collection.songs.map { it.id })
						}
					}
				)

				else -> SheetActionItem(
					icon = Icons.Outlined.Download,
					label = stringResource(R.string.action_download),
					onDismissRequest = onDismissRequest,
					onClick = {
						scope.launch {
							downloadManager.downloadCollection(collection.songs.map { it.id })
						}
					}
				)
			}

			if (onDelete != null) {
				SheetActionItem(
					icon = Icons.Outlined.PlaylistRemove,
					label = stringResource(R.string.action_delete),
					onDismissRequest = onDismissRequest,
					onClick = { onDelete() }
				)
			}
		}
	}

	LinkConfirmationDialog(
		linkToOpen = linkToOpen,
		onDismissRequest = { linkToOpen = null }
	)
}
