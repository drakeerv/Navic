/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.ui.component.sheet

import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.koinInject
import paige.navic.R
import paige.navic.core.navigation.LocalNavStack
import paige.navic.core.navigation.Screen
import paige.navic.core.ui.component.MarqueeText
import paige.navic.database.entity.DownloadStatus
import paige.navic.designsystem.theme.NavicTheme
import paige.navic.designsystem.theme.positive
import paige.navic.domain.manager.playback.SleepTimerManager
import paige.navic.domain.manager.playback.SleepTimerMode
import paige.navic.domain.manager.session.SessionManager
import paige.navic.domain.manager.session.canUserShare
import paige.navic.domain.manager.session.connectivity.ReachabilityFlow
import paige.navic.domain.manager.session.supportsDownloads
import paige.navic.domain.manager.session.supportsRatings
import paige.navic.domain.model.DomainExplicitStatus
import paige.navic.domain.model.DomainSong
import paige.navic.icons.Icons
import paige.navic.icons.filled.Star
import paige.navic.icons.outlined.Album
import paige.navic.icons.outlined.Artist
import paige.navic.icons.outlined.Bedtime
import paige.navic.icons.outlined.Close
import paige.navic.icons.outlined.Delete
import paige.navic.icons.outlined.Download
import paige.navic.icons.outlined.DownloadOff
import paige.navic.icons.outlined.Info
import paige.navic.icons.outlined.InstantMix
import paige.navic.icons.outlined.PlaylistAdd
import paige.navic.icons.outlined.PlaylistRemove
import paige.navic.icons.outlined.Queue
import paige.navic.icons.outlined.QueuePlayNext
import paige.navic.icons.outlined.Share
import paige.navic.icons.outlined.Speed
import paige.navic.icons.outlined.Star
import paige.navic.preferences.PreferenceManager
import paige.navic.ui.component.common.CoverArt
import paige.navic.ui.component.common.CoverArtPlaceholderIcon
import paige.navic.ui.component.common.RatingRow
import paige.navic.ui.component.dialog.DeleteDownloadTarget
import paige.navic.ui.component.dialog.rememberDownloadDeletionHandler
import paige.navic.ui.util.InlineExplicitIcon
import paige.navic.ui.util.buildSongInfoString
import paige.navic.ui.util.label
import paige.navic.ui.util.rememberColorSchemeFromCoverArt

@Composable
fun SongSheet(
	onDismissRequest: () -> Unit,
	song: DomainSong,
	isPlaylist: Boolean = false,
	starred: Boolean? = null,
	onSetStarred: ((Boolean) -> Unit)? = null,
	onShare: (() -> Unit)? = null,
	onPlayNext: (() -> Unit)? = null,
	onAddToQueue: (() -> Unit)? = null,
	onInstantMix: (() -> Unit)? = null,
	onTrackInfo: (() -> Unit)? = null,
	onViewAlbum: (() -> Unit)? = null,
	onViewArtist: (() -> Unit)? = null,
	onAddToPlaylist: (() -> Unit)? = null,
	onRemoveFromPlaylist: (() -> Unit)? = null,
	downloadStatus: DownloadStatus? = null,
	onDownload: (() -> Unit)? = null,
	onCancelDownload: (() -> Unit)? = null,
	onDeleteDownload: (() -> Unit)? = null,
	rating: Int? = null,
	onSetRating: ((Int) -> Unit)? = null,
	showSleepTimer: Boolean = false,
	onSleepTimer: (() -> Unit)? = null,
	showPlaybackSpeed: Boolean = false,
	onPlaybackSpeed: (() -> Unit)? = null,
	useSongTheme: Boolean = true
) {
	val preferenceManager = koinInject<PreferenceManager>()
	val sessionManager = koinInject<SessionManager>()
	val context = LocalContext.current

	val reachability = koinInject<ReachabilityFlow>()
	val isReachable by reachability.isReachable.collectAsStateWithLifecycle()

	val sleepTimerManager = koinInject<SleepTimerManager>()
	val sleepTimerMode by sleepTimerManager.mode.collectAsStateWithLifecycle()

	val downloadDeletionHandler = rememberDownloadDeletionHandler()

	val colorScheme = if (useSongTheme) rememberColorSchemeFromCoverArt(song.coverArtId) else null

	val backStack = LocalNavStack.current

	NavicTheme(colorScheme) {
		val colors = ListItemDefaults.colors(
			containerColor = Color.Transparent,
			trailingIconColor = MaterialTheme.colorScheme.onSurface,
			headlineColor = MaterialTheme.colorScheme.onSurface
		)
		ActionSheet(
			onDismissRequest = onDismissRequest,
			containerColor = MaterialTheme.colorScheme.surface,
		) {
			ListItem(
				content = {
					MarqueeText(
						text = buildAnnotatedString {
							append(song.title)
							if (song.explicitStatus == DomainExplicitStatus.Explicit) {
								append(" ")
								appendInlineContent("InlineExplicitIcon")
							}
						},
						inlineContent = InlineExplicitIcon,
					)
				},
				supportingContent = {
					MarqueeText(
						buildSongInfoString(
							song = song,
							onClickArtist = {
								onDismissRequest()
								backStack.add(Screen.ArtistDetail(it))
							}
						)
					)
				},
				leadingContent = {
					CoverArt(
						coverArtId = song.coverArtId,
						modifier = Modifier.size(50.dp),
						placeholderIcon = CoverArtPlaceholderIcon.Song,
						shape = preferenceManager.coverArtShape.decreasedShape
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

				if (onShare != null && sessionManager.canUserShare()) {
					SheetActionItem(
						icon = Icons.Outlined.Share,
						label = stringResource(R.string.action_share),
						onDismissRequest = onDismissRequest,
						onClick = onShare
					)
				}

				if (downloadStatus != null && sessionManager.supportsDownloads()) {
					when (downloadStatus) {
						DownloadStatus.DOWNLOADING -> SheetActionItem(
							icon = Icons.Outlined.Close,
							label = stringResource(R.string.action_cancel_download),
							onDismissRequest = onDismissRequest,
							onClick = { onCancelDownload?.invoke() }
						)

						DownloadStatus.DOWNLOADED -> SheetActionItem(
							icon = Icons.Outlined.Delete,
							label = stringResource(R.string.action_delete_download),
							onDismissRequest = onDismissRequest,
							onClick = {
								downloadDeletionHandler.requestDelete(
									target = DeleteDownloadTarget.Single(song.id, song.title),
									onConfirmed = onDeleteDownload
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
							onClick = { onDownload?.invoke() }
						)

						else -> SheetActionItem(
							icon = Icons.Outlined.Download,
							label = stringResource(R.string.action_download),
							onDismissRequest = onDismissRequest,
							onClick = { onDownload?.invoke() }
						)
					}
				} else if (onDownload != null && sessionManager.supportsDownloads()) {
					SheetActionItem(
						icon = Icons.Outlined.Download,
						label = stringResource(R.string.action_download),
						onDismissRequest = onDismissRequest,
						onClick = { onDownload() }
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

				if (onInstantMix != null) {
					SheetActionItem(
						icon = Icons.Outlined.InstantMix,
						label = stringResource(R.string.action_instant_mix),
						onDismissRequest = onDismissRequest,
						onClick = { onInstantMix() },
						enabled = isReachable
					)
				}

				if (onAddToPlaylist != null) {
					SheetActionItem(
						icon = Icons.Outlined.PlaylistAdd,
						label = stringResource(
							if (isPlaylist) R.string.action_add_to_another_playlist
							else R.string.action_add_to_playlist
						),
						onDismissRequest = onDismissRequest,
						onClick = { onAddToPlaylist() }
					)
				}

				if (onRemoveFromPlaylist != null && isPlaylist) {
					SheetActionItem(
						icon = Icons.Outlined.PlaylistRemove,
						label = stringResource(R.string.action_remove_from_playlist),
						onDismissRequest = onDismissRequest,
						onClick = { onRemoveFromPlaylist() }
					)
				}

				if (onViewAlbum != null) {
					SheetActionItem(
						icon = Icons.Outlined.Album,
						label = stringResource(R.string.action_view_album),
						onDismissRequest = onDismissRequest,
						onClick = { onViewAlbum() }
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

				if (showSleepTimer) {
					val isEnabled = sleepTimerMode !is SleepTimerMode.Disabled
					SheetActionItem(
						icon = Icons.Outlined.Bedtime,
						label = when (val mode = sleepTimerMode) {
							is SleepTimerMode.Time -> stringResource(
								R.string.action_sleep_timer_enabled,
								sleepTimerManager.timeLeft?.label() ?: ""
							)

							is SleepTimerMode.Songs -> stringResource(
								R.string.action_sleep_timer_songs_enabled,
								mode.remaining
							)

							is SleepTimerMode.EndOfQueue -> stringResource(
								R.string.action_sleep_timer_queue_enabled
							)

							else -> stringResource(R.string.action_sleep_timer)
						},
						labelColor = if (isEnabled) MaterialTheme.colorScheme.positive else Color.Unspecified,
						iconTint = if (isEnabled) MaterialTheme.colorScheme.positive else MaterialTheme.colorScheme.onSurfaceVariant,
						onDismissRequest = onDismissRequest,
						onClick = { onSleepTimer?.invoke() },
						dismissOnClick = false
					)
				}

				if (showPlaybackSpeed) {
					val blocked =
						preferenceManager.floatOutputEnabled || preferenceManager.nativeAudioTrackSink

					SheetActionItem(
						icon = Icons.Outlined.Speed,
						label = stringResource(R.string.option_playback_speed),
						onDismissRequest = onDismissRequest,
						onClick = {
							if (blocked) {
								Toast.makeText(
									context,
									R.string.toast_float_output_speed,
									Toast.LENGTH_SHORT
								).show()
							} else {
								onPlaybackSpeed?.invoke()
							}
						},
						dismissOnClick = false,
						labelColor = if (blocked) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f) else Color.Unspecified,
						iconTint = if (blocked) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f) else null
					)
				}

				if (onTrackInfo != null) {
					SheetActionItem(
						icon = Icons.Outlined.Info,
						label = stringResource(R.string.action_track_info),
						onDismissRequest = onDismissRequest,
						onClick = {
							onDismissRequest()
							onTrackInfo()
						},
						dismissOnClick = false
					)
				}
			}
		}
	}
}
