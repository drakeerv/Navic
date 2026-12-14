/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.domain.media

import paige.navic.core.common.util.text.xxHash32
import java.io.File

internal class LibraryTrackCache(
	private val root: File,
	private val limitBytes: Long = DEFAULT_LIMIT_BYTES
) {
	fun fileFor(accountId: String, songId: String, extension: String?): File {
		val suffix = extension?.trim()?.trimStart('.')?.takeIf { it.isNotBlank() } ?: "bin"
		return File(File(root, accountId), "${songId.xxHash32()}.$suffix")
	}

	fun prune(keep: File) {
		var total = 0L
		val files = ArrayList<File>()
		root.walkTopDown()
			.filter { it.isFile }
			.forEach { file ->
				total += file.length()
				files += file
			}
		if (total <= limitBytes) return

		for (file in files.sortedBy { it.lastModified() }) {
			if (total <= limitBytes) return
			if (file == keep) continue

			val length = file.length()
			if (file.delete()) total -= length
		}
	}

	companion object {
		const val DEFAULT_LIMIT_BYTES = 512L * 1024 * 1024
	}
}
