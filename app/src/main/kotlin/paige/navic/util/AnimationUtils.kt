/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

@file:OptIn(InternalComposeUiApi::class)

package paige.navic.util

import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.platform.WindowRecomposerPolicy
import androidx.compose.ui.platform.createLifecycleAwareWindowRecomposer

private object ZeroMotionDurationScale : MotionDurationScale {
	override val scaleFactor: Float get() = 0f
}

fun installNoAnimationMode() {
	WindowRecomposerPolicy.setFactory { rootView ->
		rootView.createLifecycleAwareWindowRecomposer(ZeroMotionDurationScale)
	}
}
