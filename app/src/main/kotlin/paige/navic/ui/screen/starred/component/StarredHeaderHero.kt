/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.ui.screen.starred.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import paige.navic.R
import paige.navic.database.entity.DownloadStatus
import paige.navic.database.entity.QueueSong
import paige.navic.domain.manager.session.DownloadManager
import paige.navic.domain.manager.session.SessionManager
import paige.navic.domain.manager.session.supportsDownloads
import paige.navic.domain.manager.ui.SnackBarManager
import paige.navic.domain.model.settings.DownloadDeletionType
import paige.navic.icons.Icons
import paige.navic.icons.filled.Star
import paige.navic.playback.PlayerRepository
import paige.navic.ui.component.common.DownloadActionButton
import paige.navic.ui.component.common.PlayButton
import paige.navic.ui.component.common.ShuffleButton
import paige.navic.ui.component.dialog.DeleteDownloadTarget
import paige.navic.ui.component.dialog.rememberDownloadDeletionHandler

@Composable
fun StarredHeaderHero(
	songCount: Int,
	albumCount: Int,
	playlistCount: Int,
	artistCount: Int,
	allStarredSongs: List<QueueSong>,
	allStarredSongIds: List<String>
) {
	val player = koinInject<PlayerRepository>()
	val snackBarManager = koinInject<SnackBarManager>()
	val downloadManager = koinInject<DownloadManager>()
	val sessionManager = koinInject<SessionManager>()
	val downloadDeletionHandler = rememberDownloadDeletionHandler()
	val scope = rememberCoroutineScope()

	val downloadStatus by downloadManager
		.getCollectionDownloadStatus(allStarredSongIds)
		.collectAsStateWithLifecycle(initialValue = DownloadStatus.NOT_DOWNLOADED)

	val hasSongs = allStarredSongs.isNotEmpty()
	val supportsDownloads = sessionManager.supportsDownloads()

	Card(
		modifier = Modifier
			.fillMaxWidth()
			.padding(horizontal = 16.dp, vertical = 4.dp),
		shape = MaterialTheme.shapes.extraLarge,
		colors = CardDefaults.cardColors(
			containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
		)
	) {
		Column(
			modifier = Modifier.padding(20.dp),
			verticalArrangement = Arrangement.spacedBy(16.dp)
		) {
			Row(
				verticalAlignment = Alignment.CenterVertically,
				horizontalArrangement = Arrangement.spacedBy(16.dp)
			) {
				Surface(
					shape = CircleShape,
					color = MaterialTheme.colorScheme.primaryContainer,
					contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
					modifier = Modifier.size(56.dp)
				) {
					Box(contentAlignment = Alignment.Center) {
						Icon(
							imageVector = Icons.Filled.Star,
							contentDescription = null,
							modifier = Modifier.size(30.dp)
						)
					}
				}

				Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
					Text(
						text = stringResource(R.string.title_starred),
						style = MaterialTheme.typography.headlineSmall,
						fontWeight = FontWeight.Bold,
						color = MaterialTheme.colorScheme.onSurface
					)

					val songsText = if (songCount > 0) pluralStringResource(
						R.plurals.count_songs,
						songCount,
						songCount
					) else null
					val albumsText = if (albumCount > 0) pluralStringResource(
						R.plurals.count_albums,
						albumCount,
						albumCount
					) else null
					val playlistsLabel = stringResource(R.string.title_playlists).lowercase()
					val artistsLabel = stringResource(R.string.title_artists).lowercase()

					val summaryText = remember(
						songCount,
						albumCount,
						playlistCount,
						artistCount,
						songsText,
						albumsText,
						playlistsLabel,
						artistsLabel
					) {
						listOfNotNull(
							songsText,
							albumsText,
							if (playlistCount > 0) "$playlistCount $playlistsLabel" else null,
							if (artistCount > 0) "$artistCount $artistsLabel" else null
						).joinToString(" • ")
					}

					Text(
						text = summaryText.ifEmpty { stringResource(R.string.info_no_starred) },
						style = MaterialTheme.typography.bodyMedium,
						color = MaterialTheme.colorScheme.onSurfaceVariant
					)
				}
			}

			HorizontalDivider(
				color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
			)

			Row(
				modifier = Modifier.fillMaxWidth(),
				verticalAlignment = Alignment.CenterVertically,
				horizontalArrangement = Arrangement.spacedBy(10.dp)
			) {
				val buttonHeight = 44.dp

				PlayButton(
					onClick = {
						player.setShuffle(false)
						player.playNow(allStarredSongs)
					},
					enabled = hasSongs,
					modifier = Modifier
						.weight(1f)
						.height(buttonHeight),
					iconSize = 22.dp,
					iconPaddingEnd = 2.dp
				)

				ShuffleButton(
					onClick = {
						player.setShuffle(true)
						player.playNow(allStarredSongs, allStarredSongs.indices.random())
					},
					enabled = hasSongs,
					modifier = Modifier
						.weight(1f)
						.height(buttonHeight),
					iconSize = 22.dp,
					iconPaddingEnd = 2.dp
				)

				if (supportsDownloads) {
					val starredTitle = stringResource(R.string.title_starred)
					DownloadActionButton(
						status = downloadStatus,
						enabled = allStarredSongIds.isNotEmpty() ||
							(downloadStatus == DownloadStatus.DOWNLOADED || downloadStatus == DownloadStatus.DOWNLOADING),
						onDownload = {
							scope.launch {
								downloadManager.downloadCollection(allStarredSongIds)
								snackBarManager.notify(R.string.notice_download_started)
							}
						},
						onCancelDownload = {
							downloadManager.cancelCollectionDownload(allStarredSongIds)
						},
						onDeleteDownload = {
							downloadDeletionHandler.requestDelete(
								target = DeleteDownloadTarget.Collection(
									name = starredTitle,
									songIds = allStarredSongIds,
									type = DownloadDeletionType.PLAYLIST
								),
								notifySnackBar = true
							)
						},
						modifier = Modifier.size(width = 52.dp, height = buttonHeight),
						cancelDescription = stringResource(R.string.action_cancel)
					)
				}
			}
		}
	}
}
