/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.ui.theme

import android.content.Context
import android.content.SharedPreferences
import android.util.LruCache
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isUnspecified
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.edit
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamicColorScheme
import com.materialkolor.dynamiccolor.ColorSpec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

data class ColorSchemeCacheKey(
	val coverArtId: String,
	val isDark: Boolean,
	val style: PaletteStyle,
	val specVersion: ColorSpec.SpecVersion,
	val isAmoled: Boolean
)

object CoverArtColorCache {
	private val seedColorCache = LruCache<String, Color>(500)
	private val colorSchemeCache = LruCache<ColorSchemeCacheKey, ColorScheme>(300)
	private val ioScope = CoroutineScope(Dispatchers.IO)

	@Volatile
	private var prefs: SharedPreferences? = null

	fun init(context: Context) {
		if (prefs == null) {
			synchronized(this) {
				if (prefs == null) {
					prefs = context.applicationContext.getSharedPreferences(
						"cover_art_color_cache",
						Context.MODE_PRIVATE
					)
				}
			}
		}
	}

	fun getSeedColor(coverArtId: String): Color? {
		if (coverArtId.isBlank()) return null

		val cachedInMemory = seedColorCache.get(coverArtId)
		if (cachedInMemory != null && !cachedInMemory.isUnspecified) {
			return cachedInMemory
		}

		val prefs = prefs ?: return null
		val argb = prefs.getInt("seed_$coverArtId", 0)
		if (argb != 0) {
			val diskColor = Color(argb)
			seedColorCache.put(coverArtId, diskColor)
			return diskColor
		}

		return null
	}

	fun putSeedColor(coverArtId: String, seedColor: Color) {
		if (coverArtId.isBlank() || seedColor.isUnspecified) return

		seedColorCache.put(coverArtId, seedColor)

		val prefs = prefs ?: return
		val argb = seedColor.toArgb()
		ioScope.launch {
			prefs.edit { putInt("seed_$coverArtId", argb) }
		}
	}

	fun getColorScheme(
		coverArtId: String,
		isDark: Boolean,
		style: PaletteStyle,
		specVersion: ColorSpec.SpecVersion,
		isAmoled: Boolean
	): ColorScheme? {
		if (coverArtId.isBlank()) return null
		val key = ColorSchemeCacheKey(coverArtId, isDark, style, specVersion, isAmoled)
		val cached = colorSchemeCache.get(key)
		if (cached != null) return cached

		val seedColor = getSeedColor(coverArtId) ?: return null
		val computed = dynamicColorScheme(
			seedColor = seedColor,
			isDark = isDark,
			style = style,
			specVersion = specVersion,
			isAmoled = isAmoled
		)
		colorSchemeCache.put(key, computed)
		return computed
	}

	fun putColorScheme(
		coverArtId: String,
		isDark: Boolean,
		style: PaletteStyle,
		specVersion: ColorSpec.SpecVersion,
		isAmoled: Boolean,
		scheme: ColorScheme,
		seedColor: Color? = null
	) {
		if (coverArtId.isBlank()) return
		val key = ColorSchemeCacheKey(coverArtId, isDark, style, specVersion, isAmoled)
		colorSchemeCache.put(key, scheme)
		if (seedColor != null && !seedColor.isUnspecified) {
			putSeedColor(coverArtId, seedColor)
		}
	}

	fun clear() {
		seedColorCache.evictAll()
		colorSchemeCache.evictAll()
		prefs?.edit(commit = true) { clear() }
	}
}
