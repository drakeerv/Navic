/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.domain.media

import android.content.res.AssetFileDescriptor
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Point
import android.net.Uri
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract.Document
import android.provider.DocumentsContract.Root
import android.provider.DocumentsProvider
import android.webkit.MimeTypeMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient
import okhttp3.Request
import org.koin.android.ext.android.inject
import paige.navic.R
import paige.navic.core.common.util.Logger
import paige.navic.database.CacheDatabase
import paige.navic.database.dao.AlbumDao
import paige.navic.database.dao.ArtistDao
import paige.navic.database.dao.DownloadDao
import paige.navic.database.dao.PlaylistDao
import paige.navic.database.dao.SongDao
import paige.navic.database.entity.AlbumEntity
import paige.navic.database.entity.ArtistEntity
import paige.navic.database.entity.DownloadStatus
import paige.navic.database.entity.PlaylistEntity
import paige.navic.database.entity.SongEntity
import paige.navic.di.cacheDatabaseFile
import paige.navic.di.openCacheDatabase
import paige.navic.domain.manager.session.SessionManager
import paige.navic.domain.manager.session.account.Account
import paige.navic.domain.manager.session.account.AccountStore
import paige.navic.domain.server.MusicProviderFactory
import paige.navic.domain.server.ServerType
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.util.Locale

class LibraryDocumentsProvider : DocumentsProvider() {
	private companion object {
		const val TAG = "LibraryDocumentsProvider"
		const val ROOT_ID = "navic"
		const val PAGE_SIZE = 500
		const val COPY_BUFFER = 64 * 1024

		val ROOT_COLUMNS = arrayOf(
			Root.COLUMN_ROOT_ID,
			Root.COLUMN_DOCUMENT_ID,
			Root.COLUMN_TITLE,
			Root.COLUMN_SUMMARY,
			Root.COLUMN_ICON,
			Root.COLUMN_FLAGS,
			Root.COLUMN_MIME_TYPES
		)

		val DOCUMENT_COLUMNS = arrayOf(
			Document.COLUMN_DOCUMENT_ID,
			Document.COLUMN_DISPLAY_NAME,
			Document.COLUMN_MIME_TYPE,
			Document.COLUMN_SIZE,
			Document.COLUMN_LAST_MODIFIED,
			Document.COLUMN_FLAGS,
			Document.COLUMN_SUMMARY
		)
	}

	private val accountStore: AccountStore by inject()
	private val sessionManager: SessionManager by inject()
	private val coverArtCache: CoverArtCache by inject()
	private val providerFactory: MusicProviderFactory by inject()
	private val okHttpClient: OkHttpClient by inject()

	private val songDao: SongDao by inject()
	private val albumDao: AlbumDao by inject()
	private val artistDao: ArtistDao by inject()
	private val playlistDao: PlaylistDao by inject()
	private val downloadDao: DownloadDao by inject()

	private val trackCache by lazy {
		LibraryTrackCache(File(appContext().cacheDir, "library-documents"))
	}

	private val materializeLock = Mutex()

	private val activeDaos by lazy {
		LibraryDaos(songDao, albumDao, artistDao, playlistDao, downloadDao)
	}

	private val databases = mutableMapOf<String, LibraryDaos?>()
	private val databaseLock = Any()

	private data class LibraryDaos(
		val songDao: SongDao,
		val albumDao: AlbumDao,
		val artistDao: ArtistDao,
		val playlistDao: PlaylistDao,
		val downloadDao: DownloadDao
	)

	private class EntryRow(
		val documentId: String,
		val displayName: String,
		val mimeType: String,
		val size: Long = 0L,
		val lastModified: Long = 0L,
		val summary: String? = null,
		val thumbnail: Boolean = false
	)

	override fun onCreate() = true

	override fun queryRoots(projection: Array<out String>?): Cursor {
		val context = appContext()
		val cursor = MatrixCursor(ROOT_COLUMNS)
		cursor.newRow()
			.add(Root.COLUMN_ROOT_ID, ROOT_ID)
			.add(Root.COLUMN_DOCUMENT_ID, LibraryDocumentId.ROOT)
			.add(Root.COLUMN_TITLE, context.getString(R.string.app_name))
			.add(Root.COLUMN_SUMMARY, context.getString(R.string.title_library))
			.add(Root.COLUMN_ICON, R.drawable.ic_navic)
			.add(Root.COLUMN_FLAGS, Root.FLAG_SUPPORTS_IS_CHILD)
			.add(Root.COLUMN_MIME_TYPES, "${Document.MIME_TYPE_DIR}\naudio/*")
		return cursor
	}

	override fun queryDocument(documentId: String, projection: Array<out String>?): Cursor {
		val node = LibraryDocumentId.parse(documentId)
			?: throw FileNotFoundException("unknown document $documentId")
		val row = runBlocking(Dispatchers.IO) { describe(node) }
			?: throw FileNotFoundException("no row for $documentId")
		return listOf(row).toCursor()
	}

	override fun queryChildDocuments(
		parentDocumentId: String,
		projection: Array<out String>?,
		sortOrder: String?
	): Cursor {
		val rows = runBlocking(Dispatchers.IO) {
			val node = LibraryDocumentId.parse(parentDocumentId) ?: return@runBlocking emptyList()
			children(node)
		}
		return rows.toCursor()
	}

	override fun isChildDocument(parentDocumentId: String, documentId: String): Boolean =
		LibraryDocumentId.isDescendant(parentDocumentId, documentId)

	override fun openDocument(
		documentId: String,
		mode: String,
		signal: CancellationSignal?
	): ParcelFileDescriptor {
		if (mode != "r") throw FileNotFoundException("$documentId is read-only")

		val entry = LibraryDocumentId.parse(documentId) as? LibraryDocumentId.Node.Entry
		if (entry == null || entry.kind != LibraryDocumentId.SONG) {
			throw FileNotFoundException("not a track: $documentId")
		}

		return runBlocking(Dispatchers.IO) { openTrack(entry, signal) }
	}

	override fun openDocumentThumbnail(
		documentId: String,
		sizeHint: Point,
		signal: CancellationSignal?
	): AssetFileDescriptor? {
		val entry = LibraryDocumentId.parse(documentId) as? LibraryDocumentId.Node.Entry
			?: return null
		val coverId = runBlocking(Dispatchers.IO) {
			val daos = daosFor(entry.accountId) ?: return@runBlocking null
			when (entry.kind) {
				LibraryDocumentId.SONG -> daos.songDao.getSongById(entry.id)?.coverArtId
				LibraryDocumentId.ALBUM -> daos.albumDao.getAlbumEntityById(entry.id)?.coverArtId
				LibraryDocumentId.ARTIST -> daos.artistDao.getArtistById(entry.id)?.coverArtId
				else -> null
			}
		} ?: return null

		val file = coverArtCache.file(coverId) ?: return null
		val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
		return AssetFileDescriptor(descriptor, 0, file.length())
	}

	private suspend fun describe(node: LibraryDocumentId.Node): EntryRow? = when (node) {
		LibraryDocumentId.Node.Root -> EntryRow(
			LibraryDocumentId.ROOT,
			appContext().getString(R.string.app_name),
			Document.MIME_TYPE_DIR
		)

		LibraryDocumentId.Node.Accounts -> accountsRow()

		is LibraryDocumentId.Node.Account -> account(node.accountId)?.let(::accountRow)

		is LibraryDocumentId.Node.Section -> sectionRow(node.accountId, node.section)

		is LibraryDocumentId.Node.Entry -> entryRow(node)
	}

	private suspend fun children(node: LibraryDocumentId.Node): List<EntryRow> = when (node) {
		LibraryDocumentId.Node.Root -> listOf(accountsRow())

		LibraryDocumentId.Node.Accounts -> accountStore.accounts.value.map(::accountRow)

		is LibraryDocumentId.Node.Account ->
			LibraryDocumentId.sections.map { sectionRow(node.accountId, it) }

		is LibraryDocumentId.Node.Section -> sectionChildren(node)

		is LibraryDocumentId.Node.Entry -> entryChildren(node)
	}

	private suspend fun sectionChildren(node: LibraryDocumentId.Node.Section): List<EntryRow> {
		val daos = daosFor(node.accountId) ?: return emptyList()
		val accountId = node.accountId

		return when (node.section) {
			LibraryDocumentId.ARTISTS -> pages { limit, offset ->
				daos.artistDao.getArtistsPage(limit, offset)
			}.map { artistRow(accountId, it) }

			LibraryDocumentId.ALBUMS -> pages { limit, offset ->
				daos.albumDao.getAlbumsPage(limit, offset)
			}.map { albumRow(accountId, it) }

			LibraryDocumentId.PLAYLISTS -> pages { limit, offset ->
				daos.playlistDao.getPlaylistsPage(limit, offset)
			}.map { playlistRow(accountId, it) }

			LibraryDocumentId.SONGS -> pages { limit, offset ->
				daos.songDao.getSongsPage(limit, offset)
			}.map { songRow(accountId, it) }

			else -> emptyList()
		}
	}

	private suspend fun entryChildren(node: LibraryDocumentId.Node.Entry): List<EntryRow> {
		val daos = daosFor(node.accountId) ?: return emptyList()
		val accountId = node.accountId

		return when (node.kind) {
			LibraryDocumentId.ARTIST -> pages { limit, offset ->
				daos.albumDao.getAlbumsByArtistId(node.id, limit, offset)
			}.map { albumRow(accountId, it) }

			LibraryDocumentId.ALBUM -> pages { limit, offset ->
				daos.songDao.getAlbumSongs(node.id, limit, offset)
			}.map { songRow(accountId, it) }

			LibraryDocumentId.PLAYLIST -> pages { limit, offset ->
				daos.playlistDao.getPlaylistSongs(node.id, limit, offset)
			}.map { songRow(accountId, it) }

			else -> emptyList()
		}
	}

	private suspend fun entryRow(node: LibraryDocumentId.Node.Entry): EntryRow? {
		val daos = daosFor(node.accountId) ?: return null

		return when (node.kind) {
			LibraryDocumentId.ARTIST ->
				daos.artistDao.getArtistById(node.id)?.let { artistRow(node.accountId, it) }

			LibraryDocumentId.ALBUM ->
				daos.albumDao.getAlbumEntityById(node.id)?.let { albumRow(node.accountId, it) }

			LibraryDocumentId.PLAYLIST ->
				daos.playlistDao.getPlaylistEntityById(node.id)?.let { playlistRow(node.accountId, it) }

			LibraryDocumentId.SONG ->
				daos.songDao.getSongById(node.id)?.let { songRow(node.accountId, it) }

			else -> null
		}
	}

	private suspend fun openTrack(
		entry: LibraryDocumentId.Node.Entry,
		signal: CancellationSignal?
	): ParcelFileDescriptor {
		val daos = daosFor(entry.accountId)
			?: throw FileNotFoundException("no cache for ${entry.accountId}")

		val downloaded = daos.downloadDao.getDownloadById(entry.id)
			?.takeIf { it.status == DownloadStatus.DOWNLOADED }
			?.filePath
			?.let(::File)
		if (downloaded != null && downloaded.isFile) {
			return ParcelFileDescriptor.open(downloaded, ParcelFileDescriptor.MODE_READ_ONLY)
		}

		val song = daos.songDao.getSongById(entry.id)
			?: throw FileNotFoundException("no track ${entry.id}")

		val account = account(entry.accountId)
		if (account?.serverType == ServerType.LOCAL) {
			localFile(song.filePath)?.let {
				return ParcelFileDescriptor.open(it, ParcelFileDescriptor.MODE_READ_ONLY)
			}
			val uri = song.filePath?.takeIf { it.isNotBlank() }?.let(Uri::parse)
				?: throw FileNotFoundException("no path for ${entry.id}")
			return appContext().contentResolver.openFileDescriptor(uri, "r")
				?: throw FileNotFoundException("cannot open $uri")
		}

		val cached = cacheTrack(entry, account, song, signal)
		return ParcelFileDescriptor.open(cached, ParcelFileDescriptor.MODE_READ_ONLY)
	}

	private suspend fun cacheTrack(
		entry: LibraryDocumentId.Node.Entry,
		account: Account?,
		song: SongEntity,
		signal: CancellationSignal?
	): File {
		val target = trackCache.fileFor(entry.accountId, song.songId, song.fileExtension)
		if (target.isFile && target.length() > 0) return target

		return materializeLock.withLock {
			if (target.isFile && target.length() > 0) return@withLock target

			writeCache(target, openRemote(entry.accountId, account, song), signal)
			trackCache.prune(keep = target)
			target
		}
	}

	private fun writeCache(target: File, source: InputStream, signal: CancellationSignal?) {
		val temp = File(target.parentFile, "${target.name}.part")
		try {
			target.parentFile?.mkdirs()
			source.use { input ->
				temp.outputStream().use { output ->
					val buffer = ByteArray(COPY_BUFFER)
					while (true) {
						if (signal?.isCanceled == true) {
							throw FileNotFoundException("open was cancelled")
						}
						val read = input.read(buffer)
						if (read < 0) break
						output.write(buffer, 0, read)
					}
				}
			}
			if (!temp.renameTo(target)) throw IOException("could not cache ${target.name}")
		} catch (e: Exception) {
			temp.delete()
			throw e
		}
	}

	private suspend fun openRemote(
		accountId: String,
		account: Account?,
		song: SongEntity
	): InputStream {
		val provider = if (accountId == accountStore.activeAccountId) {
			sessionManager.provider
		} else {
			val authorization = account?.authorization()
				?: throw FileNotFoundException("no credentials for $accountId")
			providerFactory.create(account.baseUrl, authorization)
		}

		val stream = provider.getPlaybackStream(
			id = song.songId,
			bitrateKbps = 0,
			format = null,
			skipTranscodeDecisions = true
		)
		return openUrl(stream.url)
	}

	private fun openUrl(url: String): InputStream {
		val uri = Uri.parse(url)
		if (uri.scheme != "http" && uri.scheme != "https") {
			return appContext().contentResolver.openInputStream(uri)
				?: throw FileNotFoundException("cannot open $url")
		}

		val response = okHttpClient
			.newCall(Request.Builder().url(url).get().build())
			.execute()
		if (!response.isSuccessful) {
			response.close()
			throw FileNotFoundException("server returned HTTP ${response.code} for $url")
		}
		val mediaType = response.body.contentType()
		if (mediaType?.type == "application" && mediaType.subtype == "json") {
			response.close()
			throw FileNotFoundException("server returned json for $url")
		}
		return response.body.byteStream()
	}

	private fun localFile(path: String?): File? {
		if (path.isNullOrBlank()) return null
		val file = when {
			path.startsWith("/") -> File(path)
			path.startsWith("file://") -> Uri.parse(path).path?.let(::File) ?: return null
			else -> return null
		}
		return file.takeIf { it.isFile }
	}

	private fun accountsRow() = EntryRow(
		LibraryDocumentId.ACCOUNTS,
		appContext().getString(R.string.title_saved_accounts),
		Document.MIME_TYPE_DIR
	)

	private fun accountRow(account: Account) = EntryRow(
		documentId = LibraryDocumentId.account(account.id),
		displayName = account.label(),
		mimeType = Document.MIME_TYPE_DIR,
		summary = account.baseUrl.takeIf {
			account.serverType != ServerType.LOCAL && it.isNotBlank()
		}
	)

	private fun sectionRow(accountId: String, section: String) = EntryRow(
		documentId = LibraryDocumentId.section(accountId, section),
		displayName = appContext().getString(sectionTitle(section)),
		mimeType = Document.MIME_TYPE_DIR
	)

	private fun artistRow(accountId: String, artist: ArtistEntity) = EntryRow(
		documentId = LibraryDocumentId.entry(accountId, LibraryDocumentId.ARTIST, artist.artistId),
		displayName = artist.name,
		mimeType = Document.MIME_TYPE_DIR,
		thumbnail = artist.coverArtId != null
	)

	private fun albumRow(accountId: String, album: AlbumEntity) = EntryRow(
		documentId = LibraryDocumentId.entry(accountId, LibraryDocumentId.ALBUM, album.albumId),
		displayName = album.name ?: unknown(),
		mimeType = Document.MIME_TYPE_DIR,
		summary = album.artistName,
		thumbnail = album.coverArtId != null
	)

	private fun playlistRow(accountId: String, playlist: PlaylistEntity) = EntryRow(
		documentId = LibraryDocumentId.entry(accountId, LibraryDocumentId.PLAYLIST, playlist.playlistId),
		displayName = playlist.name ?: unknown(),
		mimeType = Document.MIME_TYPE_DIR,
		thumbnail = playlist.coverArtId != null
	)

	private fun songRow(accountId: String, song: SongEntity) = EntryRow(
		documentId = LibraryDocumentId.entry(accountId, LibraryDocumentId.SONG, song.songId),
		displayName = song.documentName(),
		mimeType = song.documentMimeType(),
		size = song.fileSize,
		lastModified = song.addedAt?.toEpochMilliseconds() ?: 0L,
		summary = song.artistName,
		thumbnail = song.coverArtId != null
	)

	private fun SongEntity.documentName(): String {
		val extension = fileExtension?.trim()?.trimStart('.')?.takeIf { it.isNotBlank() } ?: "bin"
		val title = title.replace('/', '_').ifBlank { unknown() }
		val name = trackNumber?.let { String.format(Locale.ROOT, "%02d %s", it, title) } ?: title
		return "$name.$extension"
	}

	private fun SongEntity.documentMimeType(): String =
		mimeType?.takeIf { it.contains('/') }
			?: fileExtension
				?.trim()
				?.trimStart('.')
				?.lowercase(Locale.ROOT)
				?.let { MimeTypeMap.getSingleton().getMimeTypeFromExtension(it) }
			?: "audio/mpeg"

	private fun sectionTitle(section: String) = when (section) {
		LibraryDocumentId.ARTISTS -> R.string.title_artists
		LibraryDocumentId.ALBUMS -> R.string.title_albums
		LibraryDocumentId.PLAYLISTS -> R.string.title_playlists
		else -> R.string.title_songs
	}

	private fun unknown() = appContext().getString(R.string.info_unknown)

	private fun Account.label(): String = when {
		serverType == ServerType.LOCAL -> appContext().getString(R.string.subtitle_local_library)
		else -> {
			val host = baseUrl.substringAfter("://", baseUrl).substringBefore('/').ifBlank { baseUrl }
			username?.takeIf { it.isNotBlank() }?.let { "$it@$host" } ?: host
		}
	}

	private fun account(accountId: String): Account? =
		accountStore.accounts.value.firstOrNull { it.id == accountId }

	private suspend fun daosFor(accountId: String): LibraryDaos? {
		if (accountId == accountStore.activeAccountId) return activeDaos

		synchronized(databaseLock) {
			if (databases.containsKey(accountId)) return databases[accountId]
		}

		val daos = openForeign(accountId)
		synchronized(databaseLock) { databases[accountId] = daos }
		return daos
	}

	private suspend fun openForeign(accountId: String): LibraryDaos? {
		val context = appContext()
		if (!cacheDatabaseFile(context, accountId).exists()) return null

		var opened: CacheDatabase? = null
		return runCatching {
			val database = openCacheDatabase(context, accountId, destructiveFallback = false)
			opened = database
			database.albumDao().getAlbumCount()
			database.toDaos()
		}.onFailure {
			Logger.e(TAG, "could not open the cache for $accountId", it)
			runCatching { opened?.close() }
		}.getOrNull()
	}

	private fun CacheDatabase.toDaos() =
		LibraryDaos(songDao(), albumDao(), artistDao(), playlistDao(), downloadDao())

	private suspend fun <T> pages(fetch: suspend (limit: Int, offset: Int) -> List<T>): List<T> {
		val result = ArrayList<T>()
		while (true) {
			val page = fetch(PAGE_SIZE, result.size)
			result += page
			if (page.size < PAGE_SIZE) return result
		}
	}

	private fun List<EntryRow>.toCursor(): Cursor {
		val cursor = MatrixCursor(DOCUMENT_COLUMNS)
		forEach { row ->
			cursor.newRow()
				.add(Document.COLUMN_DOCUMENT_ID, row.documentId)
				.add(Document.COLUMN_DISPLAY_NAME, row.displayName)
				.add(Document.COLUMN_MIME_TYPE, row.mimeType)
				.add(Document.COLUMN_SIZE, row.size)
				.add(Document.COLUMN_LAST_MODIFIED, row.lastModified)
				.add(
					Document.COLUMN_FLAGS,
					if (row.thumbnail) Document.FLAG_SUPPORTS_THUMBNAIL else 0
				)
				.add(Document.COLUMN_SUMMARY, row.summary)
		}
		return cursor
	}

	private fun appContext() = checkNotNull(context)
}
