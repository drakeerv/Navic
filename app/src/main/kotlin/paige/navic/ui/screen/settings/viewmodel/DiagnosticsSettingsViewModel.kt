/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.ui.screen.settings.viewmodel

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import androidx.lifecycle.ViewModel
import paige.navic.R
import paige.navic.core.common.util.text.toFileSize
import paige.navic.database.dao.AlbumDao
import paige.navic.database.dao.PlaylistDao
import paige.navic.database.dao.SongDao

class DiagnosticsSettingsViewModel(
	context: Context,
	songDao: SongDao,
	albumDao: AlbumDao,
	playlistDao: PlaylistDao
) : ViewModel() {
	val activityManager = context.getSystemService(ActivityManager::class.java)!!

	val songCount = songDao.getSongCountFlow()
	val albumCount = albumDao.getAlbumCountFlow()
	val playlistCount = playlistDao.getPlaylistCountFlow()

	fun getDeviceDiagnostics(): List<Pair<Int, Any>> {
		val runtime = Runtime.getRuntime()
		val memoryInfo = ActivityManager.MemoryInfo()
		activityManager.getMemoryInfo(memoryInfo)

		return buildList {
			add(R.string.info_diagnostics_android_sdk to Build.VERSION.SDK_INT)
			add(R.string.info_diagnostics_device to Build.DEVICE)
			add(R.string.info_diagnostics_model to Build.MODEL)
			add(R.string.info_diagnostics_brand to Build.BRAND)
			if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
				add(R.string.info_diagnostics_soc_model to Build.SOC_MODEL)
			}
			add(R.string.info_diagnostics_available_processors to runtime.availableProcessors())
			// check AndroidAutoLibrary.kt if you're wondering why this is here
			add(R.string.info_diagnostics_memory_class to activityManager.memoryClass)
			add(R.string.info_diagnostics_total_memory to memoryInfo.totalMem.toFileSize())
			add(R.string.info_diagnostics_used_memory to (runtime.totalMemory() - runtime.freeMemory()).toFileSize())
			add(R.string.info_diagnostics_islowramdevice_android to activityManager.isLowRamDevice)
			if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
				add(R.string.info_diagnostics_is_background_restricted to activityManager.isBackgroundRestricted)
			}
			add(R.string.info_diagnostics_user_is_monkey to ActivityManager.isUserAMonkey())
		}
	}
}
