/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.domain.media

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorSpace
import android.net.Uri
import android.os.Build
import androidx.annotation.OptIn
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.guava.future
import java.io.File

@OptIn(UnstableApi::class)
class CoverArtBitmapLoader(
	private val coverArtCache: CoverArtCache
) : BitmapLoader {
	private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

	override fun supportsMimeType(mimeType: String) =
		Util.isBitmapFactorySupportedMimeType(mimeType)

	override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> = scope.future {
		BitmapFactory.decodeByteArray(data, 0, data.size, artworkOptions())?.forSystemUi()
			?: error("Unable to decode artwork")
	}

	override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> = scope.future {
		val coverId = uri.lastPathSegment ?: error("Invalid cover art URI")
		val size = uri.getQueryParameter("size")?.toIntOrNull()
		val file = coverArtCache.ensure(coverId, size) ?: coverArtCache.file(coverId, size)
			?: error("Could not load cover art $coverId")
		file.decodeArtwork() ?: error("Unable to decode cover art $coverId")
	}
}

internal fun File.decodeArtwork(): Bitmap? =
	BitmapFactory.decodeFile(absolutePath, artworkOptions())?.forSystemUi()

private fun artworkOptions() = BitmapFactory.Options().apply {
	if (Build.VERSION.SDK_INT >= 26) inPreferredColorSpace = ColorSpace.get(ColorSpace.Named.SRGB)
}

private fun Bitmap.forSystemUi(): Bitmap {
	if (Build.VERSION.SDK_INT < 26 || colorSpace != null) return this
	return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
		Canvas(it).drawBitmap(this, 0f, 0f, null)
	}
}
