/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.ui.screen.settings.dialog

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import paige.navic.R
import paige.navic.core.ui.component.dialog.AlertDialog
import paige.navic.core.ui.util.draggableItems
import paige.navic.core.ui.util.rememberDraggableListState
import paige.navic.domain.model.settings.CoverArtHost
import paige.navic.icons.Icons
import paige.navic.icons.outlined.Edit
import paige.navic.preferences.PreferenceManager
import paige.navic.ui.screen.settings.component.DraggableProviderRow
import paige.navic.ui.screen.settings.component.ProviderListSheet
import paige.navic.ui.screen.settings.viewmodel.CoverArtProvidersViewModel

@Composable
fun CoverArtProvidersSheet(
	presented: Boolean,
	onDismissRequest: () -> Unit
) {
	if (!presented) return

	val viewModel = koinViewModel<CoverArtProvidersViewModel>()
	val preferenceManager = koinInject<PreferenceManager>()
	val config by viewModel.state.collectAsStateWithLifecycle()
	val haptic = LocalHapticFeedback.current
	var keyDialogHost by remember { mutableStateOf<CoverArtHost?>(null) }

	val draggableState = rememberDraggableListState { from, to ->
		viewModel.move(from, to)
		haptic.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
	}

	ProviderListSheet(
		title = stringResource(R.string.title_cover_art_providers),
		subtitle = stringResource(R.string.subtitle_cover_art_providers),
		onDismissRequest = onDismissRequest,
		sheetGesturesEnabled = draggableState.draggingItemIndex == null
	) {
		LazyColumn(
			modifier = Modifier
				.fillMaxWidth()
				.wrapContentHeight(),
			state = draggableState.listState,
			verticalArrangement = Arrangement.spacedBy(8.dp)
		) {
			draggableItems(
				state = draggableState,
				items = config.providers,
				key = { it.host }
			) { provider, isDragging ->
				DraggableProviderRow(
					key = provider.host,
					enabled = provider.enabled,
					state = draggableState,
					isDragging = isDragging,
					onToggleEnabled = { viewModel.toggleEnabled(provider.host) },
					content = {
						Column(modifier = Modifier.weight(1f)) {
							Text(provider.host.displayName)
							if (
								provider.host.needsApiKey &&
								preferenceManager.discordCoverArtApiKeyProviders[provider.host.name] == null
							) {
								Text(
									text = stringResource(R.string.subtitle_cover_art_key_required),
									style = MaterialTheme.typography.bodySmall,
									color = MaterialTheme.colorScheme.error
								)
							}
						}
					},
					trailingContent = {
						if (provider.host.needsApiKey) {
							IconButton(onClick = { keyDialogHost = provider.host }) {
								Icon(
									imageVector = Icons.Outlined.Edit,
									contentDescription = stringResource(R.string.action_edit)
								)
							}
						}
					}
				)
			}
		}
	}

	if (keyDialogHost != null) {
		keyDialogHost?.let {
			KeyDialog(
				title = stringResource(R.string.action_edit_api_key, it.displayName),
				value = preferenceManager.discordCoverArtApiKeyProviders[it.name] ?: "",
				onDismiss = { keyDialogHost = null },
				onConfirm = { value ->
					if (value.isBlank()) return@KeyDialog

					val setting = preferenceManager.discordCoverArtApiKeyProviders.toMutableMap()
					setting[it.name] = value
					preferenceManager.discordCoverArtApiKeyProviders = setting
				}
			)
		}
	}
}

@Composable
private fun KeyDialog(
	title: String,
	value: String,
	onDismiss: () -> Unit,
	onConfirm: (String) -> Unit
) {
	var text by remember(value) { mutableStateOf(value) }

	AlertDialog(
		onDismissRequest = onDismiss,
		title = { Text(title) },
		text = {
			OutlinedTextField(
				value = text,
				onValueChange = { text = it },
				modifier = Modifier.fillMaxWidth(),
				singleLine = true
			)
		},
		dismissButton = {
			TextButton(onClick = onDismiss) {
				Text(stringResource(R.string.action_cancel))
			}
		},
		confirmButton = {
			Button(
				onClick = {
					onConfirm(text.trim())
					onDismiss()
				}
			) {
				Text(stringResource(R.string.action_ok))
			}
		}
	)
}
