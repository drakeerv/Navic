/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.icons.brand

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp
import paige.navic.icons.Icons

val Icons.Brand.AirPlay: ImageVector
	get() = ImageVector.Builder(
		name = "AirPlay",
		defaultWidth = 24.dp,
		defaultHeight = 23.14.dp,
		viewportWidth = 308f,
		viewportHeight = 297f
	).apply {
		path(fill = SolidColor(Color.Black)) {
			moveTo(32f, 31f)
			horizontalLineTo(268f)
			curveTo(285.7f, 31f, 300f, 45.3f, 300f, 63f)
			verticalLineTo(197f)
			curveTo(300f, 214.7f, 285.7f, 229f, 268f, 229f)
			horizontalLineTo(222f)
			lineTo(209f, 213f)
			horizontalLineTo(268f)
			curveTo(276.8f, 213f, 284f, 205.8f, 284f, 197f)
			verticalLineTo(63f)
			curveTo(284f, 54.2f, 276.8f, 47f, 268f, 47f)
			horizontalLineTo(32f)
			curveTo(23.2f, 47f, 16f, 54.2f, 16f, 63f)
			verticalLineTo(197f)
			curveTo(16f, 205.8f, 23.2f, 213f, 32f, 213f)
			horizontalLineTo(89f)
			lineTo(76f, 229f)
			horizontalLineTo(32f)
			curveTo(14.3f, 229f, 0f, 214.7f, 0f, 197f)
			verticalLineTo(63f)
			curveTo(0f, 45.3f, 14.3f, 31f, 32f, 31f)
			close()
		}

		path(fill = SolidColor(Color.Black)) {
			moveTo(149f, 182f)
			curveTo(151.5f, 182f, 153.7f, 183.1f, 155.5f, 185.2f)
			lineTo(242.8f, 285.8f)
			curveTo(246.1f, 289.6f, 245f, 293.7f, 242.1f, 295.5f)
			curveTo(241.2f, 296.1f, 239.9f, 296.5f, 238f, 296.5f)
			horizontalLineTo(64f)
			curveTo(61.8f, 296.5f, 60.2f, 296f, 58.6f, 294.7f)
			curveTo(55.5f, 292.2f, 54f, 289.2f, 56.8f, 285.8f)
			lineTo(143.5f, 185.2f)
			curveTo(145.3f, 183.1f, 147f, 182f, 149f, 182f)
			close()
		}
	}.build()
