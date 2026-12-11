/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.designsystem.util

import androidx.compose.ui.text.font.FontVariation

internal fun FontVariation.roundness(value: Float): FontVariation.Setting {
	require(value in 0f..100f) { "'ROND' must be in 0f..100f. Actual: $value" }
	return Setting("ROND", value)
}
