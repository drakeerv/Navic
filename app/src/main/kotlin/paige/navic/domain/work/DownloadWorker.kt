/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.domain.work

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
import android.os.Build
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import paige.navic.R
import paige.navic.core.common.util.Logger
import paige.navic.core.common.util.text.toFileSize
import paige.navic.database.dao.DownloadDao
import paige.navic.database.entity.DownloadEntity
import paige.navic.database.entity.DownloadStatus
import paige.navic.domain.download.DownloadCancelReceiver
import paige.navic.domain.download.DownloadCancelledException
import paige.navic.domain.download.DownloadProcessor
import paige.navic.domain.download.DownloadProgress
import paige.navic.domain.manager.runtime.NotificationIds
import paige.navic.domain.manager.runtime.NotificationManager
import kotlin.time.Duration.Companion.seconds

class DownloadWorker(
	context: Context,
	params: WorkerParameters,
	private val downloadProcessor: DownloadProcessor,
	private val downloadDao: DownloadDao,
	private val notificationManager: NotificationManager,
	private val downloadProgress: DownloadProgress
) : CoroutineWorker(context, params) {
	private val concurrency = 4
	private val progressMutex = Mutex()

	override suspend fun doWork(): Result {
		return try {
			var downloaded = 0
			var failed = 0

			while (true) {
				val queued = downloadDao.getDownloadsByStatus(DownloadStatus.DOWNLOADING)
				if (queued.isEmpty()) break

				val batch = processBatch(queued)

				downloaded += batch.first
				failed += batch.second
			}

			Logger.i(
				"DownloadWorker",
				"download queue finished: $downloaded downloaded, $failed failed"
			)
			Result.success()
		} catch (e: CancellationException) {
			throw e
		} catch (e: Exception) {
			Logger.e("DownloadWorker", "download queue failed", e)
			if (runAttemptCount < 3) {
				Result.retry()
			} else {
				try {
					downloadDao.getDownloadsByStatus(DownloadStatus.DOWNLOADING)
						.forEach { download ->
							downloadDao.insertDownload(
								DownloadEntity(
									download.songId,
									DownloadStatus.FAILED,
									0f
								)
							)
						}
				} catch (e: CancellationException) {
					throw e
				} catch (e: Exception) {
					Logger.e("DownloadWorker", "could not mark queued downloads failed", e)
				}

				Result.failure()
			}
		}
	}

	private suspend fun processBatch(
		queued: List<DownloadEntity>
	): Pair<Int, Int> {
		val total = queued.size
		var completed = 0
		var failed = 0

		setForeground(createForegroundInfo(0, total))

		val queue = Channel<DownloadEntity>(Channel.UNLIMITED)
		queued.forEach { queue.trySend(it) }
		queue.close()

		coroutineScope {
			val workers = List(concurrency) {
				launch {
					for ((songId) in queue) {
						try {
							downloadProcessor.download(songId)

							progressMutex.withLock {
								completed++
								updateForeground(completed, total)
							}
						} catch (_: DownloadCancelledException) {
							progressMutex.withLock {
								completed++
								updateForeground(completed, total)
							}
						} catch (e: CancellationException) {
							throw e
						} catch (e: Exception) {
							Logger.e(
								"DownloadWorker",
								"failed to download $songId",
								e
							)

							val current = downloadDao.getDownloadById(songId)
							val markedFailed = current?.status == DownloadStatus.DOWNLOADING

							if (markedFailed) {
								downloadDao.insertDownload(
									DownloadEntity(
										songId,
										DownloadStatus.FAILED,
										0f
									)
								)
							}

							progressMutex.withLock {
								completed++
								if (markedFailed) failed++
								updateForeground(completed, total)
							}
						}
					}
				}
			}

			// keep the notification showing what's actually downloading right now
			val ticker = launch {
				while (true) {
					delay(2.seconds)
					progressMutex.withLock {
						updateForeground(completed, total)
					}
				}
			}

			try {
				workers.joinAll()
			} finally {
				ticker.cancelAndJoin()
			}
		}

		return completed to failed
	}

	private suspend fun updateForeground(completed: Int, total: Int) {
		if (total <= 0) return

		setProgress(
			workDataOf(
				WorkKeys.COMPLETED to completed,
				WorkKeys.TOTAL to total,
				WorkKeys.PROGRESS to batchProgress(completed, total)
			)
		)
		setForeground(createForegroundInfo(completed, total))
	}

	private fun batchProgress(completed: Int, total: Int): Float {
		if (total <= 0) return 0f

		// include the in-flight tracks so the bar moves between completed songs
		val inFlight = downloadProgress.progress.value.values
			.sumOf { (it.percent ?: 0f).toDouble() }

		return ((completed + inFlight) / total).toFloat().coerceIn(0f, 1f)
	}

	private fun createForegroundInfo(completed: Int, total: Int): ForegroundInfo {
		val progress = batchProgress(completed, total)
		val active = downloadProgress.progress.value.values.toList()
		val title = if (total > 0) {
			val songs = applicationContext.resources.getQuantityString(
				R.plurals.count_songs,
				total,
				total
			)
			applicationContext.getString(R.string.title_downloading_songs, songs)
		} else {
			applicationContext.getString(R.string.info_status_downloading)
		}
		val message = when {
			active.isNotEmpty() -> active.first().label
			total <= 0 -> title
			else -> "$completed / $total"
		}
		val bigText = buildString {
			append("$completed / $total")
			active.take(3).forEach { song ->
				append('\n').append(song.label)
				val total = song.totalBytes
				if (total != null) {
					append(" · ")
					if (song.bytes > 0) {
						append(song.bytes.toFileSize()).append(" / ")
					}
					// the total is a server side estimate for transcodes
					if (song.estimated) append('~')
					append(total.toFileSize())
				} else if (song.bytes > 0) {
					append(" · ").append(song.bytes.toFileSize())
				}
			}
		}
		val cancelIntent = PendingIntent.getBroadcast(
			applicationContext,
			0,
			Intent(applicationContext, DownloadCancelReceiver::class.java)
				.setAction(DownloadCancelReceiver.ACTION_CANCEL_DOWNLOADS),
			PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
		)

		val notification = notificationManager.createProgressNotification(
			id = NotificationIds.DOWNLOAD_LIBRARY,
			title = if (progress > 0f) "$title (${(progress * 100).toInt()}%)" else title,
			message = message,
			progress = progress,
			indeterminate = total <= 0,
			bigText = bigText,
			cancelIntent = cancelIntent
		)

		return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
			ForegroundInfo(
				NotificationIds.DOWNLOAD_LIBRARY,
				notification,
				FOREGROUND_SERVICE_TYPE_DATA_SYNC
			)
		} else {
			ForegroundInfo(NotificationIds.DOWNLOAD_LIBRARY, notification)
		}
	}

	override suspend fun getForegroundInfo(): ForegroundInfo {
		val total = downloadDao.countDownloadsByStatus(DownloadStatus.DOWNLOADING)
		return createForegroundInfo(0, total)
	}
}
