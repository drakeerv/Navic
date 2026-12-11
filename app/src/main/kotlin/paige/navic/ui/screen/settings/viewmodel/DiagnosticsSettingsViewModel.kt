/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.ui.screen.settings.viewmodel

import android.app.ActivityManager
import android.content.Context
import androidx.lifecycle.ViewModel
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

	fun getMemoryInfo(): ActivityManager.MemoryInfo {
		val info = ActivityManager.MemoryInfo()
		activityManager.getMemoryInfo(info)
		return info
	}

	fun getUsedVmMemory(): String {
		val runtime = Runtime.getRuntime()
		return (runtime.totalMemory() - runtime.freeMemory()).toFileSize()
	}
}
