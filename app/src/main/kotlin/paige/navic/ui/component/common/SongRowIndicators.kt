/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.ui.component.common

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import paige.navic.R
import paige.navic.core.ui.component.Waveform
import paige.navic.database.entity.DownloadEntity
import paige.navic.icons.Icons
import paige.navic.icons.filled.Star
import paige.navic.icons.outlined.Lock
import paige.navic.icons.outlined.Offline
import paige.navic.icons.outlined.SdCardAlert

@Composable
fun SongRowIndicators(
	download: DownloadEntity?,
	downloadProgress: Float?,
	isStarred: Boolean,
	isExplicit: Boolean,
	maybeUnavailable: Boolean,
	isDownloadUnavailable: Boolean,
	isCurrentTrack: Boolean,
	isPlaying: Boolean,
	waveformModifier: Modifier = Modifier.padding(end = 12.dp),
	starSpacing: Dp = 8.dp,
	storageUnavailableIcon: ImageVector = Icons.Outlined.SdCardAlert
) {
	if (isStarred) {
		Icon(
			imageVector = Icons.Filled.Star,
			contentDescription = null,
			modifier = Modifier.size(16.dp)
		)
		Spacer(Modifier.width(starSpacing))
	}
	if (isExplicit) {
		Icon(
			imageVector = Icons.Outlined.Lock,
			contentDescription = stringResource(R.string.info_explicit),
			modifier = Modifier.size(20.dp)
		)
		Spacer(Modifier.width(6.dp))
	}
	if (maybeUnavailable) {
		Icon(
			imageVector = Icons.Outlined.Offline,
			contentDescription = stringResource(R.string.info_not_available_offline),
			modifier = Modifier.size(20.dp)
		)
		Spacer(Modifier.width(6.dp))
	}
	if (download != null && !isCurrentTrack) {
		DownloadStatusIndicator(
			status = download.status,
			progress = downloadProgress,
			storageUnavailable = isDownloadUnavailable,
			storageUnavailableIcon = storageUnavailableIcon
		)
		Spacer(Modifier.width(8.dp))
	}
	if (isCurrentTrack) {
		Waveform(
			modifier = waveformModifier,
			isPlaying = isPlaying
		)
	}
}
