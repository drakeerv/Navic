/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.core.common.compat

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.provider.Settings
import androidx.annotation.ChecksSdkIntAtLeast

object PlatformSupport {
	// used by NavicTheme and ThemesScreen
	@ChecksSdkIntAtLeast(Build.VERSION_CODES.S)
	val SUPPORTS_DYNAMIC_THEME: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

	@ChecksSdkIntAtLeast(Build.VERSION_CODES.Q)
	val SUPPORTS_DARK_THEME: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

	// used by BackgroundBlend and lyrics blur
	@ChecksSdkIntAtLeast(Build.VERSION_CODES.S)
	val SUPPORTS_COMPOSE_BLUR: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

	@ChecksSdkIntAtLeast(Build.VERSION_CODES.O)
	val IS_BITMAP_HARDWARE_RENDERING_BROKEN =
		Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && Build.VERSION.SDK_INT < Build.VERSION_CODES.S

	val SUPPORTS_ONE_UI_SANS =
		Build.VERSION.SDK_INT >= 34 && Build.MANUFACTURER.equals("samsung", ignoreCase = true)
	val DIRECT_FILE_ACCESS_PREFERRED = Build.VERSION.SDK_INT <= Build.VERSION_CODES.P

	fun isLowRamDevice(context: Context): Boolean {
		val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
		return am?.isLowRamDevice == true
	}

	fun isReduceMotionEnabled(context: Context): Boolean {
		val scale = runCatching {
			Settings.Global.getFloat(
				context.contentResolver,
				Settings.Global.ANIMATOR_DURATION_SCALE,
				1.0f,
			)
		}.getOrDefault(1.0f)
		return scale == 0.0f
	}
}
