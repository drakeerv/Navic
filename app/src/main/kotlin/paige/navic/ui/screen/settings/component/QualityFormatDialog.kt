/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.ui.screen.settings.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import paige.navic.R
import paige.navic.core.ui.component.dialog.AlertDialog

@Composable
fun QualityFormatDialog(
	format: String,
	onFormatChanged: (String) -> Unit,
	onDismissRequest: () -> Unit
) {
	val autoString = stringResource(R.string.option_stream_format_auto)
	val customString = stringResource(R.string.option_stream_format_custom)
	val presets = remember {
		listOf(
			autoString to "",
			"MP3" to "mp3",
			"AAC" to "aac",
			"OPUS" to "opus",
			"OGG Vorbis" to "ogg",
			"FLAC" to "flac",
			customString to ""
		)
	}
	var customFormat by rememberSaveable { mutableStateOf(!presets.any { [_, f] -> format == f }) }
	var newFormat by rememberSaveable { mutableStateOf(format) }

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

	AlertDialog(
		onDismissRequest = onDismissRequest,
		title = { Text(stringResource(R.string.title_format_dialog)) },
		text = {
			Column(
				modifier = Modifier
					.fillMaxWidth()
					.verticalScroll(rememberScrollState())
					.selectableGroup()
			) {
				presets.forEach { [label, format] ->
					val isCustom = label == customString
					val selected = (customFormat && isCustom) ||
						(!customFormat && newFormat == format && !isCustom)
					ListItem(
						selected = selected,
						onClick = {
							customFormat = isCustom
							newFormat = format
						},
						content = { Text(label) },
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
				AnimatedVisibility(customFormat) {
					OutlinedTextField(
						value = newFormat,
						onValueChange = { newFormat = it },
						label = { Text(stringResource(R.string.option_stream_format)) }
					)
				}
			}
		},
		dismissButton = {
			TextButton(onClick = onDismissRequest) {
				Text(stringResource(R.string.action_cancel))
			}
		},
		confirmButton = {
			Button(
				onClick = {
					onFormatChanged(newFormat)
					onDismissRequest()
				}
			) {
				Text(stringResource(R.string.action_ok))
			}
		}
	)
}
