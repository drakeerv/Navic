/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.domain.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.delay
import paige.navic.core.common.util.Logger
import paige.navic.database.dao.ArtistDao
import paige.navic.domain.manager.session.SessionManager
import paige.navic.domain.manager.session.SessionState
import paige.navic.domain.repository.DbRepository
import paige.navic.preferences.PreferenceManager
import kotlin.time.Duration.Companion.milliseconds

class ArtistMetadataWorker(
	context: Context,
	params: WorkerParameters,
	private val repository: DbRepository,
	private val artistDao: ArtistDao,
	private val sessionManager: SessionManager,
	private val preferenceManager: PreferenceManager
) : CoroutineWorker(context, params) {
	private companion object {
		const val TAG = "ArtistMetadataWorker"
		const val BATCH_SIZE = 100
		const val REQUEST_SPACING_MS = 2_000L
	}

	override suspend fun doWork(): Result {
		if (!preferenceManager.artistMetadataEnabled) return Result.success()
		if (sessionManager.sessionState.value !is SessionState.Authenticated) return Result.success()

		val artists = artistDao.getArtistsNeedingMetadata(BATCH_SIZE)
		if (artists.isEmpty()) return Result.success()

		Logger.i(TAG, "fetching metadata for ${artists.size} artists")

		for ((index, artist) in artists.withIndex()) {
			if (isStopped) return Result.success()
			if (index > 0) delay(REQUEST_SPACING_MS.milliseconds)
			repository.fetchArtistMetadata(artist.artistId)
		}

		return Result.success()
	}
}
