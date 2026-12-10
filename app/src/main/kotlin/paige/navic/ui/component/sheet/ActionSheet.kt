/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.ui.component.sheet

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.height
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActionSheet(
	onDismissRequest: () -> Unit,
	modifier: Modifier = Modifier,
	sheetTitle: String? = null,
	dragHandle: @Composable (() -> Unit)? = { SheetDragHandle() },
	containerColor: Color = BottomSheetDefaults.ContainerColor,
	expandedOnly: Boolean = true,
	topSpacer: Boolean = true,
	content: @Composable ColumnScope.() -> Unit
) {
	ModalBottomSheet(
		onDismissRequest = onDismissRequest,
		modifier = modifier,
		sheetTitle = sheetTitle,
		dragHandle = dragHandle,
		containerColor = containerColor,
		sheetState = rememberBottomSheetState(
			initialValue = SheetValue.Hidden,
			enabledValues = if (expandedOnly) {
				setOf(SheetValue.Hidden, SheetValue.Expanded)
			} else {
				setOf(SheetValue.Hidden, SheetValue.PartiallyExpanded, SheetValue.Expanded)
			}
		),
		contentWindowInsets = {
			BottomSheetDefaults.modalWindowInsets.add(
				WindowInsets(left = 8.dp, right = 8.dp)
			)
		}
	) {
		if (topSpacer) Spacer(Modifier.height(16.dp))
		content()
	}
}
