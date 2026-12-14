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
import paige.navic.core.common.util.Logger
import paige.navic.database.CACHE_FORMAT_VERSION
import paige.navic.database.CacheDatabase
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

private fun migrateLegacyDatabase(context: Context, legacyAccountId: String) {
	val legacy = context.getDatabasePath("cache.db")
	if (!legacy.exists()) return

	val target = context.getDatabasePath(databaseName(legacyAccountId))
	if (target.exists()) return

	listOf("", "-wal", "-shm", "-journal").forEach { suffix ->
		val source = File(legacy.path + suffix)
		if (source.exists() && !source.renameTo(File(target.path + suffix))) {
			Logger.e("DatabaseModule", "failed to migrate ${source.name}")
		}
	}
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

		val accountSettings: AccountSettings = get()
		if (accountSettings.cacheFormatVersion != CACHE_FORMAT_VERSION) {
			Logger.w("DatabaseModule", "cache format changed, dropping ${databaseName(accountId)}")

			context.deleteDatabase(databaseName(accountId))
			accountSettings.cacheFormatVersion = CACHE_FORMAT_VERSION
			accountSettings.lastFullSyncTime = 0
		}

		openCacheDatabase(context, accountId, destructiveFallback = true)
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
