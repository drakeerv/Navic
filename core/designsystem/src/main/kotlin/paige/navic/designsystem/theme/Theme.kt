/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.designsystem.theme

import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.LocalActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import org.koin.compose.koinInject
import paige.navic.domain.model.settings.AnimationStyle
import paige.navic.preferences.PreferenceManager
import paige.navic.preferences.colorScheme

@Composable
public fun NavicTheme(
	colorScheme: ColorScheme? = null,
	systemBarsDark: Boolean? = null,
	content: @Composable () -> Unit
) {
	val preferenceManager = koinInject<PreferenceManager>()
	val chosenTheme = preferenceManager.theme
	val chosenScheme = chosenTheme.colorScheme()
	val motionScheme = remember(preferenceManager.animationStyle) {
		when (preferenceManager.animationStyle) {
			AnimationStyle.Expressive -> MotionScheme.expressive()
			AnimationStyle.Standard -> MotionScheme.standard()
		}
	}
	val activity = LocalActivity.current as? ComponentActivity

	val effectiveScheme = colorScheme ?: chosenScheme
	val edgeScrim = effectiveScheme.background.toArgb()
	val schemeIsDark = remember(effectiveScheme) {
		effectiveScheme.background.luminance() < 0.5f
	}
	val statusBarIsDark = systemBarsDark ?: schemeIsDark

	val statusBarStyle = SystemBarStyle.auto(
		darkScrim = edgeScrim,
		lightScrim = edgeScrim,
		detectDarkMode = { statusBarIsDark }
	)
	val navigationBarStyle = SystemBarStyle.auto(
		darkScrim = edgeScrim,
		lightScrim = edgeScrim,
		detectDarkMode = { schemeIsDark }
	)

	activity?.enableEdgeToEdge(
		statusBarStyle = statusBarStyle,
		navigationBarStyle = navigationBarStyle
	)

	MaterialExpressiveTheme(
		colorScheme = effectiveScheme,
		motionScheme = motionScheme,
		typography = preferredTypography(),
		content = content
	)
}
