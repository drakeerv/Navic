/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.core.common.util.text

/**
 * Truncates the string to the given maximum length, including the ellipsis
 */
fun String.truncateText(limit: Int): String {
	require(limit >= 0) { "Limit must be non-negative" }

	if (length <= limit) return this
	if (limit <= 3) return ".".repeat(limit)

	return take(limit - 3).trimEnd() + "..."
}
