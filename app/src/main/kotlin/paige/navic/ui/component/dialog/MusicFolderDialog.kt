/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.ui.component.dialog

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.koin.compose.koinInject
import paige.navic.R
import paige.navic.core.ui.component.dialog.AlertDialog
import paige.navic.domain.manager.session.SessionManager
import paige.navic.domain.manager.session.SyncManager
import paige.navic.domain.model.DomainMusicFolder
import paige.navic.domain.model.state.UiState
import paige.navic.preferences.AccountSettings
import paige.navic.ui.component.common.ErrorBox

@Composable
fun MusicFolderDialog(
	presented: Boolean,
	onDismissRequest: () -> Unit,
	initialFolders: List<DomainMusicFolder>? = null
) {
	if (!presented) return

	val sessionManager = koinInject<SessionManager>()
	val accountSettings = koinInject<AccountSettings>()
	val syncManager = koinInject<SyncManager>()

	var state by remember {
		mutableStateOf<UiState<List<DomainMusicFolder>>>(
			if (initialFolders != null) UiState.Success(initialFolders) else UiState.Loading()
		)
	}
	var reloadKey by remember { mutableIntStateOf(0) }

	LaunchedEffect(reloadKey) {
		if (reloadKey == 0 && initialFolders != null) {
			state = UiState.Success(initialFolders)
			return@LaunchedEffect
		}
		state = UiState.Loading()
		state = try {
			val loaded = withContext(Dispatchers.IO) {
				sessionManager.musicFolders?.getMusicFolders().orEmpty()
			}
			UiState.Success(loaded)
		} catch (e: Exception) {
			UiState.Error(e)
		}
	}

	val selectedId = accountSettings.activeMusicFolderId()
	val listItemColors = ListItemDefaults.colors(
		containerColor = AlertDialogDefaults.containerColor,
		contentColor = AlertDialogDefaults.titleContentColor,
		selectedContainerColor = AlertDialogDefaults.containerColor,
		selectedContentColor = AlertDialogDefaults.titleContentColor
	)
	val listItemContentPadding = PaddingValues(
		horizontal = 4.dp,
		vertical = 10.dp
	)

	val selectFolder: (DomainMusicFolder?) -> Unit = { folder ->
		val newId = folder?.id
		if (newId != selectedId) {
			accountSettings.setMusicFolder(newId, folder?.name)
			syncManager.triggerManualSync()
		}
		onDismissRequest()
	}

	AlertDialog(
		onDismissRequest = onDismissRequest,
		title = { Text(stringResource(R.string.title_music_folder)) },
		text = {
			when (val current = state) {
				is UiState.Loading -> {
					Box(
						modifier = Modifier
							.fillMaxWidth()
							.padding(vertical = 24.dp),
						contentAlignment = Alignment.Center
					) {
						CircularProgressIndicator()
					}
				}

				is UiState.Error -> {
					Column(
						modifier = Modifier
							.fillMaxWidth()
							.verticalScroll(rememberScrollState()),
						verticalArrangement = Arrangement.spacedBy(8.dp)
					) {
						if (selectedId != null) {
							ListItem(
								selected = false,
								onClick = { selectFolder(null) },
								content = { Text(stringResource(R.string.option_all_music_folders)) },
								colors = listItemColors,
								contentPadding = listItemContentPadding,
								trailingContent = {
									RadioButton(
										selected = false,
										onClick = null
									)
								}
							)
						}
						ErrorBox(
							error = current,
							padding = PaddingValues(0.dp),
							bottomPadding = 0.dp,
							onRetry = { reloadKey++ }
						)
					}
				}

				is UiState.Success -> {
					Column(
						modifier = Modifier
							.fillMaxWidth()
							.verticalScroll(rememberScrollState())
							.selectableGroup()
					) {
						ListItem(
							selected = selectedId == null,
							onClick = { selectFolder(null) },
							content = { Text(stringResource(R.string.option_all_music_folders)) },
							colors = listItemColors,
							contentPadding = listItemContentPadding,
							trailingContent = {
								RadioButton(
									selected = selectedId == null,
									onClick = null
								)
							}
						)
						current.data.forEach { folder ->
							val selected = selectedId == folder.id
							ListItem(
								selected = selected,
								onClick = { selectFolder(folder) },
								content = { Text(folder.name) },
								colors = listItemColors,
								contentPadding = listItemContentPadding,
								trailingContent = {
									RadioButton(
										selected = selected,
										onClick = null
									)
								}
							)
						}
					}
				}
			}
		},
		confirmButton = {
			Button(onClick = onDismissRequest) {
				Text(stringResource(R.string.action_ok))
			}
		}
	)
}
