/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.ui.screen.settings.dialog

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import paige.navic.R
import paige.navic.core.ui.util.draggableItems
import paige.navic.core.ui.util.rememberDraggableListState
import paige.navic.domain.manager.session.SessionManager
import paige.navic.domain.manager.session.isLocal
import paige.navic.domain.model.settings.ArtistMetadataHost
import paige.navic.ui.screen.settings.component.DraggableProviderRow
import paige.navic.ui.screen.settings.component.ProviderListSheet
import paige.navic.ui.screen.settings.viewmodel.ArtistMetadataProvidersViewModel
import paige.navic.ui.util.description
import paige.navic.ui.util.label

@Composable
fun ArtistMetadataProvidersSheet(
	presented: Boolean,
	onDismissRequest: () -> Unit
) {
	if (!presented) return

	val viewModel = koinViewModel<ArtistMetadataProvidersViewModel>()
	val sessionManager = koinInject<SessionManager>()
	val config by viewModel.state.collectAsStateWithLifecycle()
	val haptic = LocalHapticFeedback.current

	val isLocal = sessionManager.isLocal()
	val displayedProviders = remember(config.providers, isLocal) {
		if (isLocal) {
			config.providers.filter { it.host != ArtistMetadataHost.Server }
		} else {
			config.providers
		}
	}

	val draggableState = rememberDraggableListState { from, to ->
		val fromItem = displayedProviders.getOrNull(from)
		val toItem = displayedProviders.getOrNull(to)
		if (fromItem != null && toItem != null && fromItem.host != toItem.host) {
			viewModel.move(fromItem.host, toItem.host)
			haptic.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
		}
	}

	ProviderListSheet(
		title = stringResource(R.string.title_artist_metadata_providers),
		subtitle = stringResource(R.string.subtitle_artist_metadata_providers),
		onDismissRequest = onDismissRequest,
		sheetGesturesEnabled = draggableState.draggingItemIndex == null
	) {
		LazyColumn(
			modifier = Modifier
				.fillMaxWidth()
				.wrapContentHeight(),
			state = draggableState.listState,
			verticalArrangement = Arrangement.spacedBy(8.dp)
		) {
			draggableItems(
				state = draggableState,
				items = displayedProviders,
				key = { it.host }
			) { provider, isDragging ->
				DraggableProviderRow(
					key = provider.host,
					enabled = provider.enabled,
					state = draggableState,
					isDragging = isDragging,
					onToggleEnabled = { viewModel.toggleEnabled(provider.host) },
					content = {
						Column(modifier = Modifier.weight(1f)) {
							Text(
								text = provider.host.label(),
								style = MaterialTheme.typography.bodyLarge
							)
							Text(
								text = provider.host.description(),
								style = MaterialTheme.typography.bodySmall,
								color = MaterialTheme.colorScheme.onSurfaceVariant
							)
						}
					}
				)
			}
		}
	}
}
