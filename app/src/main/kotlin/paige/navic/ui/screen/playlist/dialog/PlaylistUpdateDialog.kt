/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.ui.screen.playlist.dialog

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.collections.immutable.ImmutableList
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import paige.navic.R
import paige.navic.domain.model.DomainPlaylist
import paige.navic.domain.model.state.UiState
import paige.navic.icons.Icons
import paige.navic.icons.outlined.Add
import paige.navic.icons.outlined.Close
import paige.navic.preferences.PreferenceManager
import paige.navic.ui.component.common.CoverArt
import paige.navic.ui.component.common.ErrorBox
import paige.navic.ui.component.sheet.ActionSheet
import paige.navic.ui.screen.playlist.sheet.PlaylistEditSheet
import paige.navic.ui.screen.playlist.viewmodel.PlaylistUpdateDialogViewModel

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PlaylistUpdateDialog(
	songIds: ImmutableList<String>,
	playlistToExclude: String? = null,
	onDismissRequest: () -> Unit
) {
	val viewModel = koinViewModel<PlaylistUpdateDialogViewModel>(
		key = songIds.joinToString() + playlistToExclude,
		parameters = { parametersOf(songIds, playlistToExclude) }
	)
	val state by viewModel.uiState.collectAsStateWithLifecycle()
	val data = state.data ?: return

	var createDialogShown by rememberSaveable { mutableStateOf(false) }
	val query = rememberTextFieldState()

	LaunchedEffect(Unit) {
		viewModel.events.collect { event ->
			when (event) {
				PlaylistUpdateDialogViewModel.Event.Dismiss -> {
					onDismissRequest()
				}
			}
		}
	}

	val playlists = if (query.text.isBlank()) {
		data.playlists
	} else {
		data.playlists.filter { it.name?.contains(query.text, ignoreCase = true) == true }
	}

	ActionSheet(onDismissRequest = onDismissRequest) {
		Column(
			modifier = Modifier
				.fillMaxSize()
				.imePadding()
		) {
			Row(
				modifier = Modifier
					.fillMaxWidth()
					.padding(horizontal = 18.dp),
				verticalAlignment = Alignment.CenterVertically
			) {
				IconButton(onClick = onDismissRequest) {
					Icon(
						Icons.Outlined.Close,
						contentDescription = stringResource(R.string.action_cancel)
					)
				}
				Text(
					text = stringResource(R.string.action_add_to_playlist),
					style = MaterialTheme.typography.headlineSmall,
					modifier = Modifier.padding(start = 4.dp)
				)
			}

			TextField(
				state = query,
				modifier = Modifier
					.fillMaxWidth()
					.padding(horizontal = 16.dp, vertical = 8.dp),
				placeholder = { Text(stringResource(R.string.info_search_playlists)) },
				lineLimits = TextFieldLineLimits.SingleLine,
				shape = MaterialTheme.shapes.large,
				colors = TextFieldDefaults.colors(
					focusedIndicatorColor = Color.Transparent,
					unfocusedIndicatorColor = Color.Transparent
				)
			)

			when (val state = state) {
				is UiState.Loading -> Box(
					modifier = Modifier
						.fillMaxWidth()
						.weight(1f),
					contentAlignment = Alignment.Center
				) {
					ContainedLoadingIndicator(Modifier.size(48.dp))
				}

				is UiState.Error -> Box(
					modifier = Modifier
						.fillMaxWidth()
						.weight(1f),
					contentAlignment = Alignment.Center
				) {
					ErrorBox(state)
				}

				is UiState.Success -> LazyColumn(
					modifier = Modifier
						.fillMaxWidth()
						.weight(1f)
				) {
					item(key = "new") {
						NewPlaylistRow { createDialogShown = true }
					}

					if (playlists.isEmpty()) {
						item(key = "empty") {
							Text(
								text = stringResource(
									when {
										query.text.isNotBlank() -> R.string.info_no_search_results
										playlistToExclude != null -> R.string.info_no_other_playlists
										else -> R.string.info_no_playlists
									}
								),
								modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp)
							)
						}
					} else {
						val recent = playlists.take(3)
						item(key = "header_recent") {
							SectionHeader(stringResource(R.string.title_recent))
						}
						items(recent, key = { "recent_${it.id}" }) { playlist ->
							PlaylistRow(playlist) { viewModel.addToPlaylist(playlist) }
						}
						item(key = "header_all") {
							SectionHeader(stringResource(R.string.title_all_playlists))
						}
						items(playlists, key = { "all_${it.id}" }) { playlist ->
							PlaylistRow(playlist) { viewModel.addToPlaylist(playlist) }
						}
					}
				}
			}
		}
	}

	if (createDialogShown) {
		PlaylistEditSheet(
			playlistId = null,
			songIds = songIds,
			onDismissRequest = { createDialogShown = false },
			onSaved = { viewModel.refreshResults() }
		)
	}
}

@Composable
private fun NewPlaylistRow(onClick: () -> Unit) {
	ListItem(
		onClick = onClick,
		colors = ListItemDefaults.colors(containerColor = Color.Transparent),
		leadingContent = {
			Box(
				modifier = Modifier
					.size(50.dp)
					.clip(MaterialTheme.shapes.large)
					.background(MaterialTheme.colorScheme.surfaceContainerHighest),
				contentAlignment = Alignment.Center
			) {
				Icon(Icons.Outlined.Add, contentDescription = null)
			}
		},
		content = { Text(stringResource(R.string.title_create_playlist)) }
	)
}

@Composable
private fun PlaylistRow(
	playlist: DomainPlaylist,
	onClick: () -> Unit
) {
	val preferenceManager = koinInject<PreferenceManager>()

	ListItem(
		onClick = onClick,
		colors = ListItemDefaults.colors(containerColor = Color.Transparent),
		leadingContent = {
			CoverArt(
				coverArtId = playlist.coverArtId,
				coverVersion = playlist.modifiedAt.toEpochMilliseconds().toString(),
				modifier = Modifier.size(50.dp),
				shape = preferenceManager.coverArtShape.decreasedShape
			)
		},
		content = { Text(playlist.name.orEmpty()) }
	)
}

@Composable
private fun SectionHeader(text: String) {
	Text(
		text = text,
		style = MaterialTheme.typography.titleMedium,
		fontWeight = FontWeight.Bold,
		modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 6.dp)
	)
}
