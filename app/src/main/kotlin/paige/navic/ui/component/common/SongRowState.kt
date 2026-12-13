/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.ui.component.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.koinInject
import paige.navic.database.entity.DownloadEntity
import paige.navic.database.entity.DownloadStatus
import paige.navic.domain.manager.session.DownloadManager
import paige.navic.domain.model.DomainExplicitStatus
import paige.navic.domain.model.DomainSong
import paige.navic.domain.model.settings.ExplicitContentPlayback
import paige.navic.playback.PlayerRepository
import paige.navic.preferences.PreferenceManager

@Immutable
data class SongRowState(
	val isDownloaded: Boolean,
	val isDownloadUnavailable: Boolean,
	val isCurrentTrack: Boolean,
	val isExplicit: Boolean,
	val downloadProgress: Float?,
	val isPlaying: Boolean
)

@Composable
fun rememberSongRowState(
	song: DomainSong,
	download: DownloadEntity?
): SongRowState {
	val preferenceManager = koinInject<PreferenceManager>()
	val player = koinInject<PlayerRepository>()
	val playerState by player.uiState.collectAsStateWithLifecycle()
	val downloadManager = koinInject<DownloadManager>()
	val unavailableSongs by downloadManager.unavailableSongs.collectAsStateWithLifecycle()
	val progressBySong by downloadManager.progressBySong.collectAsStateWithLifecycle()

	val isDownloaded = download?.status == DownloadStatus.DOWNLOADED

	return SongRowState(
		isDownloaded = isDownloaded,
		isDownloadUnavailable = isDownloaded && song.id in unavailableSongs,
		isCurrentTrack = playerState.currentSong?.id == song.id,
		isExplicit = song.explicitStatus == DomainExplicitStatus.Explicit &&
			preferenceManager.explicitContentPlayback != ExplicitContentPlayback.Allowed,
		downloadProgress = progressBySong[song.id]?.percent,
		isPlaying = !playerState.isPaused
	)
}
