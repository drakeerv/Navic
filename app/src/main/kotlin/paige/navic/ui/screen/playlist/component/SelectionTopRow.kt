/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.ui.screen.playlist.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import paige.navic.R
import paige.navic.icons.Icons
import paige.navic.icons.outlined.Close

@Composable
fun SelectionTopRow(
	modifier: Modifier = Modifier,
	icon: @Composable (() -> Unit),
	count: Int,
	onSelection: () -> Unit,
	onDismiss: () -> Unit
) {
	Row(
		modifier = modifier,
		verticalAlignment = Alignment.CenterVertically
	) {
		Row(
			modifier = Modifier.weight(1f),
			horizontalArrangement = Arrangement.spacedBy(6.dp),
			verticalAlignment = Alignment.CenterVertically
		) {
			IconButton(
				modifier = Modifier,
				onClick = { onDismiss() }
			) {
				Icon(
					imageVector = Icons.Outlined.Close,
					contentDescription = stringResource(R.string.action_clear_selection)
				)
			}
			Text(
				text = pluralStringResource(
					R.plurals.count_songs,
					count,
					count.toString()
				),
				style = MaterialTheme.typography.titleMedium,
				maxLines = 1
			)
		}
		FilledTonalIconButton(
			onClick = {
				onSelection()
			}
		) {
			icon()
		}
	}
}
