/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.ui.screen.playlist.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import kotlinx.collections.immutable.toImmutableList
import paige.navic.R
import paige.navic.domain.model.DomainFilter
import paige.navic.domain.model.DomainPlaylistListType
import paige.navic.domain.model.settings.ListViewMode
import paige.navic.ui.component.common.SortMenuButton
import paige.navic.ui.component.sheet.SortSheet

@Composable
fun PlaylistListScreenSortButton(
	nested: Boolean,
	active: Boolean,
	selectedSorting: DomainPlaylistListType,
	onSetSorting: (DomainPlaylistListType) -> Unit,
	selectedReversed: Boolean,
	onSetReversed: (Boolean) -> Unit,
	selectedViewMode: ListViewMode,
	onSetViewMode: (ListViewMode) -> Unit,
	selectedFilters: Set<DomainFilter>,
	onToggleFilter: (DomainFilter) -> Unit
) {
	val entries = remember { DomainPlaylistListType.entries.toImmutableList() }
	SortMenuButton(nested, active) { onDismissRequest ->
		SortSheet(
			entries = entries,
			selectedSorting = selectedSorting,
			selectedReversed = selectedReversed,
			label = {
				stringResource(
					when (it) {
						DomainPlaylistListType.Name -> R.string.option_sort_playlist_by_name
						DomainPlaylistListType.DateModified -> R.string.option_sort_playlist_date_modified
						DomainPlaylistListType.DateAdded -> R.string.option_sort_playlist_date_added
						DomainPlaylistListType.Duration -> R.string.option_sort_playlist_duration
						DomainPlaylistListType.Random -> R.string.option_sort_random
					}
				)
			},
			onSetSorting = onSetSorting,
			onSetReversed = onSetReversed,
			onDismissRequest = onDismissRequest,
			selectedViewMode = selectedViewMode,
			onSetViewMode = onSetViewMode,
			selectedFilters = selectedFilters,
			onToggleFilter = onToggleFilter
		)
	}
}
