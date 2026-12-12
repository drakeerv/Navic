/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.ui.component.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import paige.navic.R
import paige.navic.icons.Icons
import paige.navic.icons.outlined.Queue
import paige.navic.icons.outlined.QueuePlayNext

@Composable
fun QueueSwipeBackground(
	dismissDirection: SwipeToDismissBoxValue,
	shape: Shape,
	modifier: Modifier = Modifier
) {
	Box(
		modifier = modifier
			.fillMaxSize()
			.clip(shape)
			.background(
				if (dismissDirection == SwipeToDismissBoxValue.Settled) {
					Color.Transparent
				} else {
					MaterialTheme.colorScheme.primaryContainer
				}
			)
			.padding(horizontal = 20.dp)
	) {
		when (dismissDirection) {
			SwipeToDismissBoxValue.StartToEnd -> Icon(
				imageVector = Icons.Outlined.Queue,
				contentDescription = stringResource(R.string.action_add_to_queue),
				tint = MaterialTheme.colorScheme.onPrimaryContainer,
				modifier = Modifier.align(Alignment.CenterStart)
			)

			SwipeToDismissBoxValue.EndToStart -> Icon(
				imageVector = Icons.Outlined.QueuePlayNext,
				contentDescription = stringResource(R.string.action_play_next),
				tint = MaterialTheme.colorScheme.onPrimaryContainer,
				modifier = Modifier.align(Alignment.CenterEnd)
			)

			else -> Unit
		}
	}
}
