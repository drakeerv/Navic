/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.core.common.util.text

/**
 * Truncate text with provided limit
 */
fun String.truncateText(limit: Int): String {
	return if (this.length > limit) {
		this.take(limit).trimEnd() + "..."
	} else {
		this
	}
}
