/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.ui.screen.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.koin.compose.koinInject
import paige.navic.R
import paige.navic.core.ui.component.toolbar.NestedTopBar
import paige.navic.playback.exoplayer.impl.cache.StreamCacheManager
import paige.navic.preferences.PreferenceManager
import paige.navic.ui.screen.settings.component.CustomQualityOptions
import paige.navic.ui.screen.settings.component.QualityInfoNote
import paige.navic.ui.screen.settings.component.SettingsGroup
import paige.navic.ui.screen.settings.component.SettingsGroupDefaults
import paige.navic.ui.screen.settings.component.SettingsToggleItem
import paige.navic.ui.screen.settings.component.StreamingQualityRadioButtons

@Composable
fun DownloadQualitySettingsScreen() {
	val preferenceManager = koinInject<PreferenceManager>()
	val streamCacheManager = koinInject<StreamCacheManager>()

	Scaffold(
		topBar = { NestedTopBar({ Text(stringResource(R.string.title_download_quality)) }) }
	) { innerPadding ->
		CompositionLocalProvider(
			LocalMinimumInteractiveComponentSize provides 0.dp
		) {
			Column(
				modifier = Modifier
					.padding(innerPadding)
					.verticalScroll(rememberScrollState())
					.padding(horizontal = 16.dp)
			) {
				AnimatedVisibility(visible = !preferenceManager.isAdvancedDownloadTranscodingActive) {
					SettingsGroup(
						modifier = Modifier
							.selectableGroup()
							.padding(bottom = SettingsGroupDefaults.GapBetweenGroups),
					) {
						StreamingQualityRadioButtons(
							value = preferenceManager.downloadQuality,
							onChangeValue = {
								preferenceManager.downloadQuality = it
								streamCacheManager.clear()
							}
						)
					}
				}

				SettingsGroup(
					modifier = Modifier.padding(bottom = SettingsGroupDefaults.GapBetweenGroups),
					title = { Text(stringResource(R.string.title_advanced)) }
				) {
					SettingsToggleItem(
						checked = preferenceManager.isAdvancedDownloadTranscodingActive,
						onCheckedChange = {
							preferenceManager.isAdvancedDownloadTranscodingActive = it
							streamCacheManager.clear()
						},
						content = { Text(stringResource(R.string.option_download_custom_quality)) }
					)
				}

				AnimatedVisibility(visible = preferenceManager.isAdvancedDownloadTranscodingActive) {
					CustomQualityOptions(
						maxBitrate = preferenceManager.customDownloadMaxBitrate,
						format = preferenceManager.customDownloadFormat,
						formatLabel = stringResource(R.string.option_download_format),
						onMaxBitrateChanged = {
							preferenceManager.customDownloadMaxBitrate = it
							streamCacheManager.clear()
						},
						onFormatChanged = {
							preferenceManager.customDownloadFormat = it
							streamCacheManager.clear()
						}
					)
				}

				QualityInfoNote(stringResource(R.string.info_download_quality))
			}
		}
	}
}
