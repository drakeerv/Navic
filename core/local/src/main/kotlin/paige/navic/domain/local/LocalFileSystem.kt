/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.domain.local

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import android.os.storage.StorageVolume
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.core.net.toUri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URLConnection

// volume lookup

internal fun Context.contentResolverSafe(): ContentResolver = applicationContext.contentResolver

internal class LocalVolumeManager(private val context: Context) {
	private val storageManager = context.getSystemService(StorageManager::class.java)

	fun internalVolume(): Volume.Internal = InternalVolume(storageManager.primaryStorageVolume)

	fun volumes(): List<Volume> =
		storageManager.storageVolumes.map { volume ->
			if (volume.isPrimary && volume.isEmulated) InternalVolume(volume) else ExternalVolume(
				volume
			)
		}

	private class InternalVolume(private val volume: StorageVolume) : Volume.Internal {
		override val components: Components?
			get() = volume.directoryPath()?.let(Components::parseUnix)
	}

	private class ExternalVolume(private val volume: StorageVolume) : Volume.External {
		override val id: String? get() = volume.uuid

		override val components: Components?
			get() = volume.directoryPath()?.let(Components::parseUnix)
	}
}

@Suppress("PrivateApi")
private val svGetPathMethod: java.lang.reflect.Method by lazy {
	StorageVolume::class.java.getDeclaredMethod("getPath").apply { isAccessible = true }
}

@Suppress("DEPRECATION")
private fun StorageVolume.directoryPath(): String? =
	if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
		directory?.absolutePath
	} else {
		try {
			if (state == Environment.MEDIA_MOUNTED || state == Environment.MEDIA_MOUNTED_READ_ONLY) {
				svGetPathMethod.invoke(this) as? String
			} else {
				null
			}
		} catch (_: Exception) {
			null
		}
	}

// locations

sealed class Location(val uri: Uri, val path: LocalPath) {
	override fun equals(other: Any?) = other is Location && uri == other.uri

	override fun hashCode() = 31 * uri.hashCode()

	override fun toString(): String = uri.toString()

	class Unopened private constructor(uri: Uri, path: LocalPath) : Location(uri, path) {
		fun open(context: Context): Opened? {
			if (isUnopened(context, uri)) {
				try {
					context.contentResolverSafe().takePersistableUriPermission(
						uri,
						Intent.FLAG_GRANT_READ_URI_PERMISSION or
							Intent.FLAG_GRANT_WRITE_URI_PERMISSION
					)
				} catch (_: Exception) {
					return null
				}
				if (isUnopened(context, uri)) return null
			}
			return Opened(uri, path)
		}

		private fun isUnopened(context: Context, uri: Uri) =
			context.contentResolverSafe().persistedUriPermissions.none {
				it.uri == uri && it.isReadPermission && it.isWritePermission
			}

		companion object {
			fun from(context: Context, uri: Uri) =
				Unopened(
					uri,
					unpackTreePath(context, uri) ?: LocalPath(
						Volume.ThirdParty(uri),
						Components.root()
					)
				)

			private fun unpackTreePath(context: Context, uri: Uri): LocalPath? {
				if (!DocumentsContract.isTreeUri(uri)) return null
				val treeId = try {
					DocumentsContract.getTreeDocumentId(uri)
				} catch (_: Exception) {
					return null
				}
				return unpackDocumentId(context, treeId)
			}
		}
	}

	class Opened internal constructor(uri: Uri, path: LocalPath) : Location(uri, path) {
		override fun equals(other: Any?) = other is Opened && uri == other.uri && path == other.path

		override fun hashCode() = 31 * uri.hashCode() + path.hashCode()
	}
}

internal fun unpackDocumentUri(context: Context, uri: Uri): LocalPath? {
	val id = try {
		DocumentsContract.getDocumentId(uri)
	} catch (_: Exception) {
		return null
	}
	if (id.toLongOrNull() != null) return null
	return unpackDocumentId(context, id)
}

internal fun unpackDocumentId(context: Context, documentId: String): LocalPath? {
	val split = documentId.split(':', limit = 2)
	val relativePath = split.getOrNull(1) ?: return null
	val volume =
		when (split[0]) {
			"primary" -> LocalVolumeManager(context).internalVolume()
			else -> LocalVolumeManager(context).volumes()
				.find { it is Volume.External && it.id == split[0] }
		} ?: return null
	return LocalPath(volume, Components.parseUnix(relativePath))
}

// file system walker

class LocalFileSystem(
	private val context: Context,
	private val directRoots: List<File>,
	private val directExcludes: List<File>,
	private val safLocations: List<Location.Opened>,
	private val excludedLocations: List<Location.Unopened>
) {
	fun hasSources(): Boolean = directRoots.isNotEmpty() || safLocations.isNotEmpty()

	suspend fun explore(): List<LocalFile> = withContext(Dispatchers.IO) {
		val result = mutableListOf<LocalFile>()
		directRoots.forEach { root ->
			require(root.isDirectory && root.canRead()) { "Unreadable music folder: $root" }
			val rootUri = Uri.fromFile(root)
			val rootPath = LocalPath(Volume.ThirdParty(rootUri), Components.root())
			visitDirect(root, rootPath, result)
		}
		val excludedPaths = excludedLocations.mapTo(mutableSetOf()) { it.path }
		safLocations.forEach { location ->
			val treeId = try {
				DocumentsContract.getTreeDocumentId(location.uri)
			} catch (_: Exception) {
				return@forEach
			}
			visitSaf(location.uri, treeId, location.path, excludedPaths, result)
		}
		result
	}

	private fun visitDirect(directory: File, relative: LocalPath, result: MutableList<LocalFile>) {
		val entries = directory.listFiles() ?: run {
			if (directory == directRoots.firstOrNull()) {
				throw IllegalStateException("Cannot read music folder: $directory")
			}
			return
		}
		val visibleEntries = entries.filter { entry ->
			!entry.name.startsWith('.') && !isExcluded(entry) &&
				(entry.isDirectory || (entry.isFile && entry.canRead()))
		}
		val fileEntries = visibleEntries.filter { it.isFile && it.canRead() }
		val coverUri = bestFolderCover(
			directoryName = relative.components.name.orEmpty(),
			candidates = fileEntries.map { entry ->
				CoverCandidate(
					uri = Uri.fromFile(entry),
					name = entry.name,
					mimeType = guessMime(entry.name)
				)
			}
		)
		for (entry in visibleEntries) {
			val childPath = LocalPath(relative.volume, relative.components.child(entry.name))
			if (entry.isDirectory) {
				visitDirect(entry, childPath, result)
			} else if (entry.isFile && entry.canRead()) {
				val modified = entry.lastModified()
				result.add(
					LocalFile(
						uri = Uri.fromFile(entry),
						path = childPath,
						mimeType = guessMime(entry.name),
						size = entry.length(),
						folderCoverUri = coverUri,
						resolveAddedMs = { modified }
					)
				)
			}
		}
	}

	private suspend fun visitSaf(
		rootUri: Uri,
		treeDocumentId: String,
		relative: LocalPath,
		excluded: Set<LocalPath>,
		result: MutableList<LocalFile>
	) {
		val uri = DocumentsContract.buildChildDocumentsUriUsingTree(rootUri, treeDocumentId)
		val directoryEntries = mutableListOf<SafEntry>()
		context.contentResolverSafe().useQuery(uri, SAF_PROJECTION) { cursor ->
			val childUriIndex =
				cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
			val displayNameIndex =
				cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
			val mimeTypeIndex =
				cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
			val sizeIndex = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_SIZE)
			while (cursor.moveToNext()) {
				val childId = cursor.getString(childUriIndex)
				val displayName = cursor.getString(displayNameIndex)
				if (displayName.startsWith('.')) continue
				val newPath = relative.file(displayName)
				val mimeType = cursor.getString(mimeTypeIndex)
				if (newPath in excluded) continue
				val childUri = DocumentsContract.buildDocumentUriUsingTree(rootUri, childId)
				directoryEntries.add(
					SafEntry(
						childId = childId,
						displayName = displayName,
						path = newPath,
						uri = childUri,
						mimeType = mimeType,
						size = cursor.getLong(sizeIndex)
					)
				)
			}
		}
		val files = directoryEntries.filter {
			it.mimeType != DocumentsContract.Document.MIME_TYPE_DIR
		}
		val coverUri = bestFolderCover(
			directoryName = relative.components.name.orEmpty(),
			candidates = files.map { CoverCandidate(it.uri, it.displayName, it.mimeType) }
		)
		for (entry in files) {
			val childUri = entry.uri
			result.add(
				LocalFile(
					uri = childUri,
					path = entry.path,
					mimeType = entry.mimeType,
					size = entry.size,
					folderCoverUri = coverUri,
					resolveAddedMs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
						{ resolveSafAddedMs(childUri) }
					} else {
						{ null }
					}
				)
			)
		}
		for ((childId, _, path, _, mimeType) in directoryEntries) {
			if (mimeType == DocumentsContract.Document.MIME_TYPE_DIR) {
				visitSaf(rootUri, childId, path, excluded, result)
			}
		}
	}

	private fun isExcluded(file: File): Boolean {
		val path = file.absolutePath
		return directExcludes.any { excluded ->
			val excludedPath = excluded.absolutePath
			path == excludedPath || path.startsWith("$excludedPath${File.separator}")
		}
	}

	@androidx.annotation.RequiresApi(Build.VERSION_CODES.Q)
	private fun resolveSafAddedMs(uri: Uri): Long? {
		val mediaUri = try {
			MediaStore.getMediaUri(context, uri)
		} catch (e: Exception) {
			return null
		} ?: return null
		return try {
			context.contentResolverSafe().useQuery(
				mediaUri,
				arrayOf(MediaStore.Files.FileColumns.DATE_ADDED)
			) { cursor ->
				if (cursor.moveToFirst()) {
					val index =
						cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DATE_ADDED)
					cursor.getLong(index) * 1000
				} else {
					null
				}
			}
		} catch (e: Exception) {
			null
		}
	}

	private data class SafEntry(
		val childId: String,
		val displayName: String,
		val path: LocalPath,
		val uri: Uri,
		val mimeType: String,
		val size: Long
	)

	private data class CoverCandidate(val uri: Uri, val name: String, val mimeType: String)

	private fun bestFolderCover(directoryName: String, candidates: List<CoverCandidate>): Uri? =
		candidates
			.map { it to coverArtScore(it, directoryName) }
			.maxByOrNull { it.second }
			?.takeIf { it.second > 0 }
			?.first
			?.uri

	private fun coverArtScore(file: CoverCandidate, directoryName: String): Int {
		if (!file.mimeType.startsWith("image/", ignoreCase = true)) return 0
		val name = file.name.substringBeforeLast('.')
		val extension = file.name.substringAfterLast('.', "")
		var score =
			(preferredCoverNames + directoryName)
				.withIndex()
				.filter { name.contains(it.value, ignoreCase = true) }
				.sumOf { it.index + 1 }
		score *= preferredFormats.indexOfFirst { file.mimeType.equals(it, ignoreCase = true) } + 2
		score *= preferredExtensions.indexOfFirst { extension.equals(it, ignoreCase = true) } + 2
		return score
	}

	private fun guessMime(name: String): String =
		URLConnection.guessContentTypeFromName(name) ?: "application/octet-stream"

	companion object {
		fun fromUris(
			context: Context,
			folderUris: List<String>,
			excludedFolderUris: List<String>,
			preferDirect: Boolean
		): LocalFileSystem {
			val directRoots = if (preferDirect) {
				folderUris.mapNotNull { value ->
					value.toUri().takeIf { it.scheme == "file" }?.path?.let(::File)
				}
			} else emptyList()
			val directExcludes = if (preferDirect) {
				excludedFolderUris.mapNotNull { value ->
					value.toUri().takeIf { it.scheme == "file" }?.path?.let(::File)
				}
			} else emptyList()
			val locations = folderUris.mapNotNull { value ->
				val uri = value.toUri()
				if (uri.scheme == "file") null else Location.Unopened.from(context, uri)
					.open(context)
			}
			val excludedLocations = excludedFolderUris.mapNotNull { value ->
				val uri = value.toUri()
				if (uri.scheme == "file") null else Location.Unopened.from(context, uri)
			}
			return LocalFileSystem(
				context,
				directRoots,
				directExcludes,
				locations,
				excludedLocations
			)
		}

		private val SAF_PROJECTION = arrayOf(
			DocumentsContract.Document.COLUMN_DOCUMENT_ID,
			DocumentsContract.Document.COLUMN_DISPLAY_NAME,
			DocumentsContract.Document.COLUMN_MIME_TYPE,
			DocumentsContract.Document.COLUMN_SIZE
		)

		private val preferredCoverNames = listOf("front", "art", "album", "folder", "cover")
		private val preferredFormats = listOf("image/webp", "image/jpg", "image/jpeg", "image/png")
		private val preferredExtensions = listOf("webp", "jpg", "jpeg", "png")
	}
}

internal fun <R> ContentResolver.useQuery(
	uri: Uri,
	projection: Array<out String>,
	selector: String? = null,
	args: Array<String>? = null,
	block: (Cursor) -> R
): R =
	requireNotNull(
		query(
			uri,
			projection,
			selector,
			args,
			null
		)
	) { "ContentResolver query failed" }.use(block)
