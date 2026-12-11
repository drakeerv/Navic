/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.ui.component.common

import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import paige.navic.R
import paige.navic.database.entity.DownloadStatus
import paige.navic.icons.Icons
import paige.navic.icons.outlined.Check
import paige.navic.icons.outlined.DownloadOff
import paige.navic.icons.outlined.SdCardAlert

@Composable
fun DownloadStatusIndicator(
	status: DownloadStatus,
	modifier: Modifier = Modifier,
	progress: Float? = null,
	storageUnavailable: Boolean = false,
	storageUnavailableIcon: ImageVector = Icons.Outlined.SdCardAlert
) {
	when (status) {
		DownloadStatus.DOWNLOADING -> {
			if (progress == null) {
				CircularProgressIndicator(
					modifier = modifier.size(16.dp),
					strokeWidth = 2.dp
				)
			} else {
				CircularProgressIndicator(
					progress = { progress },
					modifier = modifier.size(16.dp),
					strokeWidth = 2.dp
				)
			}
		}

		DownloadStatus.DOWNLOADED -> {
			if (storageUnavailable) {
				Icon(
					imageVector = storageUnavailableIcon,
					contentDescription = stringResource(R.string.info_download_storage_unavailable),
					modifier = modifier.size(16.dp),
					tint = MaterialTheme.colorScheme.error
				)
			} else {
				Icon(
					imageVector = Icons.Outlined.Check,
					contentDescription = stringResource(R.string.info_downloaded),
					modifier = modifier.size(16.dp),
					tint = MaterialTheme.colorScheme.primary
				)
			}
		}

		DownloadStatus.FAILED -> {
			Icon(
				imageVector = Icons.Outlined.DownloadOff,
				contentDescription = stringResource(R.string.info_download_failed),
				modifier = modifier.size(16.dp),
				tint = MaterialTheme.colorScheme.error
			)
		}

		else -> Unit
	}
}
