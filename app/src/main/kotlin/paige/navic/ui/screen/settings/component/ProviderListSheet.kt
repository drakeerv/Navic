/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.ui.screen.settings.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import paige.navic.ui.component.sheet.ModalBottomSheet
import paige.navic.ui.component.sheet.SheetDragHandle
import paige.navic.ui.theme.ThemeConstants

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProviderListSheet(
	title: String,
	subtitle: String,
	onDismissRequest: () -> Unit,
	modifier: Modifier = Modifier,
	dragHandle: @Composable (() -> Unit)? = { SheetDragHandle() },
	sheetGesturesEnabled: Boolean = true,
	contentWindowInsets: @Composable () -> WindowInsets = { BottomSheetDefaults.modalWindowInsets },
	contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp),
	verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(8.dp),
	headerSpacing: Dp = 8.dp,
	trailingSpacer: Boolean = true,
	content: @Composable ColumnScope.() -> Unit
) {
	ModalBottomSheet(
		onDismissRequest = onDismissRequest,
		modifier = modifier,
		sheetTitle = title,
		dragHandle = dragHandle,
		sheetGesturesEnabled = sheetGesturesEnabled,
		contentWindowInsets = contentWindowInsets
	) {
		Column(
			modifier = Modifier
				.padding(contentPadding)
				.padding(top = ThemeConstants.TopSpacer),
			verticalArrangement = verticalArrangement
		) {
			Text(
				text = title,
				style = MaterialTheme.typography.titleLarge
			)
			Text(
				text = subtitle,
				style = MaterialTheme.typography.bodyMedium,
				color = MaterialTheme.colorScheme.onSurfaceVariant
			)
			Spacer(Modifier.height(headerSpacing))
			content()
			if (trailingSpacer) Spacer(Modifier.height(8.dp))
		}
	}
}
