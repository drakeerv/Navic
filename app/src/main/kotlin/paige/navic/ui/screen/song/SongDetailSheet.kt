/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.ui.screen.song

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import paige.navic.R
import paige.navic.R.string.info_unknown
import paige.navic.core.ui.component.SegmentedListItem
import paige.navic.core.ui.component.SegmentedListItemDefaults
import paige.navic.designsystem.theme.NavicTheme
import paige.navic.ui.component.sheet.ActionSheet
import paige.navic.ui.screen.song.viewmodel.SongDetailViewModel
import paige.navic.ui.util.rememberColorSchemeFromCoverArt

@Composable
fun SongDetailSheet(
	songId: String,
	coverArtId: String? = null,
	onDismissRequest: () -> Unit
) {
	val clipboard = LocalClipboard.current
	val clipboardScope = rememberCoroutineScope()

	val viewModel = koinViewModel<SongDetailViewModel>(
		key = songId,
		parameters = { parametersOf(songId) }
	)

	val songState by viewModel.songState.collectAsStateWithLifecycle()
	val info by viewModel.info.collectAsStateWithLifecycle()

	// fall back to the cover art id from the server response
	val colorScheme = rememberColorSchemeFromCoverArt(
		coverArtId ?: songState.data?.coverArtId
	)

	NavicTheme(colorScheme) {
		ActionSheet(
			onDismissRequest = onDismissRequest,
			sheetTitle = stringResource(R.string.title_track_info)
		) {
			Column(
				modifier = Modifier
					.verticalScroll(rememberScrollState())
					.padding(horizontal = 4.dp)
					.padding(top = 16.dp),
				verticalArrangement = Arrangement.spacedBy(12.dp)
			) {
				Text(
					modifier = Modifier.padding(horizontal = 8.dp),
					text = stringResource(R.string.title_track_info),
					style = MaterialTheme.typography.titleLarge,
					fontWeight = FontWeight.SemiBold,
					color = MaterialTheme.colorScheme.onSurface,
				)

				Column(
					modifier = Modifier.fillMaxWidth(),
					verticalArrangement = Arrangement.spacedBy(SegmentedListItemDefaults.segmentedGap())
				) {
					info.forEachIndexed { index, [key, value] ->
						SegmentedListItem(
							shapes = SegmentedListItemDefaults.segmentedShapes(
								index = index,
								count = info.count()
							),
							contentPadding = PaddingValues(14.dp),
							overlineContent = {
								Text(
									text = stringResource(key),
									style = MaterialTheme.typography.labelMedium,
									color = MaterialTheme.colorScheme.primary
								)
							},
							content = {
								Text(
									text = value ?: stringResource(info_unknown),
									style = MaterialTheme.typography.bodyLarge
								)
							},
							onClick = {
								if (value == null) return@SegmentedListItem
								clipboardScope.launch {
									clipboard.setClipEntry(ClipEntry.withText(value))
								}
							}
						)
					}
				}
			}
		}
	}
}
