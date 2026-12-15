/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.ui.screen.nowPlaying.component.controls

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.dropUnlessResumed
import kotlinx.collections.immutable.persistentListOf
import org.koin.compose.koinInject
import paige.navic.R
import paige.navic.core.navigation.LocalNavStack
import paige.navic.core.navigation.Screen
import paige.navic.database.entity.toQueueSong
import paige.navic.designsystem.theme.NavicTheme
import paige.navic.domain.manager.session.DownloadManager
import paige.navic.domain.model.DomainPlaylist
import paige.navic.icons.Icons
import paige.navic.icons.outlined.MoreHoriz
import paige.navic.playback.PlayerRepository
import paige.navic.ui.component.dialog.ShareSheet
import paige.navic.ui.component.sheet.SleepTimerSheet
import paige.navic.ui.component.sheet.SongSheet
import paige.navic.ui.screen.nowPlaying.PlaybackSpeedSheet
import paige.navic.ui.screen.playlist.sheet.PlaylistUpdateDialog
import paige.navic.ui.screen.song.SongDetailSheet
import paige.navic.ui.util.rememberColorSchemeFromCoverArt

@Composable
fun NowPlayingMoreButton(
	songRating: Int,
	onSetSongRating: (Int) -> Unit
) {
	val backStack = LocalNavStack.current
	val player = koinInject<PlayerRepository>()
	val playerState by player.uiState.collectAsStateWithLifecycle()
	val song = playerState.currentSong
	val downloadManager = koinInject<DownloadManager>()
	val allDownloads by downloadManager.allDownloads.collectAsStateWithLifecycle(emptyList())
	val download = song?.let { s -> allDownloads.find { it.songId == s.id } }

	var expanded by remember { mutableStateOf(false) }
	var sleepTimerSheetShown by rememberSaveable { mutableStateOf(false) }
	var playbackSpeedSheetShown by rememberSaveable { mutableStateOf(false) }
	var trackInfoSongId by rememberSaveable { mutableStateOf<String?>(null) }
	var playlistSongId by rememberSaveable { mutableStateOf<String?>(null) }
	var shareId by remember { mutableStateOf<String?>(null) }
	val colorScheme = rememberColorSchemeFromCoverArt(song?.coverArtId)

	IconButton(
		onClick = {
			expanded = true
		},
		colors = IconButtonDefaults.filledTonalIconButtonColors(),
		modifier = Modifier.size(32.dp),
		enabled = song != null
	) {
		Icon(
			imageVector = Icons.Outlined.MoreHoriz,
			contentDescription = stringResource(R.string.action_more)
		)
	}

	if (expanded && song != null) {
		val isRadio = song.id.startsWith("radio_")
		NavicTheme(colorScheme) {
			SongSheet(
				onDismissRequest = { expanded = false },
				song = song,
				isPlaylist = playerState.currentCollection is DomainPlaylist,
				downloadStatus = if (isRadio) null else download?.status,
				onDownload = if (isRadio) null else {
					{ downloadManager.downloadSong(song.id) }
				},
				onCancelDownload = if (isRadio) null else {
					{ downloadManager.cancelDownload(song.id) }
				},
				onDeleteDownload = if (isRadio) null else {
					{ downloadManager.deleteDownload(song.id) }
				},
				onInstantMix = if (isRadio) null else {
					{ player.playInstantMix(song.toQueueSong()) }
				},
				onViewAlbum = dropUnlessResumed {
					song.albumId?.let { albumId ->
						backStack.remove(Screen.NowPlaying)
						backStack.add(Screen.CollectionDetail(albumId))
					}
				},
				onViewArtist = dropUnlessResumed {
					backStack.remove(Screen.NowPlaying)
					backStack.add(Screen.ArtistDetail(song.artistId))
				},
				onShare = {
					shareId = song.id
				},
				onAddToPlaylist = {
					playlistSongId = song.id
				},
				onTrackInfo = {
					expanded = false
					trackInfoSongId = song.id
				},
				rating = songRating,
				onSetRating = onSetSongRating,
				showSleepTimer = true,
				onSleepTimer = {
					expanded = false
					sleepTimerSheetShown = true
				},
				showPlaybackSpeed = true,
				onPlaybackSpeed = {
					expanded = false
					playbackSpeedSheetShown = true
				}
			)
		}
	}

	if (sleepTimerSheetShown) {
		NavicTheme(colorScheme) {
			SleepTimerSheet(
				onDismissRequest = { sleepTimerSheetShown = false }
			)
		}
	}

	if (playbackSpeedSheetShown) {
		NavicTheme(colorScheme) {
			PlaybackSpeedSheet(
				onDismissRequest = { playbackSpeedSheetShown = false }
			)
		}
	}

	trackInfoSongId?.let { songId ->
		SongDetailSheet(
			songId = songId,
			onDismissRequest = { trackInfoSongId = null }
		)
	}

	playlistSongId?.let { songId ->
		NavicTheme(colorScheme) {
			PlaylistUpdateDialog(
				songIds = persistentListOf(songId),
				onDismissRequest = { playlistSongId = null }
			)
		}
	}

	NavicTheme(colorScheme) {
		ShareSheet(
			id = shareId,
			onDismissRequest = { shareId = null }
		)
	}
}
