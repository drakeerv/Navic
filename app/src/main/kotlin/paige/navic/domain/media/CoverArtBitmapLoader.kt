/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.domain.media

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.guava.future

@OptIn(UnstableApi::class)
class CoverArtBitmapLoader(
	private val coverArtCache: CoverArtCache
) : BitmapLoader {
	private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

	override fun supportsMimeType(mimeType: String) =
		Util.isBitmapFactorySupportedMimeType(mimeType)

	override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> = scope.future {
		BitmapFactory.decodeByteArray(data, 0, data.size)
			?: error("Unable to decode artwork")
	}

	override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> = scope.future {
		val coverId = uri.lastPathSegment ?: error("Invalid cover art URI")
		val file = coverArtCache.ensure(coverId, uri.getQueryParameter("size")?.toIntOrNull())
			?: error("Could not load cover art $coverId")
		BitmapFactory.decodeFile(file.absolutePath)
			?: error("Unable to decode cover art $coverId")
	}
}
