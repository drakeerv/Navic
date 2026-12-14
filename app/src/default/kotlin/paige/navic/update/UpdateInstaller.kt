/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.update

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import paige.navic.R
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipFile

private const val UPDATE_CHANNEL_ID = "updates"
private const val UPDATE_PROGRESS_NOTIFICATION_ID = 1005

private fun updatesManager(context: Context): NotificationManagerCompat {
	val manager = NotificationManagerCompat.from(context)
	if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
		manager.createNotificationChannel(
			NotificationChannel(
				UPDATE_CHANNEL_ID,
				context.getString(R.string.title_updates),
				NotificationManager.IMPORTANCE_LOW
			)
		)
	}
	return manager
}

internal object UpdateInstaller {
	private const val DOWNLOAD_NAME = "navic-update.download"
	private const val APK_NAME = "navic-update.apk"

	fun download(context: Context, url: String, onProgress: (Float?) -> Unit = {}): File {
		val raw = File(context.cacheDir, DOWNLOAD_NAME)
		val connection = URL(url).openConnection() as HttpURLConnection
		try {
			connection.connect()
			val total = connection.contentLengthLong
			connection.inputStream.use { input ->
				raw.outputStream().use { output ->
					val buffer = ByteArray(64 * 1024)
					var downloaded = 0L
					while (true) {
						val read = input.read(buffer)
						if (read == -1) break
						output.write(buffer, 0, read)
						downloaded += read
						onProgress(
							if (total > 0) {
								(downloaded.toFloat() / total).coerceIn(0f, 1f)
							} else {
								null
							}
						)
					}
				}
			}
		} finally {
			connection.disconnect()
		}
		// release assets are plain apks, ci artifacts are zips
		if (url.substringBefore('?').endsWith(".apk", ignoreCase = true)) return raw

		val apk = File(context.cacheDir, APK_NAME)
		try {
			ZipFile(raw).use { zip ->
				val entry = zip.entries().asSequence().firstOrNull {
					!it.isDirectory && it.name.endsWith(".apk", ignoreCase = true)
				} ?: error("no apk found in update archive")
				zip.getInputStream(entry).use { input ->
					apk.outputStream().use { output -> input.copyTo(output) }
				}
			}
			check(apk.length() > 0) { "extracted apk is empty" }
			return apk
		} finally {
			raw.delete()
		}
	}

	fun notifyProgress(context: Context, progress: Float?, installing: Boolean = false) {
		val manager = updatesManager(context)
		if (!manager.areNotificationsEnabled()) return

		val percent = progress?.let { (it * 100).toInt().coerceIn(0, 100) }
		val text = if (installing) {
			context.getString(R.string.info_update_installing)
		} else if (percent != null) {
			context.getString(R.string.info_update_downloading, percent)
		} else {
			context.getString(R.string.action_downloading)
		}
		runCatching {
			if (ActivityCompat.checkSelfPermission(
					context,
					Manifest.permission.POST_NOTIFICATIONS
				) != PackageManager.PERMISSION_GRANTED
			) {
				return
			}
			manager.notify(
				UPDATE_PROGRESS_NOTIFICATION_ID,
				NotificationCompat.Builder(context, UPDATE_CHANNEL_ID)
					.setSmallIcon(R.drawable.ic_notification_download)
					.setContentTitle(context.getString(R.string.title_updates))
					.setContentText(text)
					.setProgress(100, percent ?: 0, percent == null)
					.setOngoing(true)
					.setOnlyAlertOnce(true)
					.setSilent(true)
					.build()
			)
		}
	}

	fun cancelProgress(context: Context) {
		NotificationManagerCompat.from(context).cancel(UPDATE_PROGRESS_NOTIFICATION_ID)
	}

	@SuppressLint("RequestInstallPackagesPolicy")
	fun install(context: Context, apk: File) {
		val installer = context.packageManager.packageInstaller
		val params = PackageInstaller.SessionParams(
			PackageInstaller.SessionParams.MODE_FULL_INSTALL
		).apply {
			setAppPackageName(context.packageName)
		}
		val sessionId = installer.createSession(params)
		installer.openSession(sessionId).use { session ->
			apk.inputStream().use { input ->
				session.openWrite(APK_NAME, 0, apk.length()).use { output ->
					input.copyTo(output)
					session.fsync(output)
				}
			}
			val flags = PendingIntent.FLAG_UPDATE_CURRENT or
				if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
					PendingIntent.FLAG_MUTABLE
				} else {
					0
				}
			val callback = PendingIntent.getBroadcast(
				context,
				sessionId,
				Intent(context, UpdateInstallReceiver::class.java),
				flags
			)
			session.commit(callback.intentSender)
		}
	}
}

class UpdateInstallReceiver : BroadcastReceiver() {
	override fun onReceive(context: Context, intent: Intent) {
		if (!intent.hasExtra(PackageInstaller.EXTRA_STATUS)) return
		if (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
			!= PackageInstaller.STATUS_PENDING_USER_ACTION
		) return

		val confirmationIntent =
			if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
				intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
			} else {
				@Suppress("DEPRECATION")
				intent.getParcelableExtra(Intent.EXTRA_INTENT)
			}
		confirmationIntent?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
		confirmationIntent?.let(context::startActivity)
	}
}
