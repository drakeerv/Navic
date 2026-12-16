/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.domain.local

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

class LocalCoverStore(
	private val context: Context,
	private val coverDir: File
) {
	suspend fun create(file: LocalFile, artwork: ByteArray?): String? =
		withContext(Dispatchers.IO) {
			val data = artwork?.takeIf { it.isNotEmpty() }
				?: file.folderCoverUri?.let { uri ->
					try {
						context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
					} catch (e: Exception) {
						null
					}
				}
				?: return@withContext null
			val hash = MessageDigest.getInstance("MD5").run {
				update(data)
				digest().joinToString("") { byte -> "%02x".format(byte) }
			}
			val name = "$hash.img"
			val target = File(coverDir, name)
			if (!target.exists()) {
				try {
					coverDir.mkdirs()
					val temp = File(coverDir, "$name.tmp")
					temp.writeBytes(data)
					if (!temp.renameTo(target)) {
						temp.delete()
						if (!target.exists()) return@withContext null
					}
				} catch (e: Exception) {
					File(coverDir, "$name.tmp").delete()
					return@withContext null
				}
			}
			"mcs:$name"
		}

	fun exists(id: String): Boolean {
		if (!id.startsWith("mcs:")) return false
		return File(coverDir, id.removePrefix("mcs:")).isFile
	}

	fun cleanup(usedIds: Set<String>) {
		val used = usedIds
			.filter { it.startsWith("mcs:") }
			.mapTo(mutableSetOf()) { it.removePrefix("mcs:") }
		coverDir.listFiles()?.filter { it.name !in used }?.forEach { it.deleteRecursively() }
	}
}
