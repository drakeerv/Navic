/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.domain.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable
import paige.navic.domain.model.settings.OfflineFilterMode

@Serializable
@Immutable
enum class DomainFilter(val bit: Int) {
	Starred(1 shl 0),
	Downloaded(1 shl 1)
}

fun Set<DomainFilter>.toBitmask(): Int {
	var mask = 0
	forEach { mask = mask or it.bit }
	return mask
}

fun Set<DomainFilter>.withOfflineMode(mode: OfflineFilterMode): Set<DomainFilter> = when (mode) {
	OfflineFilterMode.Online -> this
	OfflineFilterMode.DownloadsOnly -> this + DomainFilter.Downloaded
	OfflineFilterMode.FullLibrary -> this - DomainFilter.Downloaded
}

fun Int.toDomainFilters(): Set<DomainFilter> {
	return DomainFilter.entries.filter { (this and it.bit) != 0 }.toSet()
}
