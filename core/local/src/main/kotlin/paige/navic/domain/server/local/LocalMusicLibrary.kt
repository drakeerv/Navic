/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.domain.server.local

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import paige.navic.core.common.compat.PlatformSupport
import paige.navic.database.dao.SongDao
import paige.navic.domain.local.LibraryWriter
import paige.navic.domain.local.LocalCoverStore
import paige.navic.domain.local.LocalFileSystem
import paige.navic.domain.local.LocalLibraryScanner
import paige.navic.domain.model.DomainUser
import paige.navic.domain.server.AuthorizationData
import paige.navic.domain.server.LibraryIndexProgress
import paige.navic.domain.server.LibraryIndexer
import paige.navic.domain.server.MusicProvider
import paige.navic.domain.server.PlayHistoryRecorder
import paige.navic.domain.server.PlaybackStream
import paige.navic.domain.server.RadioServer
import paige.navic.domain.server.ServerException
import paige.navic.domain.server.ServerInfo
import paige.navic.domain.server.ServerType
import paige.navic.domain.server.SyncProgressMessage
import java.io.File

class LocalMusicLibrary(
	private val context: Context,
	folderUris: List<String>,
	private val excludedFolderUris: List<String> = emptyList(),
	private val separators: String = AuthorizationData.LocalFolders.DEFAULT_SEPARATORS,
	private val mutableCache: NavicMutableCache,
	private val libraryWriter: LibraryWriter,
	private val playHistoryRecorder: PlayHistoryRecorder,
	private val songDao: SongDao,
	private val coverDir: File,
	private val radioServer: RadioServer
) : MusicProvider, LibraryIndexer, PlayHistoryRecorder by playHistoryRecorder,
	RadioServer by radioServer {
	private val folderUris = folderUris.distinct()

	override fun index(): Flow<LibraryIndexProgress> = channelFlow {
		send(
			LibraryIndexProgress(
				progress = 0.05f, message = SyncProgressMessage.Indexing
			)
		)

		val fileSystem = LocalFileSystem.fromUris(
			context = context,
			folderUris = folderUris,
			excludedFolderUris = excludedFolderUris,
			preferDirect = PlatformSupport.DIRECT_FILE_ACCESS_PREFERRED
		)
		check(fileSystem.hasSources()) {
			"No readable local music folders configured"
		}

		withContext(Dispatchers.IO) {
			coverDir.mkdirs()
		}
		val coverStore = LocalCoverStore(context, coverDir)
		val scanner = LocalLibraryScanner(
			context = context,
			fileSystem = fileSystem,
			separators = separators,
			cache = mutableCache,
			writer = libraryWriter,
			coverStore = coverStore
		)
		scanner.run { loaded, explored ->
			if (explored > 0) {
				val fraction = (loaded.toFloat() / explored).coerceIn(0f, 1f)
				send(
					LibraryIndexProgress(
						progress = 0.05f + fraction * 0.85f, message = SyncProgressMessage.Indexing
					)
				)
			}
		}

		send(
			LibraryIndexProgress(
				progress = 0.95f, message = SyncProgressMessage.Saved
			)
		)

		send(
			LibraryIndexProgress(
				progress = 1f, message = SyncProgressMessage.Finished
			)
		)
	}.flowOn(Dispatchers.IO)

	override suspend fun ping() = Unit

	override suspend fun serverInfo(): ServerInfo = ServerInfo(type = ServerType.LOCAL)

	override suspend fun currentUser(): DomainUser = DomainUser(username = "Local library")

	override suspend fun getPlaybackStream(
		id: String, bitrateKbps: Int, format: String?, skipTranscodeDecisions: Boolean
	): PlaybackStream {
		val path = songDao.getSongById(id)?.filePath
			?: throw ServerException("Local song not found: $id")
		return PlaybackStream(path, isTranscode = false)
	}

	override fun getCoverArtUrl(id: String, size: String?): String =
		"content://${context.packageName}.cover-art/$id" + (size?.let { "?size=$it" }.orEmpty())

	override suspend fun getCoverArt(id: String, size: String?): ByteArray =
		withContext(Dispatchers.IO) {
			val coverFile = if (id.startsWith("mcs:")) {
				coverDir.resolve(id.removePrefix("mcs:"))
			} else {
				coverDir.listFiles()?.firstOrNull { it.name.startsWith(id) }
			}

			val bytes =
				coverFile?.takeIf { it.isFile }?.readBytes() ?: return@withContext ByteArray(0)

			val maxSize =
				size?.toIntOrNull()?.coerceIn(MIN_COVER_SIZE, MAX_COVER_SIZE) ?: DEFAULT_COVER_SIZE

			bytes.transcodeCover(maxSize)
		}

	override fun getAvatarUrl(username: String): String? = null

	private companion object {
		const val DEFAULT_COVER_SIZE = 1024
		const val MIN_COVER_SIZE = 128
		const val MAX_COVER_SIZE = 4096
	}
}
