/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.ui.screen.nowPlaying

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.koinInject
import paige.navic.R
import paige.navic.core.ui.component.Switch
import paige.navic.designsystem.theme.NavicTheme
import paige.navic.playback.PlayerRepository
import paige.navic.ui.component.sheet.ActionSheet
import paige.navic.ui.theme.ThemeConstants
import kotlin.math.round

@Composable
fun PlaybackSpeedSheet(onDismissRequest: () -> Unit) {
	NavicTheme {
		val player = koinInject<PlayerRepository>()
		val playerState by player.uiState.collectAsStateWithLifecycle()

		val selectedSpeed = playerState.playbackSpeed
		val speedSliderState = rememberSliderState(value = selectedSpeed, trackRange = 0.5f..2.0f)
		val playbackSpeeds = listOf(
			1.0f,
			1.25f,
			1.5f,
			1.75f,
			2.0f
		)

		LaunchedEffect(selectedSpeed) {
			speedSliderState.value = selectedSpeed
		}

		ActionSheet(
			onDismissRequest = onDismissRequest,
			sheetTitle = stringResource(R.string.option_playback_speed)
		) {
			Column(
				modifier = Modifier
					.padding(
						top = ThemeConstants.TopSpacer,
						bottom = 16.dp
					),
				verticalArrangement = Arrangement.spacedBy(8.dp)
			) {
				Text(
					text = stringResource(R.string.option_playback_speed),
					style = MaterialTheme.typography.titleLarge,
					modifier = Modifier.padding(horizontal = 16.dp)
				)

				Row(
					modifier = Modifier
						.fillMaxWidth()
						.padding(horizontal = 16.dp),
					verticalAlignment = Alignment.CenterVertically
				) {
					Slider(
						state = speedSliderState,
						onValueChange = { newValue ->
							val snappedValue = round(newValue * 100) / 100f
							speedSliderState.value = snappedValue
							player.setPlaybackSpeed(snappedValue)
						},
						modifier = Modifier.weight(1f),
						colors = SliderDefaults.colors(
							thumbColor = MaterialTheme.colorScheme.primary,
							activeTrackColor = MaterialTheme.colorScheme.primary,
							inactiveTrackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.24f)
						)
					)
					Text(
						text = "${selectedSpeed}x",
						style = MaterialTheme.typography.titleMedium,
						color = MaterialTheme.colorScheme.primary,
						modifier = Modifier.padding(start = 12.dp)
					)
				}

				Row(
					modifier = Modifier
						.fillMaxWidth()
						.padding(horizontal = 16.dp),
					verticalAlignment = Alignment.CenterVertically,
					horizontalArrangement = Arrangement.spacedBy(4.dp)
				) {
					playbackSpeeds.forEach { speed ->
						SurfaceButton(
							modifier = Modifier.weight(1f),
							onClick = { player.setPlaybackSpeed(speed) },
							text = "$speed",
							isSelected = speed == selectedSpeed
						)
					}
				}

				val interactionSource = remember { MutableInteractionSource() }
				ListItem(
					onClick = { player.setPreservePitch(!playerState.preservePitch) },
					interactionSource = interactionSource,
					content = { Text(stringResource(R.string.option_preserve_pitch)) },
					colors = ListItemDefaults.colors(containerColor = Color.Transparent),
					trailingContent = {
						Switch(
							checked = playerState.preservePitch,
							onCheckedChange = player::setPreservePitch,
							interactionSource = interactionSource
						)
					}
				)
			}
		}
	}
}

@Composable
private fun SurfaceButton(
	modifier: Modifier,
	onClick: () -> Unit,
	text: String,
	isSelected: Boolean = false
) {
	Surface(
		modifier = modifier.padding(4.dp),
		shape = CircleShape,
		onClick = onClick,
		color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
		contentColor = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
	) {
		Column(
			modifier = Modifier.padding(8.dp),
			horizontalAlignment = Alignment.CenterHorizontally,
			verticalArrangement = Arrangement.Center
		) {
			Text(text)
		}
	}
}
