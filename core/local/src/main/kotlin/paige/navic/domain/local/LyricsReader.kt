/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.domain.local

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object LyricsReader {
	suspend fun read(context: Context, uri: Uri, mimeType: String? = null): String? =
		withContext(Dispatchers.IO) {
			val fileName = uri.lastPathSegment
				?.substringAfterLast('/')
				?.takeIf { it.isNotBlank() }
				?: return@withContext null
			val file = LocalFile(
				uri = uri,
				path = LocalPath(Volume.ThirdParty(uri), Components.parseUnix(fileName)),
				mimeType = mimeType ?: "application/octet-stream",
				size = 0
			)
			KTagLibReader(context).readLyrics(file)
		}
}
