/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.domain.model.lyrics

import kotlinx.serialization.Serializable

@Serializable
data class LyricsProvider(
	val id: Id,
	val enabled: Boolean
) {
	@Serializable
	enum class Id {
		SERVER_PROVIDED,
		LYRICS_PLUS,
		LRCLIB
	}
}
