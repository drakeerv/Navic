/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.ui.screen.collection.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.dropUnlessResumed
import kotlinx.collections.immutable.persistentListOf
import org.koin.compose.koinInject
import paige.navic.core.navigation.LocalNavStack
import paige.navic.core.navigation.Screen
import paige.navic.database.entity.DownloadStatus
import paige.navic.database.entity.toQueueSong
import paige.navic.domain.model.DomainSong
import paige.navic.playback.PlayerRepository
import paige.navic.ui.component.dialog.QueueDuplicateActionDialog
import paige.navic.ui.component.dialog.rememberQueueDuplicateAction
import paige.navic.ui.component.sheet.SongSheet
import paige.navic.ui.screen.playlist.dialog.PlaylistUpdateDialog
import paige.navic.ui.screen.song.SongDetailSheet

@Composable
fun CollectionDetailScreenSongRowDropdown(
	expanded: Boolean,
	onDismissRequest: () -> Unit,
	onRemoveStar: () -> Unit,
	onAddStar: () -> Unit,
	onShare: () -> Unit,
	isPlaylist: Boolean = false,
	collectionId: String? = null,
	song: DomainSong,
	onRemoveFromPlaylist: () -> Unit,
	starred: Boolean,
	downloadStatus: DownloadStatus?,
	onDownload: () -> Unit,
	onCancelDownload: () -> Unit,
	onDeleteDownload: () -> Unit,
	onPlayNext: () -> Unit,
	onAddToQueue: () -> Unit,
	rating: Int,
	onSetRating: (Int) -> Unit
) {
	val player = koinInject<PlayerRepository>()
	val backStack = LocalNavStack.current
	var playlistDialogShown by rememberSaveable { mutableStateOf(false) }
	var trackInfoSongId by rememberSaveable { mutableStateOf<String?>(null) }

	val queueDuplicateAction = rememberQueueDuplicateAction(song)

	if (expanded) {
		val albumId = song.albumId
		SongSheet(
			onDismissRequest = onDismissRequest,
			song = song,
			isPlaylist = isPlaylist,
			starred = starred,
			onSetStarred = { starred ->
				if (starred) onAddStar() else onRemoveStar()
			},
			onShare = onShare,
			onPlayNext = {
				queueDuplicateAction.request(playNext = true, action = onPlayNext)
			},
			onAddToQueue = {
				queueDuplicateAction.request(playNext = false, action = onAddToQueue)
			},
			onInstantMix = { player.playInstantMix(song.toQueueSong()) },
			onTrackInfo = {
				trackInfoSongId = song.id
			},
			onViewAlbum = if (isPlaylist && albumId != null) {
				dropUnlessResumed {
					backStack.add(
						Screen.CollectionDetail(
							collectionId = albumId
						)
					)
				}
			} else null,
			onViewArtist = dropUnlessResumed {
				backStack.add(Screen.ArtistDetail(song.artistId))
			},
			onAddToPlaylist = {
				playlistDialogShown = true
			},
			onRemoveFromPlaylist = onRemoveFromPlaylist,
			downloadStatus = downloadStatus,
			onDownload = onDownload,
			onCancelDownload = onCancelDownload,
			onDeleteDownload = onDeleteDownload,
			rating = rating,
			onSetRating = onSetRating
		)
	}

	if (playlistDialogShown) {
		PlaylistUpdateDialog(
			songIds = persistentListOf(song.id),
			playlistToExclude = if (isPlaylist) collectionId else null,
			onDismissRequest = { playlistDialogShown = false }
		)
	}

	trackInfoSongId?.let {
		SongDetailSheet(
			songId = it,
			coverArtId = song.coverArtId,
			onDismissRequest = { trackInfoSongId = null }
		)
	}

	QueueDuplicateActionDialog(
		action = queueDuplicateAction,
		onPlayNext = onPlayNext,
		onAddToQueue = onAddToQueue,
		onDismissRequest = onDismissRequest
	)
}
