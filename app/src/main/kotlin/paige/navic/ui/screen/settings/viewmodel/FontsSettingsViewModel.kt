/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.ui.screen.settings.viewmodel

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.File

class FontsSettingsViewModel(
	private val context: Context
) : ViewModel() {
	private val scope = CoroutineScope(Dispatchers.IO)
	private val fontsDir = File(context.filesDir, "fonts")

	val fontPaths: StateFlow<ImmutableList<String>>
		field = MutableStateFlow<ImmutableList<String>>(persistentListOf())

	init {
		fontsDir.mkdirs()
		updateFontPaths()
	}

	fun importFont(uri: Uri) {
		scope.launch {
			var fileName: String? = null
			context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
				if (cursor.moveToFirst()) {
					val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
					if (nameIndex != -1) {
						fileName = cursor.getString(nameIndex)
					}
				}
			}

			if (fileName == null) {
				return@launch
			}

			@SuppressLint("UnsanitizedFilenameFromContentProvider")
			val file = File(fontsDir.absolutePath, fileName)
			context.contentResolver.openInputStream(uri).use { input ->
				file.outputStream().use { output ->
					input?.copyTo(output)
				}
			}

			updateFontPaths()
		}
	}

	fun deleteFont(path: String) {
		scope.launch {
			File(path).delete()
			updateFontPaths()
		}
	}

	private fun updateFontPaths() = scope.launch {
		fontPaths.value =
			fontsDir.listFiles()?.map { it.absolutePath }?.toImmutableList() ?: persistentListOf()
	}
}
