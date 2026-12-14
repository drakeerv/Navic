/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.ui.component.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import paige.navic.R
import paige.navic.core.ui.component.toolbar.TopBarButton
import paige.navic.icons.Icons
import paige.navic.icons.outlined.Sort

@Composable
fun SortMenuButton(
	nested: Boolean,
	active: Boolean = false,
	content: @Composable (onDismissRequest: () -> Unit) -> Unit
) {
	var expanded by remember { mutableStateOf(false) }
	val onOpen = { expanded = true }

	val icon: @Composable () -> Unit = {
		Box {
			Icon(
				Icons.Outlined.Sort,
				contentDescription = if (active) {
					stringResource(R.string.info_filters_active)
				} else {
					null
				}
			)
			if (active) {
				Box(
					modifier = Modifier
						.align(Alignment.TopEnd)
						.padding(top = 3.dp, end = 3.dp)
						.size(6.dp)
						.clip(CircleShape)
						.background(MaterialTheme.colorScheme.primary)
				)
			}
		}
	}

	if (nested) {
		TopBarButton(onClick = onOpen) { icon() }
	} else {
		IconButton(onClick = onOpen) { icon() }
	}

	if (expanded) {
		content { expanded = false }
	}
}
