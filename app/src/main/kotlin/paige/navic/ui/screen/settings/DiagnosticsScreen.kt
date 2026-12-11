/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.ui.screen.settings

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.res.Configuration
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel
import paige.navic.R
import paige.navic.core.common.util.text.toFileSize
import paige.navic.core.ui.component.SegmentedListItem
import paige.navic.core.ui.component.SegmentedListItemDefaults
import paige.navic.core.ui.component.toolbar.NestedTopBar
import paige.navic.core.ui.component.toolbar.TopBarButton
import paige.navic.icons.Icons
import paige.navic.icons.outlined.Copy
import paige.navic.ui.screen.settings.component.SettingsGroup
import paige.navic.ui.screen.settings.component.SettingsGroupDefaults
import paige.navic.ui.screen.settings.viewmodel.DiagnosticsSettingsViewModel
import java.util.Locale

@SuppressLint("LocalContextConfigurationRead")
@Composable
fun DiagnosticsSettingsScreen() {
	val context = LocalContext.current

	val clipboard = LocalClipboard.current
	val clipboardScope = rememberCoroutineScope()

	val viewModel = koinViewModel<DiagnosticsSettingsViewModel>()

	val reportContext = remember(context) {
		val configuration = Configuration(context.resources.configuration)
		configuration.setLocale(Locale.ENGLISH)
		context.createConfigurationContext(configuration)
	}

	val songCount by viewModel.songCount.collectAsStateWithLifecycle(0)
	val albumCount by viewModel.albumCount.collectAsStateWithLifecycle(0)
	val playlistCount by viewModel.playlistCount.collectAsStateWithLifecycle(0)

	val memoryInfo = remember { viewModel.getMemoryInfo() }
	val usedMemory = remember { viewModel.getUsedVmMemory() }

	val deviceStats = remember {
		buildList {
			add(R.string.info_diagnostics_android_sdk to Build.VERSION.SDK_INT)
			add(R.string.info_diagnostics_device to Build.DEVICE)
			add(R.string.info_diagnostics_model to Build.MODEL)
			add(R.string.info_diagnostics_brand to Build.BRAND)
			if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
				add(R.string.info_diagnostics_soc_model to Build.SOC_MODEL)
			}
			add(R.string.info_diagnostics_total_memory to memoryInfo.totalMem.toFileSize())
			add(R.string.info_diagnostics_used_memory to usedMemory)
			add(R.string.info_diagnostics_user_is_monkey to ActivityManager.isUserAMonkey())
		}
	}
	val libraryStats = remember(songCount, albumCount, playlistCount) {
		buildList {
			add(R.string.info_diagnostics_song_count to songCount)
			add(R.string.info_diagnostics_album_count to albumCount)
			add(R.string.info_diagnostics_playlist_count to playlistCount)
		}
	}

	Scaffold(
		topBar = {
			NestedTopBar(
				title = { Text(stringResource(R.string.title_diagnostics)) },
				actions = {
					TopBarButton(
						onClick = {
							@SuppressLint("LocalContextGetResourceValueCall")
							val string = buildString {
								append(deviceStats.joinToString("\n") { [key, value] ->
									"${reportContext.getString(key)}: $value"
								})
								append("\n")
								append(libraryStats.joinToString("\n") { [key, value] ->
									"${reportContext.getString(key)}: $value"
								})
							}
							clipboardScope.launch {
								clipboard.setClipEntry(ClipEntry.withText(string))
							}
						}
					) {
						Icon(
							imageVector = Icons.Outlined.Copy,
							contentDescription = stringResource(R.string.action_copy)
						)
					}
				}
			)
		}
	) { innerPadding ->
		Column(
			modifier = Modifier
				.padding(innerPadding)
				.verticalScroll(rememberScrollState())
				.padding(horizontal = 16.dp),
			verticalArrangement = Arrangement.spacedBy(SettingsGroupDefaults.GapBetweenGroups)
		) {
			SettingsGroup {
				deviceStats.forEachIndexed { index, [key, value] ->
					SegmentedListItem(
						content = { Text(stringResource(key)) },
						supportingContent = { Text("$value") },
						shapes = SegmentedListItemDefaults.segmentedShapes(index, deviceStats.size)
					)
				}
			}

			SettingsGroup {
				libraryStats.forEachIndexed { index, [key, value] ->
					SegmentedListItem(
						content = { Text(stringResource(key)) },
						supportingContent = { Text("$value") },
						shapes = SegmentedListItemDefaults.segmentedShapes(index, libraryStats.size)
					)
				}
			}
		}
	}
}
