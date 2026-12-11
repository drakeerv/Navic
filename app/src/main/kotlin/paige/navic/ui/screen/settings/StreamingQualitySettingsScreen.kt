/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.ui.screen.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.koinInject
import paige.navic.R
import paige.navic.core.ui.component.toolbar.NestedTopBar
import paige.navic.domain.manager.session.SessionManager
import paige.navic.domain.manager.session.connectivity.ReachabilityFlow
import paige.navic.domain.manager.session.supportsFeature
import paige.navic.domain.server.ServerFeature
import paige.navic.icons.Icons
import paige.navic.icons.outlined.Info
import paige.navic.playback.exoplayer.impl.cache.StreamCacheManager
import paige.navic.preferences.PreferenceManager
import paige.navic.ui.screen.settings.component.CustomQualityOptions
import paige.navic.ui.screen.settings.component.QualityInfoNote
import paige.navic.ui.screen.settings.component.SettingsGroup
import paige.navic.ui.screen.settings.component.SettingsGroupDefaults
import paige.navic.ui.screen.settings.component.SettingsToggleItem
import paige.navic.ui.screen.settings.component.StreamingQualityRadioButtons

@Composable
fun StreamingQualitySettingsScreen() {
	val preferenceManager = koinInject<PreferenceManager>()
	val sessionManager = koinInject<SessionManager>()
	val streamCacheManager = koinInject<StreamCacheManager>()
	val reachability = koinInject<ReachabilityFlow>()
	val isReachable by reachability.isReachable.collectAsStateWithLifecycle()
	val isMetered by reachability.isMetered.collectAsStateWithLifecycle()
	val supportsTranscodeOffset = remember {
		sessionManager.supportsFeature(ServerFeature.TRANSCODE_OFFSET)
	}
	val supportsTranscodeDecision = remember {
		sessionManager.supportsFeature(ServerFeature.TRANSCODE_DECISION)
	}

	Scaffold(
		topBar = { NestedTopBar({ Text(stringResource(R.string.title_streaming_quality)) }) }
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
				AnimatedVisibility(visible = !supportsTranscodeOffset) {
					Row(
						modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
						horizontalArrangement = Arrangement.spacedBy(16.dp)
					) {
						Icon(
							imageVector = Icons.Outlined.Info,
							contentDescription = null,
							tint = MaterialTheme.colorScheme.onSurfaceVariant
						)
						Text(
							text = stringResource(R.string.info_transcode_streaming_unsupported),
							color = MaterialTheme.colorScheme.onSurfaceVariant,
							style = MaterialTheme.typography.bodyMedium
						)
					}
				}

				AnimatedVisibility(visible = !preferenceManager.isAdvancedTranscodingActive) {
					SettingsGroup(
						modifier = Modifier
							.selectableGroup()
							.padding(bottom = SettingsGroupDefaults.GapBetweenGroups),
						title = {
							Text(buildString {
								append(stringResource(R.string.title_wifi))
								if (isReachable && !isMetered) {
									append(' ' + stringResource(R.string.info_in_use))
								}
							})
						}
					) {
						StreamingQualityRadioButtons(
							value = preferenceManager.streamingQualityWifi,
							enabled = supportsTranscodeOffset,
							supportsAutomatic = supportsTranscodeDecision,
							onChangeValue = {
								preferenceManager.streamingQualityWifi = it
								streamCacheManager.clear()
							}
						)
					}
				}

				AnimatedVisibility(visible = !preferenceManager.isAdvancedTranscodingActive) {
					SettingsGroup(
						modifier = Modifier
							.selectableGroup()
							.padding(bottom = SettingsGroupDefaults.GapBetweenGroups),
						title = {
							Text(buildString {
								append(stringResource(R.string.title_cellular))
								if (isReachable && isMetered) {
									append(' ' + stringResource(R.string.info_in_use))
								}
							})
						}
					) {
						StreamingQualityRadioButtons(
							value = preferenceManager.streamingQualityCellular,
							enabled = supportsTranscodeOffset,
							supportsAutomatic = supportsTranscodeDecision,
							onChangeValue = {
								preferenceManager.streamingQualityCellular = it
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
						checked = preferenceManager.isAdvancedTranscodingActive,
						enabled = supportsTranscodeOffset,
						onCheckedChange = {
							preferenceManager.isAdvancedTranscodingActive = it
							streamCacheManager.clear()
						},
						content = { Text(stringResource(R.string.option_stream_custom_quality)) }
					)
				}

				AnimatedVisibility(visible = preferenceManager.isAdvancedTranscodingActive) {
					CustomQualityOptions(
						formatLabel = stringResource(R.string.option_stream_format),
						enabled = supportsTranscodeOffset,
						formatSupportingText = stringResource(R.string.info_transcoding_defaults),
						wifiMaxBitrate = preferenceManager.customWifiMaxBitrate,
						onWifiMaxBitrateChanged = {
							preferenceManager.customWifiMaxBitrate = it
							streamCacheManager.clear()
						},
						wifiFormat = preferenceManager.customWifiFormat,
						onWifiFormatChanged = {
							preferenceManager.customWifiFormat = it
							streamCacheManager.clear()
						},
						cellularMaxBitrate = preferenceManager.customCellularMaxBitrate,
						onCellularMaxBitrateChanged = {
							preferenceManager.customCellularMaxBitrate = it
							streamCacheManager.clear()
						},
						cellularFormat = preferenceManager.customCellularFormat,
						onCellularFormatChanged = {
							preferenceManager.customCellularFormat = it
							streamCacheManager.clear()
						}
					)
				}

				QualityInfoNote(stringResource(R.string.info_streaming_quality))
			}
		}
	}
}
