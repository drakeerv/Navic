/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

@file:OptIn(ExperimentalMaterial3Api::class)

package paige.navic.ui.screen.playlist.sheet

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.decodeToImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import paige.navic.R
import paige.navic.designsystem.theme.red
import paige.navic.domain.model.DomainPlaylist
import paige.navic.feature.imagemanip.component.ImageCropperDialog
import paige.navic.feature.imagemanip.controller.rememberCropController
import paige.navic.feature.imagemanip.model.CropDefaults
import paige.navic.feature.imagemanip.model.CropShape
import paige.navic.icons.Icons
import paige.navic.icons.outlined.Delete
import paige.navic.icons.outlined.Edit
import paige.navic.icons.outlined.ImageArrowUp
import paige.navic.icons.outlined.PlaylistAdd
import paige.navic.preferences.PreferenceManager
import paige.navic.ui.component.common.CoverArt
import paige.navic.ui.component.sheet.ModalBottomSheet
import paige.navic.ui.component.sheet.SheetDragHandle
import paige.navic.ui.screen.playlist.component.SelectionTopRow
import paige.navic.ui.screen.playlist.viewmodel.PlaylistEditSheetViewModel
import paige.navic.ui.screen.playlist.viewmodel.PlaylistEditState
import paige.navic.ui.screen.queue.component.SongList

@Composable
fun PlaylistEditSheet(
	playlistId: String?,
	onDismissRequest: () -> Unit,
	onSaved: (() -> Unit)? = null,
	onCreated: ((DomainPlaylist) -> Unit)? = null,
	songIds: ImmutableList<String> = persistentListOf()
) {
	val owner = remember { PlaylistEditSheetViewModelOwner() }
	DisposableEffect(owner) {
		onDispose { owner.viewModelStore.clear() }
	}
	CompositionLocalProvider(LocalViewModelStoreOwner provides owner) {
		PlaylistEditSheetContent(
			playlistId = playlistId,
			songIds = songIds,
			onDismissRequest = onDismissRequest,
			onSaved = onSaved,
			onCreated = onCreated
		)
	}
}

private class PlaylistEditSheetViewModelOwner : ViewModelStoreOwner {
	override val viewModelStore = ViewModelStore()
}

@Composable
private fun PlaylistEditSheetContent(
	playlistId: String?,
	songIds: ImmutableList<String>,
	onDismissRequest: () -> Unit,
	onSaved: (() -> Unit)?,
	onCreated: ((DomainPlaylist) -> Unit)?
) {
	val viewModel = koinViewModel<PlaylistEditSheetViewModel>(
		key = playlistId.orEmpty(),
		parameters = { parametersOf(playlistId.orEmpty(), songIds) }
	)
	val preferenceManager = koinInject<PreferenceManager>()
	val state by viewModel.uiState.collectAsStateWithLifecycle()
	val songs by viewModel.songs.collectAsStateWithLifecycle()
	val downloadedSongs by viewModel.downloadedSongs.collectAsStateWithLifecycle()
	val selected by viewModel.selected.collectAsStateWithLifecycle()
	val saving by viewModel.saving.collectAsStateWithLifecycle()
	val data = state.data

	val savingState = rememberUpdatedState(saving)
	val sheetState = rememberBottomSheetState(
		initialValue = SheetValue.Hidden,
		enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
		confirmValueChange = { it != SheetValue.Hidden || !savingState.value }
	)
	val context = LocalContext.current
	val scope = rememberCoroutineScope()
	var coverBitmap by remember { mutableStateOf<Bitmap?>(null) }
	var addMusicShown by remember { mutableStateOf(false) }
	val coverPicker = rememberLauncherForActivityResult(
		ActivityResultContracts.PickVisualMedia()
	) { uri ->
		if (uri == null) return@rememberLauncherForActivityResult
		scope.launch {
			val bytes = runCatching {
				withContext(Dispatchers.IO) {
					context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
				}
			}.getOrNull() ?: return@launch
			coverBitmap = bytes.decodeToImageBitmap().asAndroidBitmap()
		}
	}

	LaunchedEffect(playlistId) {
		viewModel.load()
	}

	LaunchedEffect(Unit) {
		viewModel.events.collect { event ->
			when (event) {
				is PlaylistEditSheetViewModel.Event.Dismiss -> {
					onSaved?.invoke()
					onDismissRequest()
					event.playlist?.let { onCreated?.invoke(it) }
				}
			}
		}
	}

	ModalBottomSheet(
		onDismissRequest = onDismissRequest,
		sheetState = sheetState,
		containerColor = MaterialTheme.colorScheme.background,
		dragHandle = {
			Column(
				modifier = Modifier
					.fillMaxWidth()
					.background(
						color = if (selected.isEmpty()) {
							Color.Transparent
						} else {
							MaterialTheme.colorScheme.secondaryContainer
						}
					)
					.padding(vertical = 8.dp),
				horizontalAlignment = Alignment.CenterHorizontally
			) {
				SheetDragHandle()
				if (selected.isEmpty()) {
					Row(
						modifier = Modifier
							.fillMaxWidth()
							.padding(horizontal = 16.dp),
						verticalAlignment = Alignment.CenterVertically,
						horizontalArrangement = Arrangement.SpaceBetween
					) {
						OutlinedButton(
							onClick = onDismissRequest,
							enabled = !saving
						) {
							Text(stringResource(R.string.action_cancel))
						}
						Button(
							onClick = viewModel::confirm,
							enabled = data != null && !saving &&
								(playlistId != null || viewModel.name.text.isNotBlank())
						) {
							Text(stringResource(R.string.action_done))
						}
					}
				} else {
					SelectionTopRow(
						modifier = Modifier.fillMaxWidth(),
						icon = {
							Icon(
								Icons.Outlined.Delete,
								stringResource(R.string.action_delete)
							)
						},
						count = selected.size,
						onSelection = viewModel::deleteSelected,
						onDismiss = viewModel::clearSelection
					)
				}
			}
		},
		content = {
			SongList(
				modifier = Modifier
					.fillMaxWidth()
					.padding(horizontal = 16.dp),
				header = {
					PlaylistEditHeader(
						modifier = Modifier.padding(horizontal = 4.dp),
						data = data,
						saving = saving,
						preferenceManager = preferenceManager,
						coverPicker = coverPicker,
						viewModel = viewModel,
						onAddMusic = { addMusicShown = true }
					)
				},
				pagingData = viewModel.pagingData,
				songCount = songs.size,
				onPlay = { viewModel.toggleSelection(it) },
				onRemove = viewModel::remove,
				onMove = viewModel::move,
				selectionEnabled = true,
				selectedIndices = selected,
				enabled = !saving,
				downloadedSongs = downloadedSongs,
				emptyLabelRes = R.string.info_no_songs,
				removeLabelRes = R.string.action_remove_from_playlist
			)
		}
	)


	coverBitmap?.let { bitmap ->
		var cropShape by remember { mutableStateOf<CropShape>(CropShape.AspectRatio(1f)) }
		val cropOptions = remember(cropShape) {
			CropDefaults.cropOptions(cropShape)
		}
		val cropController = rememberCropController(bitmap, cropOptions)
		ImageCropperDialog(
			cropController = cropController,
			onShapeChanged = { shape -> cropShape = shape },
			onConfirm = {
				viewModel.uploadCover(cropController.crop())
				coverBitmap = null
			},
			onDismissRequest = {
				coverBitmap = null
			}
		)
	}

	if (addMusicShown) {
		PlaylistAddMusicSheet(
			onDismissRequest = { addMusicShown = false },
			onAddSongs = { songIds -> viewModel.addSongs(songIds) }
		)
	}
}

@Composable
private fun PlaylistEditHeader(
	modifier: Modifier = Modifier,
	data: PlaylistEditState?,
	saving: Boolean,
	preferenceManager: PreferenceManager,
	coverPicker: ManagedActivityResultLauncher<PickVisualMediaRequest, Uri?>,
	viewModel: PlaylistEditSheetViewModel,
	onAddMusic: () -> Unit
) {
	var coverMenuShown by remember { mutableStateOf(false) }
	Column(
		modifier = modifier,
		verticalArrangement = Arrangement.spacedBy(14.dp)
	) {
		Box(
			modifier = Modifier
				.size(200.dp)
				.padding(top = 12.dp)
				.clip(shape = preferenceManager.coverArtShape.decreasedShape)
				.clickable(
					enabled = data != null &&
						data.supportsCoverEdit &&
						!saving
				) { coverMenuShown = true }
				.fillMaxWidth()
				.align(Alignment.CenterHorizontally),
			contentAlignment = Alignment.Center
		) {
			CoverArt(
				modifier = Modifier.alpha(0.5f),
				coverArtId = data?.coverArtId,
				coverVersion = data?.coverVersion
			)

			if (data != null && data.supportsCoverEdit) {
				Box {
					IconButton(
						onClick = { coverMenuShown = true },
						enabled = !saving,
						modifier = Modifier
							.clip(MaterialTheme.shapes.extraLarge)
							.background(
								MaterialTheme.colorScheme.background
							),
					) {
						Icon(
							modifier = Modifier
								.size(120.dp)
								.padding(6.dp),
							imageVector = Icons.Outlined.Edit,
							contentDescription = null,
							tint = MaterialTheme.colorScheme.onBackground
						)
					}
					DropdownMenu(
						expanded = coverMenuShown,
						onDismissRequest = {
							coverMenuShown = false
						}
					) {
						DropdownMenuItem(
							enabled = !saving,
							leadingIcon = {
								Icon(
									Icons.Outlined.ImageArrowUp,
									null
								)
							},
							text = {
								Text(
									stringResource(
										if (data.hasCover) {
											R.string.action_replace_cover
										} else {
											R.string.action_upload_cover
										}
									)
								)
							},
							onClick = {
								coverMenuShown = false
								coverPicker.launch(
									PickVisualMediaRequest(
										ActivityResultContracts.PickVisualMedia.ImageOnly
									)
								)
							}
						)
						if (data.hasCover) {
							DropdownMenuItem(
								enabled = !saving,
								leadingIcon = {
									Icon(
										Icons.Outlined.Delete,
										null,
										tint = MaterialTheme.colorScheme.red
									)
								},
								text = {
									Text(
										stringResource(
											R.string.action_remove_cover
										),
										color = MaterialTheme.colorScheme.red
									)
								},
								onClick = {
									coverMenuShown = false
									viewModel.removeCover()
								}
							)
						}
					}
				}
			}
		}

		OutlinedTextField(
			state = viewModel.name,
			label = { Text(stringResource(R.string.option_playlist_name)) },
			lineLimits = TextFieldLineLimits.SingleLine,
			enabled = !saving,
			modifier = Modifier.fillMaxWidth()
		)

		OutlinedTextField(
			state = viewModel.comment,
			label = { Text(stringResource(R.string.option_description)) },
			lineLimits = TextFieldLineLimits.MultiLine(
				maxHeightInLines = 4
			),
			enabled = !saving,
			modifier = Modifier.fillMaxWidth()
		)

		HorizontalDivider(
			Modifier.padding(
				top = 24.dp,
				bottom = 16.dp
			)
		)

		FilledTonalButton(
			onClick = onAddMusic,
			enabled = !saving,
			modifier = Modifier
				.fillMaxWidth()
				.padding(bottom = 24.dp)
		) {
			Icon(Icons.Outlined.PlaylistAdd, null)
			Spacer(Modifier.size(8.dp))
			Text(stringResource(R.string.action_add_music))
		}
	}
}
