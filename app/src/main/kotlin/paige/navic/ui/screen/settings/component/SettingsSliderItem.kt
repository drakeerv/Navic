/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.ui.screen.settings.component

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import paige.navic.R
import paige.navic.core.ui.component.SegmentedListButton
import paige.navic.core.ui.component.SegmentedListButtonDefaults
import paige.navic.core.ui.component.SegmentedListItem
import paige.navic.core.ui.component.dialog.FormDialog

@Composable
fun SettingsSliderItem(
	value: Float,
	valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
	onValueChange: (Float) -> Unit,
	onValueChangeFinished: (() -> Unit)? = null,
	steps: Int = 0,
	enabled: Boolean = true,
	shapes: ListItemShapes,
	contentPadding: PaddingValues = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
	trailingContent: @Composable () -> Unit = {},
	content: @Composable () -> Unit
) {
	val sliderState = rememberSliderState(value = value, steps = steps, trackRange = valueRange)
	var valueDialogOpen by rememberSaveable { mutableStateOf(false) }

	LaunchedEffect(value) {
		sliderState.value = value
	}

	SegmentedListItem(
		enabled = enabled,
		shapes = shapes,
		contentPadding = contentPadding,
		content = content,
		onClick = { valueDialogOpen = true },
		supportingContent = {
			Slider(
				state = sliderState,
				onValueChange = {
					sliderState.value = it
					onValueChange(it)
				},
				onValueChangeFinished = onValueChangeFinished
			)
		},
		trailingContent = {
			CompositionLocalProvider(
				LocalTextStyle provides TextStyle(
					fontFamily = FontFamily.Monospace,
					fontWeight = FontWeight(400),
					fontSize = 13.sp
				)
			) {
				trailingContent()
			}
		}
	)

	if (valueDialogOpen) {
		var newValue by rememberSaveable { mutableStateOf(value.toString()) }
		val isError = remember(newValue) {
			val float = newValue.toFloatOrNull()
			return@remember float == null || float !in valueRange
		}
		FormDialog(
			onDismissRequest = { valueDialogOpen = false },
			title = { Text(stringResource(R.string.action_edit)) },
			buttons = {
				SegmentedListButton(
					modifier = Modifier.fillMaxWidth(),
					onClick = {
						onValueChange(newValue.toFloat())
						onValueChangeFinished?.invoke()
						valueDialogOpen = false
					},
					enabled = !isError,
					content = { Text(stringResource(R.string.action_ok)) },
					shapes = SegmentedListButtonDefaults.shapes(index = 0, count = 2),
					colors = SegmentedListButtonDefaults.primaryColors()
				)
				SegmentedListButton(
					modifier = Modifier.fillMaxWidth(),
					onClick = { valueDialogOpen = false },
					enabled = !isError,
					content = { Text(stringResource(R.string.action_cancel)) },
					shapes = SegmentedListButtonDefaults.shapes(index = 1, count = 2)
				)
			}
		) {
			OutlinedTextField(
				value = newValue,
				onValueChange = { newValue = it },
				isError = isError,
				keyboardOptions = KeyboardOptions(
					autoCorrectEnabled = false,
					keyboardType = KeyboardType.Decimal
				)
			)
		}
	}
}
