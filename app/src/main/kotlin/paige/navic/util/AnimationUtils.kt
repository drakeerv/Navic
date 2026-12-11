/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

@file:OptIn(InternalComposeUiApi::class)

package paige.navic.util

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.platform.WindowRecomposerPolicy
import androidx.compose.ui.platform.createLifecycleAwareWindowRecomposer

private class AppMotionDurationScale(
	context: Context,
	private val reduceMotion: () -> Boolean
) : MotionDurationScale {
	@Volatile
	private var systemScale = context.readAnimationScale()

	init {
		context.contentResolver.registerContentObserver(
			Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE),
			false,
			object : ContentObserver(Handler(Looper.getMainLooper())) {
				override fun onChange(selfChange: Boolean) {
					systemScale = context.readAnimationScale()
				}
			}
		)
	}

	override val scaleFactor: Float
		get() = if (reduceMotion()) 0f else systemScale
}

private fun Context.readAnimationScale() =
	Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)

fun installMotionDurationScale(context: Context, reduceMotion: () -> Boolean) {
	val scale = AppMotionDurationScale(context.applicationContext, reduceMotion)
	WindowRecomposerPolicy.setFactory { rootView ->
		rootView.createLifecycleAwareWindowRecomposer(scale)
	}
}
