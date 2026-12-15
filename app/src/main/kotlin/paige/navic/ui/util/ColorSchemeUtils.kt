/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.ui.util

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isUnspecified
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.ImageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import com.kmpalette.rememberDominantColorState
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamicColorScheme
import com.materialkolor.dynamiccolor.ColorSpec
import com.materialkolor.rememberDynamicColorScheme
import dev.zt64.compose.pipette.HsvColor
import org.koin.compose.koinInject
import paige.navic.core.ui.util.toImageBitmap
import paige.navic.domain.manager.session.SessionManager
import paige.navic.domain.model.settings.ThemeMode
import paige.navic.domain.model.settings.ThemeMode.Dark
import paige.navic.domain.model.settings.ThemeMode.Light
import paige.navic.domain.model.settings.ThemeMode.System
import paige.navic.playback.PlayerRepository
import paige.navic.preferences.PreferenceManager
import paige.navic.ui.theme.CoverArtColorCache
import kotlin.math.abs
import coil3.compose.LocalPlatformContext as LocalCoilPlatformContext

@Composable
fun rememberIsDarkTheme(themeMode: ThemeMode): Boolean {
	val inDarkTheme = isSystemInDarkTheme()
	return remember(themeMode, inDarkTheme) {
		when (themeMode) {
			System -> inDarkTheme
			Dark -> true
			Light -> false
		}
	}
}

@Composable
fun rememberHsvNameSeedColor(
	name: String,
	saturation: Float,
	value: Float
): Color = remember(name, saturation, value) {
	HsvColor(
		hue = abs(name.hashCode() % 360).toFloat(),
		saturation = saturation,
		value = value
	).toColor()
}

@Composable
fun rememberColorSchemeFromCoverArt(
	coverArtId: String?,
	forceDark: Boolean = false,
	style: PaletteStyle = PaletteStyle.Content,
	specVersion: ColorSpec.SpecVersion = ColorSpec.SpecVersion.SPEC_2021
): ColorScheme {
	val coilPlatformContext = LocalCoilPlatformContext.current
	remember(coilPlatformContext) {
		CoverArtColorCache.init(coilPlatformContext)
		true
	}

	val preferenceManager = koinInject<PreferenceManager>()
	val isDark = forceDark || rememberIsDarkTheme(preferenceManager.themeMode)
	val isAmoled = preferenceManager.amoled

	if (coverArtId.isNullOrBlank()) {
		return rememberDynamicColorScheme(
			seedColor = Color.Unspecified,
			isDark = isDark,
			style = style,
			specVersion = specVersion,
			isAmoled = isAmoled
		)
	}

	val cachedScheme = remember(coverArtId, isDark, style, specVersion, isAmoled) {
		CoverArtColorCache.getColorScheme(
			coverArtId = coverArtId,
			isDark = isDark,
			style = style,
			specVersion = specVersion,
			isAmoled = isAmoled
		)
	}
	if (cachedScheme != null) {
		return cachedScheme
	}

	var extractedScheme by remember(coverArtId, isDark, style, specVersion, isAmoled) {
		mutableStateOf<ColorScheme?>(null)
	}

	extractedScheme?.let { return it }

	val defaultScheme = rememberDynamicColorScheme(
		seedColor = Color.Unspecified,
		isDark = isDark,
		style = style,
		specVersion = specVersion,
		isAmoled = isAmoled
	)

	val sessionManager = koinInject<SessionManager>()
	val coverArtUri = remember(coverArtId) {
		sessionManager.getCoverArtUrl(coverArtId)
	}

	val loader = koinInject<ImageLoader>()
	val model = remember(coverArtUri) {
		ImageRequest.Builder(coilPlatformContext)
			.data(coverArtUri)
			.size(200)
			.memoryCacheKey("${coverArtId}_color")
			.memoryCachePolicy(CachePolicy.ENABLED)
			.diskCachePolicy(CachePolicy.DISABLED)
			.build()
	}

	val dominantColorState = rememberDominantColorState(cacheSize = 16)

	LaunchedEffect(model) {
		val result = loader.execute(model)
		result.image?.toImageBitmap()?.let { imageBitmap ->
			dominantColorState.updateFrom(imageBitmap)
			val extractedColor = dominantColorState.color
			if (!extractedColor.isUnspecified) {
				val computed = dynamicColorScheme(
					seedColor = extractedColor,
					isDark = isDark,
					style = style,
					specVersion = specVersion,
					isAmoled = isAmoled
				)
				CoverArtColorCache.putColorScheme(
					coverArtId = coverArtId,
					isDark = isDark,
					style = style,
					specVersion = specVersion,
					isAmoled = isAmoled,
					scheme = computed,
					seedColor = extractedColor
				)
				extractedScheme = computed
			}
		}
	}

	return defaultScheme
}

@Composable
fun rememberColorSchemeForCurrentSong(forceDark: Boolean = true): ColorScheme {
	val player = koinInject<PlayerRepository>()
	val playerState by player.uiState.collectAsStateWithLifecycle()
	val coverArtId = playerState.currentSong?.coverArtId
	return rememberColorSchemeFromCoverArt(
		coverArtId = coverArtId,
		forceDark = forceDark,
		style = if (coverArtId != null) PaletteStyle.Content else PaletteStyle.Monochrome
	)
}
