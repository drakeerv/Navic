/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.domain.model.settings

import kotlinx.serialization.Serializable

@Serializable
enum class CoverArtHost(val displayName: String, val needsApiKey: Boolean = false) {
	Catbox("Catbox"),
	Litterbox("Litterbox"),
	FreeImageHost("FreeImageHost"),
	ImgBB("ImgBB", true)
}
