/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.domain.manager.session

import android.content.Context
import android.util.AtomicFile
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.await
import androidx.work.workDataOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import paige.navic.core.common.util.Logger
import paige.navic.database.dao.DownloadDao
import paige.navic.database.dao.SongDao
import paige.navic.database.entity.DownloadEntity
import paige.navic.database.entity.DownloadStatus
import paige.navic.domain.download.DownloadProgress
import paige.navic.domain.download.DownloadingSong
import paige.navic.domain.manager.runtime.NotificationIds
import paige.navic.domain.manager.runtime.NotificationManager
import paige.navic.domain.manager.runtime.StorageManager
import paige.navic.domain.manager.runtime.StorageOperationState
import paige.navic.domain.manager.session.connectivity.ReachabilityFlow
import paige.navic.domain.model.settings.DownloadStorage
import paige.navic.domain.work.DownloadMigrationWorker
import paige.navic.domain.work.DownloadWorker
import paige.navic.domain.work.WorkKeys
import paige.navic.domain.work.WorkNames
import paige.navic.preferences.PreferenceManager
import java.io.File
import java.io.FileNotFoundException
import java.util.concurrent.TimeUnit

class DownloadManager(
	private val downloadDao: DownloadDao,
	private val songDao: SongDao,
	private val storageManager: StorageManager,
	private val notificationManager: NotificationManager,
	private val sessionManager: SessionManager,
	private val preferenceManager: PreferenceManager,
	downloadProgress: DownloadProgress,
	context: Context,
	private val reachability: ReachabilityFlow
) : DownloadState {
	private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
	private val workManager = WorkManager.getInstance(context)

	val allDownloads = downloadDao.getAllDownloads().map { it.toImmutableList() }
	val progressBySong: StateFlow<Map<String, DownloadingSong>> = downloadProgress.progress
	val downloadCount = downloadDao.getDownloadsCount()
	val downloadSize = downloadDao.getDownloadedFilePathsFlow().map { paths ->
		paths.sumOf { storageManager.getFileSize(it) }
	}.flowOn(Dispatchers.IO)

	override val downloadedSongs: StateFlow<Map<String, String>>
		field = MutableStateFlow(emptyMap())

	// downloads fetched through a transcode quality; a null isOriginal is treated as unknown
	override val transcodedDownloads: StateFlow<Set<String>>
		field = MutableStateFlow(emptySet())

	val unavailableSongs: StateFlow<Set<String>>
		field = MutableStateFlow(emptySet())

	val isDownloadingLibrary: StateFlow<Boolean>
		field = MutableStateFlow(false)

	val libraryDownloadProgress: StateFlow<Float>
		field = MutableStateFlow(0f)

	private val jsonFile = File(context.filesDir, "downloads_index_${sessionManager.activeAccountId ?: "anonymous"}.json")
	private val atomicIndex = AtomicFile(jsonFile)
	private val json = Json { ignoreUnknownKeys = true }
	private var recoveryFailed = false

	private fun saveDownloadsJson(downloads: List<DownloadEntity>) {
		if (recoveryFailed) return
		try {
			val completed = downloads.filter { it.status == DownloadStatus.DOWNLOADED }
			val bytes = json.encodeToString(completed).toByteArray(Charsets.UTF_8)
			val out = atomicIndex.startWrite()
			try {
				out.write(bytes)
				atomicIndex.finishWrite(out)
			} catch (e: Exception) {
				atomicIndex.failWrite(out)
				Logger.w("DownloadManager", "Failed to save downloads json index", e)
			}
		} catch (e: Exception) {
			Logger.w("DownloadManager", "Failed to serialize downloads json index", e)
		}
	}

	private suspend fun recoverDownloadsFromJson(): Boolean {
		return try {
			val bytes = atomicIndex.openRead().use { it.readBytes() }
			val text = String(bytes, Charsets.UTF_8)
			if (text.isBlank()) return true

			val savedDownloads = json.decodeFromString<List<DownloadEntity>>(text)
			val existingIds = downloadDao.getDownloadsByStatus(DownloadStatus.DOWNLOADED).map { it.songId }.toSet()
			val toRestore = savedDownloads.filter { it.songId !in existingIds }
			if (toRestore.isNotEmpty()) {
				downloadDao.insertDownloads(toRestore)
				Logger.i("DownloadManager", "Recovered ${toRestore.size} downloads from JSON index")
			}
			true
		} catch (_: FileNotFoundException) {
			true
		} catch (e: SerializationException) {
			Logger.w("DownloadManager", "Corrupt downloads index", e)
			try {
				val corruptFile = File("${jsonFile.path}.corrupt")
				if (corruptFile.exists()) corruptFile.delete()
				jsonFile.renameTo(corruptFile)
			} catch (ex: Exception) {
				Logger.w("DownloadManager", "Failed to rename corrupt index file", ex)
			}
			true
		} catch (e: Exception) {
			if (e is CancellationException) throw e
			Logger.w("DownloadManager", "Recovery failed, keeping index", e)
			false
		}
	}

	init {
		scope.launch {
			val recoveredSuccessfully = recoverDownloadsFromJson()
			if (!recoveredSuccessfully) {
				recoveryFailed = true
				Logger.w("DownloadManager", "JSON index recovery failed; disabling JSON index saves for session")
			}

			downloadDao.getDownloadedEntitiesFlow().collectLatest { downloads ->
				downloadedSongs.value = downloads
					.associate { it.songId to it.filePath!! }
				transcodedDownloads.value = downloads
					.filter { it.isOriginal == false }
					.mapTo(mutableSetOf()) { it.songId }
				unavailableSongs.value = downloads
					.filter { it.filePath?.let { path -> !File(path).exists() } == true }
					.map { it.songId }
					.toSet()

				saveDownloadsJson(downloads)

				if (downloadDao.getDownloadsByStatus(DownloadStatus.DOWNLOADING).isEmpty()) {
					storageManager.clearTempDownloads()
				}
			}
		}

		scope.launch {
			workManager.getWorkInfosForUniqueWorkFlow(WorkNames.DOWNLOAD_QUEUE)
				.collectLatest { infos ->
					val running = infos.lastOrNull { it.state == WorkInfo.State.RUNNING }
					val pending = infos.any {
						it.state == WorkInfo.State.ENQUEUED ||
							it.state == WorkInfo.State.BLOCKED
					}

					if (running != null) {
						libraryDownloadProgress.value = running.progress
							.getFloat(WorkKeys.PROGRESS, 0f)
					} else if (!pending && infos.isNotEmpty()) {
						isDownloadingLibrary.value = false
						libraryDownloadProgress.value = 0f
					}
				}
		}

		scope.launch {
			sessionManager.sessionState
				.filterIsInstance<SessionState.Authenticated>()
				.collect {
					if (downloadDao.getDownloadsByStatus(DownloadStatus.DOWNLOADING).isNotEmpty()) {
						enqueueWorker()
					}
				}
		}

		scope.launch {
			reachability.isReachable.collect { reachable ->
				if (reachable) {
					if (downloadDao.getDownloadsByStatus(DownloadStatus.DOWNLOADING).isNotEmpty()) {
						enqueueWorker()
					}
				} else {
					isDownloadingLibrary.value = false
					libraryDownloadProgress.value = 0f
					workManager.cancelUniqueWork(WorkNames.DOWNLOAD_QUEUE).await()
				}
			}
		}
	}

	override suspend fun getDownloadedFilePath(songId: String): String? {
		return downloadDao.getDownloadById(songId)?.filePath?.takeIf { File(it).exists() }
	}

	override suspend fun awaitLoaded() {
		allDownloads.first()
	}

	override fun getCoverArtFile(coverArtId: String): File? {
		return storageManager.getCoverArtFile(coverArtId)
	}

	fun downloadSong(songId: String) {
		scope.launch {
			enqueueSongs(listOf(songId))
		}
	}

	suspend fun downloadCollection(collection: List<String>) {
		enqueueSongs(collection)
	}

	fun downloadEntireLibrary() {
		if (isDownloadingLibrary.value) return
		if (!reachability.isReachable.value) return

		isDownloadingLibrary.value = true
		libraryDownloadProgress.value = 0f

		scope.launch {
			try {
				val ids = songDao.getAllSongIds()

				if (ids.isEmpty()) {
					isDownloadingLibrary.value = false
					libraryDownloadProgress.value = 1f
					return@launch
				}

				if (enqueueSongs(ids) == 0) {
					isDownloadingLibrary.value = false
					libraryDownloadProgress.value = 1f
				}
			} catch (e: Exception) {
				Logger.e("DownloadManager", "Failed to queue library download", e)
				isDownloadingLibrary.value = false
				libraryDownloadProgress.value = 0f
			}
		}
	}

	private suspend fun enqueueSongs(songIds: List<String>): Int {
		if (songIds.isEmpty()) return 0

		val existing = downloadDao.getActiveOrCompletedDownloadIds(songIds).toSet()

		val newIds = songIds
			.distinct()
			.filter { it !in existing }

		if (newIds.isEmpty()) return 0

		downloadDao.insertDownloads(
			newIds.map { DownloadEntity(it, DownloadStatus.DOWNLOADING, 0f) }
		)

		enqueueWorker()
		return newIds.size
	}

	private fun enqueueWorker() {
		if (!reachability.isReachable.value) return
		val networkType = if (preferenceManager.pauseDownloadsOnMetered) {
			NetworkType.UNMETERED
		} else {
			NetworkType.CONNECTED
		}
		val request = OneTimeWorkRequestBuilder<DownloadWorker>()
			.setConstraints(
				Constraints.Builder()
					.setRequiredNetworkType(networkType)
					.build()
			)
			.setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
			.addTag(WorkNames.DOWNLOAD_TAG)
			.build()

		workManager.enqueueUniqueWork(
			WorkNames.DOWNLOAD_QUEUE,
			ExistingWorkPolicy.APPEND_OR_REPLACE,
			request
		)
	}

	fun applyDownloadConstraint() {
		scope.launch {
			if (downloadDao.getDownloadsByStatus(DownloadStatus.DOWNLOADING)
					.isEmpty()
			) return@launch

			workManager.cancelUniqueWork(WorkNames.DOWNLOAD_QUEUE).await()
			enqueueWorker()
		}
	}

	fun cancelAllActiveDownloads() {
		scope.launch {
			cancelAllActiveDownloadsAndWait()
		}
	}

	suspend fun cancelAllActiveDownloadsAndWait() {
		isDownloadingLibrary.value = false
		libraryDownloadProgress.value = 0f
		cancelActiveDownloadsInternal()
	}

	private suspend fun cancelActiveDownloadsInternal() {
		workManager.cancelUniqueWork(WorkNames.DOWNLOAD_QUEUE).await()
		downloadDao.deleteDownloadsByStatus(DownloadStatus.DOWNLOADING)
		storageManager.clearTempDownloads()
		notificationManager.cancelNotification(NotificationIds.DOWNLOAD_LIBRARY)
	}

	fun cancelDownload(songId: String) {
		scope.launch {
			val existing = downloadDao.getDownloadById(songId) ?: return@launch

			when (existing.status) {
				DownloadStatus.DOWNLOADING -> downloadDao.deleteDownload(songId)

				DownloadStatus.FAILED -> {
					downloadDao.deleteDownload(songId)
					storageManager.deleteSongFiles(songId)
				}

				else -> Unit
			}
		}
	}

	fun cancelCollectionDownload(songIds: Collection<String>) {
		songIds.forEach { songId ->
			cancelDownload(songId)
		}
	}

	fun deleteDownload(songId: String) {
		scope.launch {
			val existing = downloadDao.getDownloadById(songId)
			val coverArtId = songDao.getSongById(songId)?.coverArtId
			downloadDao.deleteDownload(songId)

			val filePath = existing?.filePath
			if (filePath != null) {
				storageManager.deleteFile(filePath)
				storageManager.deleteTempFile(filePath)
			} else {
				storageManager.deleteSongFiles(songId)
			}

			if (existing != null && coverArtId != null &&
				downloadDao.countDownloadedSongsWithCoverArt(coverArtId) == 0
			) {
				storageManager.deleteCoverArt(coverArtId)
			}
		}
	}

	fun deleteDownloadedCollection(songIds: Collection<String>) {
		songIds.forEach { songId ->
			deleteDownload(songId)
		}
	}

	fun getCollectionDownloadStatus(songIds: List<String>): Flow<DownloadStatus> {
		if (songIds.isEmpty()) return flowOf(DownloadStatus.NOT_DOWNLOADED)
		val distinctIds = songIds.distinct()
		return downloadDao.getDownloadsForSongsFlow(distinctIds).map { collectionDownloads ->
			when {
				collectionDownloads.isEmpty() -> DownloadStatus.NOT_DOWNLOADED
				collectionDownloads.any {
					it.status == DownloadStatus.DOWNLOADING
				} -> DownloadStatus.DOWNLOADING

				collectionDownloads.any { it.status == DownloadStatus.FAILED } ->
					DownloadStatus.FAILED

				(collectionDownloads.size == distinctIds.size &&
					collectionDownloads.all { it.status == DownloadStatus.DOWNLOADED })
					-> DownloadStatus.DOWNLOADED

				else -> DownloadStatus.NOT_DOWNLOADED
			}
		}
	}

	fun clearAllDownloads() {
		isDownloadingLibrary.value = false
		libraryDownloadProgress.value = 0f
		scope.launch {
			cancelActiveDownloadsInternal()
			storageManager.clearCoverArts()
			downloadDao.clearAllDownloads()
			storageManager.clearDownloads().collect {
				Logger.i("DownloadManager", "$it")
			}
		}
	}

	fun clearAllDownloadsFlow(): Flow<StorageOperationState> {
		isDownloadingLibrary.value = false
		libraryDownloadProgress.value = 0f
		scope.launch {
			cancelActiveDownloadsInternal()
			storageManager.clearCoverArts()
			downloadDao.clearAllDownloads()
		}
		return storageManager.clearDownloads()
	}

	suspend fun clearCachedCoverArts() {
		storageManager.clearCachedCoverArts(downloadDao.getDownloadedCoverArtIds())
	}

	fun migrateDownloads(target: DownloadStorage) {
		scope.launch {
			val request = OneTimeWorkRequestBuilder<DownloadMigrationWorker>()
				.setInputData(workDataOf(WorkKeys.STORAGE to target.name))
				.addTag(WorkNames.DOWNLOAD_TAG)
				.build()

			workManager.enqueueUniqueWork(
				WorkNames.DOWNLOAD_MIGRATION,
				ExistingWorkPolicy.REPLACE,
				request
			)

			Logger.i("DownloadManager", "started download migration to $target")
		}
	}
}
