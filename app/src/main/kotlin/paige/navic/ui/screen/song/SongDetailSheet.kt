/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.ui.screen.song

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import paige.navic.R
import paige.navic.ui.component.sheet.ActionSheet
import paige.navic.ui.screen.song.component.SongDetailScreenInfoList
import paige.navic.ui.screen.song.viewmodel.SongDetailViewModel

@Composable
fun SongDetailSheet(
	songId: String,
	onDismissRequest: () -> Unit
) {
	val viewModel = koinViewModel<SongDetailViewModel>(
		key = songId,
		parameters = { parametersOf(songId) }
	)

	val info by viewModel.info.collectAsStateWithLifecycle()

	ActionSheet(
		onDismissRequest = onDismissRequest,
		sheetTitle = stringResource(R.string.title_track_info)
	) {
		Column(
			modifier = Modifier
				.verticalScroll(rememberScrollState())
				.padding(horizontal = 16.dp, vertical = 16.dp)
		) {
			Text(
				text = stringResource(R.string.title_track_info),
				style = MaterialTheme.typography.titleLarge,
				fontWeight = FontWeight.SemiBold,
				color = MaterialTheme.colorScheme.onSurface,
				modifier = Modifier.padding(vertical = 8.dp)
			)

			SongDetailScreenInfoList(info)
		}
	}
}
