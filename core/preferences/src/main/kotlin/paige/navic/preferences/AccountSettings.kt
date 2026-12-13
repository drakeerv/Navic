/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.preferences

import com.russhwolf.settings.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import paige.navic.domain.model.settings.ServerAddress
import paige.navic.preferences.base.BasePreferenceManager

/**
 * Preferences that belong to the active server account rather than the app.
 */
class AccountSettings(
	settings: Settings,
	keyPrefix: String
) : BasePreferenceManager(settings, keyPrefix) {
	var customHeaders by preference(CUSTOM_HEADERS)
	var alternateServerAddresses by jsonPreference(ALTERNATE_ADDRESSES, emptyList<ServerAddress>())
	var allowInsecureConnections by preference(false)
	var lastFullSyncTime by preference(0L)
	var cacheFormatVersion by preference(0)
	var musicFolderId by preference(MUSIC_FOLDER_ID, "")
	var musicFolderName by preference(MUSIC_FOLDER_NAME, "")

	private val _activeMusicFolderIdFlow = MutableStateFlow(musicFolderId.ifBlank { null })
	val activeMusicFolderIdFlow: StateFlow<String?> = _activeMusicFolderIdFlow.asStateFlow()

	fun activeMusicFolderId(): String? = musicFolderId.ifBlank { null }

	fun setMusicFolder(id: String?, name: String?) {
		musicFolderId = id.orEmpty()
		musicFolderName = name.orEmpty()
		_activeMusicFolderIdFlow.value = id?.ifBlank { null }
	}

	fun customHeadersMap(): Map<String, String> = buildMap {
		for (line in customHeaders.lines()) {
			val parts = line.split(":", limit = 2)
			if (parts.size < 2) continue

			val rawKey = parts[0]
			val rawValue = parts[1]

			val key = rawKey.trim()
			val value = rawValue.trim()
			if (key.isNotEmpty() && value.isNotEmpty()) put(key, value)
		}
	}

	/**
	 * Removes the scoped keys of an account. The prefix has to be passed in since
	 * this manager only knows the prefix of the active account.
	 */
	fun clearAccount(prefix: String) {
		settings.remove(prefix + CUSTOM_HEADERS)
		settings.remove(prefix + ALTERNATE_ADDRESSES)
		settings.remove(prefix + MUSIC_FOLDER_ID)
		settings.remove(prefix + MUSIC_FOLDER_NAME)
	}

	private companion object {
		const val CUSTOM_HEADERS = "customHeaders"
		const val ALTERNATE_ADDRESSES = "alternateServerAddresses"
		const val MUSIC_FOLDER_ID = "musicFolderId"
		const val MUSIC_FOLDER_NAME = "musicFolderName"
	}
}
