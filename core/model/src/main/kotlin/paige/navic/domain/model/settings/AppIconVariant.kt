/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.domain.model.settings

enum class AppIconVariant(
	val activityName: String,
	val designer: String
) {
	Default("MainActivityDefault", designer = "paige"),
	Inverted("MainActivityInverted", designer = "paige"),
	Jam("MainActivityJam", designer = "paige")
}
