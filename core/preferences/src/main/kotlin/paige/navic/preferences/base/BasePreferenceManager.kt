/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.preferences.base

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.russhwolf.settings.Settings
import com.russhwolf.settings.get
import com.russhwolf.settings.set
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import paige.navic.core.common.util.Logger
import kotlin.enums.enumEntries
import kotlin.reflect.KProperty

private typealias Getter<T> = (key: String, defaultValue: T) -> T
private typealias Setter<T> = (key: String, newValue: T) -> Unit

private const val SETTINGS_VERSION_KEY = "settings_version"

/**
 * Base class for managing preferences.
 *
 * @property settings
 * @property keyPrefix prepended to every preference key
 */
@Suppress("SameParameterValue", "MemberVisibilityCanBePrivate")
abstract class BasePreferenceManager(
	@PublishedApi
	internal val settings: Settings,
	@PublishedApi
	internal val keyPrefix: String = "",
	migrations: List<(Settings) -> Unit> = emptyList()
) {
	private class PreferenceEntry(
		val key: String,
		val export: () -> JsonElement,
		val import: (JsonElement) -> Unit
	)

	private val entries = mutableListOf<PreferenceEntry>()
	private val exportJsonFormat = Json {
		prettyPrint = true
		ignoreUnknownKeys = true
	}
	init {
		val versionKey = keyPrefix + SETTINGS_VERSION_KEY
		var version = settings.getInt(versionKey, 0)

		migrations.drop(version).forEach { migration ->
			runCatching { migration(settings) }
				.onFailure {
					Logger.e(
						"PreferenceMigrations",
						"settings migration ${version + 1} failed",
						it
					)
				}
			settings.putInt(versionKey, ++version)
		}
	}

	protected fun preference(
		key: String?,
		defaultValue: String
	) = PreferenceProvider(
		key = key,
		defaultValue = defaultValue,
		getter = settings::get,
		setter = settings::set,
		toJson = { JsonPrimitive(it) },
		fromJson = { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content },
		keyPrefix = keyPrefix
	)

	protected fun preference(defaultValue: String) = preference(null, defaultValue)

	protected fun preference(
		key: String?,
		defaultValue: Boolean
	) = PreferenceProvider(
		key = key,
		defaultValue = defaultValue,
		getter = settings::get,
		setter = settings::set,
		toJson = { JsonPrimitive(it) },
		fromJson = { (it as? JsonPrimitive)?.booleanOrNull },
		keyPrefix = keyPrefix
	)

	protected fun preference(defaultValue: Boolean) = preference(null, defaultValue)

	protected fun preference(
		key: String?,
		defaultValue: Int
	) = PreferenceProvider(
		key = key,
		defaultValue = defaultValue,
		getter = settings::get,
		setter = settings::set,
		toJson = { JsonPrimitive(it) },
		fromJson = { (it as? JsonPrimitive)?.intOrNull },
		keyPrefix = keyPrefix
	)

	protected fun preference(defaultValue: Int) = preference(null, defaultValue)

	protected fun preference(
		key: String?,
		defaultValue: Float
	) = PreferenceProvider(
		key = key,
		defaultValue = defaultValue,
		getter = settings::get,
		setter = settings::set,
		toJson = { JsonPrimitive(it) },
		fromJson = { (it as? JsonPrimitive)?.floatOrNull },
		keyPrefix = keyPrefix
	)

	protected fun preference(defaultValue: Float) = preference(null, defaultValue)

	protected fun preference(
		key: String?,
		defaultValue: Long
	) = PreferenceProvider(
		key = key,
		defaultValue = defaultValue,
		getter = settings::get,
		setter = settings::set,
		toJson = { JsonPrimitive(it) },
		fromJson = { (it as? JsonPrimitive)?.longOrNull },
		keyPrefix = keyPrefix
	)

	protected fun preference(defaultValue: Long) = preference(null, defaultValue)

	protected inline fun <reified E : Enum<E>> preference(
		key: String?,
		defaultValue: E
	) = PreferenceProvider(
		key = key,
		defaultValue = defaultValue,
		getter = settings::getEnum,
		setter = settings::putEnum,
		toJson = { JsonPrimitive(it.name) },
		fromJson = { elem ->
			val name = (elem as? JsonPrimitive)?.takeIf { it.isString }?.content
			enumEntries<E>().firstOrNull { it.name == name }
		},
		keyPrefix = keyPrefix
	)

	protected inline fun <reified E : Enum<E>> preference(defaultValue: E): PreferenceProvider<E> {
		return preference(null, defaultValue)
	}

	protected inline fun <reified T> jsonPreference(
		key: String?,
		defaultValue: T
	): PreferenceProvider<T> {
		val json = Json { ignoreUnknownKeys = true }
		return PreferenceProvider(
			key = key,
			defaultValue = defaultValue,
			getter = { k, default ->
				val raw = settings.getString(k, "")
				if (raw.isBlank()) default
				else try {
					json.decodeFromString<T>(raw)
				} catch (_: Exception) {
					default
				}
			},
			setter = { k, newValue ->
				settings.putString(k, json.encodeToString(newValue))
			},
			toJson = { json.encodeToJsonElement(kotlinx.serialization.serializer(), it) },
			fromJson = { elem ->
				try {
					json.decodeFromJsonElement(kotlinx.serialization.serializer(), elem)
				} catch (_: Exception) {
					null
				}
			},
			keyPrefix = keyPrefix
		)
	}

	protected inline fun <reified T> jsonPreference(defaultValue: T): PreferenceProvider<T> {
		return jsonPreference(null, defaultValue)
	}


	protected inline fun <reified T> encryptedJsonPreference(defaultValue: T): PreferenceProvider<T> {
		return jsonPreference(null, defaultValue)
	}

	protected class Preferences<T>(
		private val key: String,
		defaultValue: T,
		getter: Getter<T>,
		private val setter: Setter<T>
	) {
		private var value by mutableStateOf(getter(key, defaultValue))

		fun get(): T = value

		fun set(newValue: T) {
			this.value = newValue
			setter(key, newValue)
		}

		operator fun getValue(
			thisRef: Any,
			property: KProperty<*>
		) = value

		operator fun setValue(
			thisRef: Any,
			property: KProperty<*>,
			value: T
		) {
			set(value)
		}
	}

	/**
	 * Provides a delegate for a property that is backed by a preference.
	 *
	 * @param T
	 * @property key
	 * @property defaultValue
	 * @property getter
	 * @property setter
	 */
	protected inner class PreferenceProvider<T>(
		private val key: String?,
		private val defaultValue: T,
		private val getter: Getter<T>,
		private val setter: Setter<T>,
		private val toJson: (T) -> JsonElement,
		private val fromJson: (JsonElement) -> T?,
		private val keyPrefix: String
	) {
		operator fun provideDelegate(
			thisRef: Any,
			property: KProperty<*>
		): Preferences<T> {
			val fullKey = keyPrefix + (key ?: property.name)
			val pref = Preferences(fullKey, defaultValue, getter, setter)
			entries += PreferenceEntry(
				key = fullKey,
				export = { toJson(pref.get()) },
				import = { elem -> fromJson(elem)?.let(pref::set) }
			)
			return pref
		}
	}

	fun exportJson(): String {
		val map = entries.associate { it.key to it.export() }
		return exportJsonFormat.encodeToString(JsonObject.serializer(), JsonObject(map))
	}

	fun importJson(raw: String): Result<Unit> = runCatching {
		val obj = exportJsonFormat.decodeFromString(JsonObject.serializer(), raw)
		entries.forEach { entry ->
			obj[entry.key]?.takeIf { it !is JsonNull }?.let(entry.import)
		}
	}

	fun clear() = settings.clear()
}

@PublishedApi
internal inline fun <reified E : Enum<E>> Settings.getEnum(
	key: String,
	defaultValue: E
): E {
	val ordinal = getInt(key, defaultValue.ordinal)
	return enumEntries<E>().getOrNull(ordinal) ?: defaultValue
}

@PublishedApi
internal inline fun <reified E : Enum<E>> Settings.putEnum(
	key: String,
	value: E
) {
	putInt(key, value.ordinal)
}
