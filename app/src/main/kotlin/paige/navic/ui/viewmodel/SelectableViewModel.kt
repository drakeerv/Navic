/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.ui.viewmodel

import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow
import paige.navic.domain.manager.ui.SnackBarManager


data class Selectable<T : Any>(
	val items: Flow<PagingData<T>>?,
	val selected: T?
)

data class SelectableList<T>(
	val items: List<T>?,
	val selected: T?
)

abstract class SelectableViewModel<T : Any>(
	snackBarManager: SnackBarManager
) : AsyncViewModel<Selectable<T>>(snackBarManager = snackBarManager) {
	var items
		get() = data?.items
		set(value) {
			execute {
				Selectable(
					items = value,
					selected = selected
				)
			}
		}

	var selected
		get() = data?.selected
		set(value) {
			execute {
				Selectable(
					items = items,
					selected = value
				)
			}
		}

	fun clear() {
		selected = null
	}
}

abstract class SelectableListViewModel<T : Any>(
	snackBarManager: SnackBarManager
) : AsyncViewModel<SelectableList<T>>(snackBarManager = snackBarManager) {
	var items
		get() = data?.items
		set(value) {
			execute {
				SelectableList(
					items = value,
					selected = selected
				)
			}
		}

	var selected
		get() = data?.selected
		set(value) {
			execute {
				SelectableList(
					items = items,
					selected = value
				)
			}
		}

	fun clear() {
		selected = null
	}
}
