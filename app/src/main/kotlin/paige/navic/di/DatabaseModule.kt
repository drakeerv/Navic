/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.di

import android.content.Context
import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import org.koin.android.ext.koin.androidApplication
import org.koin.dsl.module
import kotlinx.coroutines.runBlocking
import paige.navic.core.common.util.Logger
import paige.navic.database.CACHE_FORMAT_VERSION
import paige.navic.database.CacheDatabase
import paige.navic.database.ROOM_DATABASE_VERSION
import paige.navic.database.entity.DownloadEntity
import paige.navic.database.entity.DownloadStatus
import paige.navic.domain.manager.session.account.AccountStore
import paige.navic.preferences.AccountSettings
import java.io.File

private const val ANONYMOUS_ACCOUNT = "anonymous"

private fun databaseName(accountId: String) = "cache_$accountId.db"

internal fun cacheDatabaseFile(context: Context, accountId: String?) =
	context.getDatabasePath(databaseName(accountId ?: ANONYMOUS_ACCOUNT))

internal fun openCacheDatabase(
	context: Context,
	accountId: String?,
	destructiveFallback: Boolean
): CacheDatabase {
	val builder = Room
		.databaseBuilder<CacheDatabase>(context, cacheDatabaseFile(context, accountId).absolutePath)
		.setDriver(BundledSQLiteDriver())

	if (destructiveFallback) builder.fallbackToDestructiveMigration(true)

	return builder.build()
}

private fun getDatabaseUserVersion(dbFile: File): Int {
	if (!dbFile.exists()) return 0
	return try {
		val driver = BundledSQLiteDriver()
		val connection = driver.open(dbFile.absolutePath)
		connection.use { conn ->
			val statement = conn.prepare("PRAGMA user_version")
			statement.use { stmt ->
				if (stmt.step()) stmt.getLong(0).toInt() else 0
			}
		}
	} catch (_: Exception) {
		0
	}
}

private fun moveDatabase(from: File, to: File) {
	listOf("-wal", "-shm", "-journal", "").forEach { suffix ->
		val source = File(from.path + suffix)
		if (source.exists()) check(source.renameTo(File(to.path + suffix)))
	}
}

private fun readDownloads(file: File): List<DownloadEntity> {
	if (!file.exists()) return emptyList()

	val driver = BundledSQLiteDriver()
	val connection = driver.open(file.absolutePath)
	return connection.use { conn ->
		val statement = conn.prepare(
			"SELECT songId, status, progress, filePath, fileSize, isOriginal, mimeType FROM DownloadEntity WHERE status = 'DOWNLOADED'"
		)
		statement.use { stmt ->
			val list = mutableListOf<DownloadEntity>()
			while (stmt.step()) {
				val songId = stmt.getText(0)
				val statusName = stmt.getText(1)
				val progress = stmt.getDouble(2).toFloat()
				val filePath = if (stmt.isNull(3)) null else stmt.getText(3)
				val fileSize = if (stmt.isNull(4)) null else stmt.getLong(4)
				val isOriginal = if (stmt.isNull(5)) null else (stmt.getLong(5) != 0L)
				val mimeType = if (stmt.isNull(6)) null else stmt.getText(6)

				val status = runCatching { DownloadStatus.valueOf(statusName) }.getOrDefault(DownloadStatus.DOWNLOADED)

				list.add(
					DownloadEntity(
						songId = songId,
						status = status,
						progress = progress,
						filePath = filePath,
						fileSize = fileSize,
						isOriginal = isOriginal,
						mimeType = mimeType
					)
				)
			}
			list
		}
	}
}

private fun migrateLegacyDatabase(context: Context, legacyAccountId: String) {
	val legacy = context.getDatabasePath("cache.db")
	if (!legacy.exists()) return

	val target = context.getDatabasePath(databaseName(legacyAccountId))
	if (target.exists()) return

	moveDatabase(legacy, target)
}

val databaseModule = module {
	single<CacheDatabase> {
		val context = androidApplication()
		context.deleteDatabase("downloads.db")

		val accountStore: AccountStore = get()
		accountStore.claimDatabaseDeletions().forEach { id ->
			context.deleteDatabase(databaseName(id))
		}

		val accountId = accountStore.activeAccountId ?: ANONYMOUS_ACCOUNT
		migrateLegacyDatabase(context, accountId)

		val accountSettings: AccountSettings = get()
		val dbFile = cacheDatabaseFile(context, accountId)
		val old = File("${dbFile.path}.old")
		val userVersion = getDatabaseUserVersion(dbFile)
		val needsReset = old.exists() ||
			accountSettings.cacheFormatVersion != CACHE_FORMAT_VERSION ||
			(userVersion != 0 && userVersion !in 24..ROOM_DATABASE_VERSION)

		val db = if (needsReset) {
			Logger.w(
				"DatabaseModule",
				"Database reset required (user_version=$userVersion, format=${accountSettings.cacheFormatVersion}), migrating database for ${databaseName(accountId)}"
			)

			if (!old.exists() && dbFile.exists()) {
				moveDatabase(dbFile, old)
			}
			context.deleteDatabase(dbFile.name)

			val backup = runCatching { readDownloads(old) }
			val newDb = openCacheDatabase(context, accountId, destructiveFallback = true)

			backup.onSuccess { downloads ->
				if (downloads.isNotEmpty()) {
					runBlocking { newDb.downloadDao().insertDownloads(downloads) }
					Logger.i("DatabaseModule", "Restored ${downloads.size} downloads after DB reset")
				}
				context.deleteDatabase(old.name)
			}.onFailure { ex ->
				val failedFile = File("${old.path}.failed")
				context.deleteDatabase(failedFile.name)
				moveDatabase(old, failedFile)
				Logger.e("DatabaseModule", "Backup failed, kept ${failedFile.name}", ex)
			}

			accountSettings.cacheFormatVersion = CACHE_FORMAT_VERSION
			accountSettings.lastFullSyncTime = 0
			newDb
		} else {
			openCacheDatabase(context, accountId, destructiveFallback = true)
		}
		db
	}

	single { get<CacheDatabase>().albumDao() }
	single { get<CacheDatabase>().artistDao() }
	single { get<CacheDatabase>().genreDao() }
	single { get<CacheDatabase>().localScanDao() }
	single { get<CacheDatabase>().lyricDao() }
	single { get<CacheDatabase>().pendingScrobbleDao() }
	single { get<CacheDatabase>().playlistDao() }
	single { get<CacheDatabase>().radioDao() }
	single { get<CacheDatabase>().songDao() }
	single { get<CacheDatabase>().syncActionDao() }
	single { get<CacheDatabase>().downloadDao() }
	single { get<CacheDatabase>().feedbackDao() }
}
