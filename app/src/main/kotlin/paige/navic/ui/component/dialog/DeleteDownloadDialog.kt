/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.ui.component.dialog

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import paige.navic.R
import paige.navic.core.ui.component.SegmentedListButton
import paige.navic.core.ui.component.SegmentedListButtonDefaults
import paige.navic.core.ui.component.dialog.FormDialog
import paige.navic.domain.manager.runtime.StorageOperationState
import paige.navic.domain.manager.session.DownloadManager
import paige.navic.domain.manager.ui.SnackBarManager
import paige.navic.domain.model.DomainAlbum
import paige.navic.domain.model.DomainPlaylist
import paige.navic.domain.model.DomainSongCollection
import paige.navic.domain.model.settings.DownloadDeletionType
import paige.navic.icons.Icons
import paige.navic.icons.outlined.Delete
import paige.navic.preferences.PreferenceManager

sealed interface DeleteDownloadTarget {
	data class Single(val id: String, val title: String) : DeleteDownloadTarget
	data class Collection(
		val name: String,
		val songIds: List<String>,
		val type: DownloadDeletionType
	) : DeleteDownloadTarget {
		companion object {
			fun of(collection: DomainSongCollection): Collection {
				val name = collection.name ?: when (collection) {
					is DomainAlbum -> "unknown album"
					is DomainPlaylist -> "unknown playlist"
				}
				return Collection(
					name = name,
					songIds = collection.songs.map { it.id },
					type = if (collection is DomainAlbum) DownloadDeletionType.ALBUM else DownloadDeletionType.PLAYLIST
				)
			}
		}
	}

	data object Library : DeleteDownloadTarget
}

class DownloadDeletionHandler(
	private val downloadManager: DownloadManager,
	private val preferenceManager: PreferenceManager,
	private val snackBarManager: SnackBarManager
) {
	var activeTarget by mutableStateOf<DeleteDownloadTarget?>(null)
	private var pendingCallback: (() -> Unit)? = null

	fun requestDelete(
		target: DeleteDownloadTarget,
		notifySnackBar: Boolean = false,
		onConfirmed: (() -> Unit)? = null
	) {
		when (target) {
			is DeleteDownloadTarget.Single -> {
				if (preferenceManager.isConfirmDeleteEnabled(DownloadDeletionType.SONG)) {
					activeTarget = target
					pendingCallback = onConfirmed
				} else {
					downloadManager.deleteDownload(target.id)
					if (notifySnackBar) snackBarManager.notify(R.string.notice_deleted_download)
					onConfirmed?.invoke()
				}
			}

			is DeleteDownloadTarget.Collection -> {
				if (target.songIds.isEmpty() && onConfirmed == null) return
				if (preferenceManager.isConfirmDeleteEnabled(target.type)) {
					activeTarget = target
					pendingCallback = onConfirmed
				} else {
					if (target.songIds.isNotEmpty()) {
						downloadManager.deleteDownloadedCollection(target.songIds)
					}
					if (notifySnackBar) snackBarManager.notify(R.string.notice_deleted_downloads)
					onConfirmed?.invoke()
				}
			}

			is DeleteDownloadTarget.Library -> {
				if (preferenceManager.isConfirmDeleteEnabled(DownloadDeletionType.LIBRARY)) {
					activeTarget = target
					pendingCallback = onConfirmed
				} else {
					downloadManager.clearAllDownloads()
					if (notifySnackBar) snackBarManager.notify(R.string.notice_deleted_downloads)
					onConfirmed?.invoke()
				}
			}
		}
	}

	fun confirmDelete(): Flow<StorageOperationState> = flow {
		val target = activeTarget ?: return@flow emit(StorageOperationState.Complete)

		when (target) {
			is DeleteDownloadTarget.Single -> {
				downloadManager.deleteDownload(target.id)
				emit(StorageOperationState.Complete)
			}

			is DeleteDownloadTarget.Collection -> {
				if (target.songIds.isNotEmpty()) {
					downloadManager.deleteDownloadedCollection(target.songIds)
				}
			}

			is DeleteDownloadTarget.Library -> {
				downloadManager.clearAllDownloadsFlow().collect(::emit)
			}
		}

		snackBarManager.notify(R.string.notice_deleted_download)
		pendingCallback?.invoke()
		pendingCallback = null
		activeTarget = null
	}

	fun dismiss() {
		activeTarget = null
		pendingCallback = null
	}
}

@Composable
fun rememberDownloadDeletionHandler(
	downloadManager: DownloadManager = koinInject(),
	preferenceManager: PreferenceManager = koinInject(),
	snackBarManager: SnackBarManager = koinInject()
): DownloadDeletionHandler {
	val handler = remember(downloadManager, preferenceManager, snackBarManager) {
		DownloadDeletionHandler(downloadManager, preferenceManager, snackBarManager)
	}

	DeleteDownloadDialog(
		target = handler.activeTarget,
		onDismissRequest = handler::dismiss,
		onConfirmDelete = handler::confirmDelete
	)

	return handler
}

@Composable
private fun DeleteDownloadDialog(
	target: DeleteDownloadTarget?,
	onDismissRequest: () -> Unit,
	onConfirmDelete: () -> Flow<StorageOperationState>
) {
	if (target != null) {
		val message = when (target) {
			is DeleteDownloadTarget.Single -> stringResource(
				R.string.info_delete_download_single,
				target.title,
			)

			is DeleteDownloadTarget.Collection -> stringResource(
				R.string.info_delete_download_collection,
				target.name
			)

			is DeleteDownloadTarget.Library -> stringResource(
				R.string.info_delete_download_library
			)
		}
		val scope = rememberCoroutineScope()
		var operationState by remember { mutableStateOf<StorageOperationState?>(null) }

		FormDialog(
			onDismissRequest = onDismissRequest,
			icon = { Icon(Icons.Outlined.Delete, null) },
			title = { Text(stringResource(R.string.title_delete_download)) },
			content = {
				Text(message)
				when (val state = operationState) {
					is StorageOperationState.Starting -> LinearProgressIndicator()
					is StorageOperationState.Progress -> {
						Spacer(Modifier.height(8.dp))
						Column(
							horizontalAlignment = Alignment.CenterHorizontally
						) {
							LinearProgressIndicator()
							Text("${state.completeFiles}/${state.totalFiles}")
						}
					}

					else -> {}
				}
			},
			buttons = {
				SegmentedListButton(
					modifier = Modifier.fillMaxWidth(),
					enabled = operationState == null,
					onClick = {
						operationState = StorageOperationState.Starting
						scope.launch {
							onConfirmDelete().collect {
								operationState = it
								if (it is StorageOperationState.Complete) {
									onDismissRequest()
								}
							}
						}
					},
					shapes = SegmentedListButtonDefaults.shapes(index = 0, count = 2),
					colors = SegmentedListButtonDefaults.errorColors()
				) {
					Text(stringResource(R.string.action_delete))
				}
				SegmentedListButton(
					modifier = Modifier.fillMaxWidth(),
					enabled = operationState == null,
					onClick = onDismissRequest,
					shapes = SegmentedListButtonDefaults.shapes(index = 1, count = 2)
				) {
					Text(stringResource(R.string.action_cancel))
				}
			}
		)
	}
}
