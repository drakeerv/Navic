/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.ui.screen.collection

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.plus
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.dropUnlessResumed
import androidx.paging.compose.collectAsLazyPagingItems
import com.materialkolor.dynamiccolor.ColorSpec
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toPersistentList
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import paige.navic.R
import paige.navic.R.string.title_more_by_artist
import paige.navic.core.common.util.AppIntents
import paige.navic.core.navigation.LocalNavStack
import paige.navic.core.navigation.Screen.ArtistDetail
import paige.navic.core.navigation.Screen.CollectionDetail
import paige.navic.core.ui.component.PullToRefreshBox
import paige.navic.core.ui.util.withoutTop
import paige.navic.database.entity.toQueueSong
import paige.navic.designsystem.theme.NavicTheme
import paige.navic.domain.manager.runtime.ShortcutManager
import paige.navic.domain.manager.session.DownloadManager
import paige.navic.domain.manager.session.SessionManager
import paige.navic.domain.manager.session.supportsDownloads
import paige.navic.domain.model.DomainAlbum
import paige.navic.domain.model.DomainPlaylist
import paige.navic.domain.model.DomainSong
import paige.navic.domain.model.DomainSongCollection
import paige.navic.domain.model.state.UiState
import paige.navic.playback.PlayerRepository
import paige.navic.preferences.PreferenceManager
import paige.navic.ui.component.common.ContentUnavailable
import paige.navic.ui.component.dialog.ShareSheet
import paige.navic.ui.component.layout.ArtCarousel
import paige.navic.ui.component.layout.ArtCarouselItem
import paige.navic.ui.component.layout.RootBottomBarSpace
import paige.navic.ui.component.sheet.CollectionSheet
import paige.navic.ui.screen.collection.component.CollectionDetailScreenFooterRow
import paige.navic.ui.screen.collection.component.CollectionDetailScreenHeadingRow
import paige.navic.ui.screen.collection.component.CollectionDetailScreenHeadingRowButtons
import paige.navic.ui.screen.collection.component.CollectionDetailScreenSongRow
import paige.navic.ui.screen.collection.component.CollectionDetailScreenSongRowDropdown
import paige.navic.ui.screen.collection.component.CollectionDetailScreenTopBar
import paige.navic.ui.screen.collection.component.DiscTitleHeading
import paige.navic.ui.screen.collection.viewmodel.CollectionDetailViewModel
import paige.navic.ui.screen.playlist.sheet.PlaylistEditSheet
import paige.navic.ui.screen.playlist.sheet.PlaylistUpdateDialog
import paige.navic.ui.util.rememberColorSchemeFromCoverArt

@Composable
fun CollectionDetailScreen(
	collectionId: String,
	selectedSongIds: Set<String> = emptySet(),
	onToggleSongSelection: ((DomainSong) -> Unit)? = null,
	embedded: Boolean = false,
	topContentPadding: Dp = 0.dp
) {
	val preferenceManager = koinInject<PreferenceManager>()
	val sessionManager = koinInject<SessionManager>()

	val viewModel = koinViewModel<CollectionDetailViewModel>(
		key = collectionId,
		parameters = { parametersOf(collectionId) }
	)

	val player = koinInject<PlayerRepository>()
	val playerState by player.uiState.collectAsStateWithLifecycle()

	val state by viewModel.uiState.collectAsStateWithLifecycle()
	val pagedPlaylistSongs = viewModel.pagedSongs.collectAsLazyPagingItems()
	val collection = state.data?.collection

	val selectedAlbum = state.data?.selectedAlbum

	var shareId by remember { mutableStateOf<String?>(null) }
	var editSheetShown by remember { mutableStateOf(false) }

	val otherAlbums by viewModel.otherAlbums.collectAsStateWithLifecycle()
	val downloadManager = koinInject<DownloadManager>()
	val allDownloads by downloadManager.allDownloads.collectAsStateWithLifecycle(emptyList())
	val downloadsMap = remember(allDownloads) { allDownloads.associateBy { it.songId } }
	val backStack = LocalNavStack.current

	val titleAlpha = remember(viewModel) {
		derivedStateOf {
			if (viewModel.listState.firstVisibleItemIndex >= 1) return@derivedStateOf 1f
			val height =
				viewModel.listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == 0 }?.size?.toFloat()
					?: 0f
			if (height > 0f) {
				val threshold = height * 0.4f
				((viewModel.listState.firstVisibleItemScrollOffset.toFloat() - threshold) / (height - threshold)).coerceIn(
					0f,
					1f
				)
			} else {
				0f
			}
		}
	}
	val colorScheme = if (preferenceManager.dynamicTheming) {
		rememberColorSchemeFromCoverArt(
			coverArtId = collection?.coverArtId,
			specVersion = ColorSpec.SpecVersion.SPEC_2025
		)
	} else {
		null
	}

	val shortcutManager = koinInject<ShortcutManager>()
	LaunchedEffect(collection) {
		(collection as? DomainPlaylist)?.let { collection ->
			val name = collection.name ?: return@let
			shortcutManager.pushShortcut(
				id = collection.id,
				coverArtId = collection.coverArtId,
				title = name,
				destination = AppIntents.DESTINATION_PLAYLIST
			)
		}
	}

	NavicTheme(if (embedded) MaterialTheme.colorScheme else colorScheme) {
		Scaffold(
			containerColor = if (embedded) Color.Transparent else MaterialTheme.colorScheme.surface,
			contentColor = MaterialTheme.colorScheme.onSurface,
			contentWindowInsets = if (embedded) WindowInsets() else ScaffoldDefaults.contentWindowInsets,
			topBar = {
				if (!embedded) {
					CollectionDetailScreenTopBar(
						albumInfo = state.data?.albumInfo,
						collection = collection,
						titleAlpha = { titleAlpha.value },
						onSetShareId = { shareId = it },
						onPlayNext = { if (collection != null) player.playNext(collection) },
						onAddToQueue = { if (collection != null) player.appendQueue(collection) },
						rating = state.data?.rating,
						onSetRating = if (collection !is DomainPlaylist) {
							{ viewModel.rateAlbum(it) }
						} else null,
						starred = state.data?.starred,
						onSetStarred = { viewModel.starCollection(it) },
						onEditSongs = if (collection is DomainPlaylist &&
							collection.readOnly != true &&
							!collection.id.startsWith("local_m3u_")
						) {
							{ editSheetShown = true }
						} else null
					)
				}
			},
			bottomBar = {
				if (!embedded) RootBottomBarSpace()
			}
		) { contentPadding ->
			PullToRefreshBox(
				modifier = Modifier
					.padding(top = contentPadding.calculateTopPadding())
					.background(if (embedded) Color.Transparent else MaterialTheme.colorScheme.surface),
				isRefreshing = state is UiState.Loading,
				onRefresh = { viewModel.refreshCollection(true) }
			) {
				LazyColumn(
					modifier = Modifier
						.background(if (embedded) Color.Transparent else MaterialTheme.colorScheme.surface)
						.fillMaxSize(),
					horizontalAlignment = Alignment.CenterHorizontally,
					contentPadding = contentPadding.withoutTop() +
						PaddingValues(top = topContentPadding),
					state = viewModel.listState
				) {
					if (collection == null) return@LazyColumn

					item {
						CollectionDetailScreenHeadingRow(
							collection = collection,
							titleAlpha = { 1f - titleAlpha.value },
							embedded = embedded,
							isCoverAbsent = state.data?.isCoverAbsent == true
						)
					}

					if (!embedded) {
						item {
							CollectionDetailScreenHeadingRowButtons(
								collection = collection,
								showDownloadButton = sessionManager.supportsDownloads()
							)
						}
					}

					if (collection is DomainAlbum) {
						collection.copy(
							songs = collection.songs.sortedWith(
								compareBy(
									{ it.discNumber },
									{ it.trackNumber }
								))
						).let { album ->
							album.songs.groupBy { it.discNumber }.forEach { group ->
								val discTitle =
									album.discTitles.firstOrNull { it.disc == group.key }
								val multipleDiscs = album.songs.groupBy { it.discNumber }.size > 1
								if (group.key != null && multipleDiscs) {
									item {
										DiscTitleHeading(
											disc = group.key as Int,
											coverArtId = discTitle?.coverArtId,
											title = discTitle?.title
										)
									}
								}
								itemsIndexed(group.value) { index, song ->
									val download = downloadsMap[song.id]
									Box(
										modifier = Modifier.height(intrinsicSize = IntrinsicSize.Max)
									) {
										CollectionDetailScreenSongRow(
											song = song,
											index = index,
											count = group.value.count(),
											isPlaylist = false,
											swipeGesturesEnabled = !embedded,
											onClick = onToggleSongSelection?.let { toggle ->
												{ toggle(song) }
											} ?: {
												player.playNow(
													collection = album,
													startIndex = album.songs.indexOf(song)
												)
											},
											onLongClick = {
												viewModel.selectSong(song, index)
											},
											onPlayNext = {
												player.playNextSingle(song.toQueueSong())
											},
											onAddToQueue = {
												player.addToQueueSingle(song.toQueueSong())
											},
											isStarred = song.starredAt != null,
											download = download,
											showArtist = song.artists.toSet() != song.albumArtists.toSet(),
											selected = onToggleSongSelection?.let { song.id in selectedSongIds },
											onSelectedChange = onToggleSongSelection?.let { toggle ->
												{ toggle(song) }
											}
										)
										CollectionDetailScreenSongRowDropdown(
											expanded = state.data?.selectedSong == song,
											onDismissRequest = { viewModel.clearSelection() },
											onRemoveStar = { viewModel.unstarSelectedSong() },
											onAddStar = { viewModel.starSelectedSong() },
											onShare = { shareId = song.id },
											isPlaylist = false,
											collectionId = collection.id,
											song = song,
											onRemoveFromPlaylist = { viewModel.removeFromPlaylist() },
											starred = song.starredAt != null,
											downloadStatus = download?.status,
											onDownload = { downloadManager.downloadSong(song.id) },
											onCancelDownload = { downloadManager.cancelDownload(song.id) },
											onDeleteDownload = { downloadManager.deleteDownload(song.id) },
											onPlayNext = { player.playNextSingle(song.toQueueSong()) },
											onAddToQueue = { player.addToQueueSingle(song.toQueueSong()) },
											rating = song.userRating ?: 0,
											onSetRating = { viewModel.rateSelectedSong(it) }
										)
									}
								}
							}
						}
					} else {
						items(
							count = pagedPlaylistSongs.itemCount,
							key = { index -> "${collection.id}_$index" }
						) { index ->
							val song = pagedPlaylistSongs[index] ?: return@items
							val download = downloadsMap[song.id]
							Box {
								CollectionDetailScreenSongRow(
									song = song,
									index = index,
									count = pagedPlaylistSongs.itemCount,
									isPlaylist = true,
									swipeGesturesEnabled = !embedded,
									onClick = onToggleSongSelection?.let { toggle ->
										{ toggle(song) }
									} ?: {
										if (playerState.currentSong?.id != song.id) {
											player.playNow(collection, index)
										} else {
											player.togglePlay()
										}
									},
									onLongClick = {
										viewModel.selectSong(song, index)
									},
									onPlayNext = {
										player.playNextSingle(song.toQueueSong())
									},
									onAddToQueue = {
										player.addToQueueSingle(song.toQueueSong())
									},
									isStarred = song.starredAt != null,
									download = download,
									selected = onToggleSongSelection?.let { song.id in selectedSongIds },
									onSelectedChange = onToggleSongSelection?.let { toggle ->
										{ toggle(song) }
									}
								)
								CollectionDetailScreenSongRowDropdown(
									expanded = state.data?.selectedIndex == index && state.data?.selectedSong?.id == song.id,
									onDismissRequest = { viewModel.clearSelection() },
									onRemoveStar = { viewModel.unstarSelectedSong() },
									onAddStar = { viewModel.starSelectedSong() },
									onShare = { shareId = song.id },
									isPlaylist = true,
									collectionId = collection.id,
									song = song,
									onRemoveFromPlaylist = { viewModel.removeFromPlaylist() },
									starred = song.starredAt != null,
									downloadStatus = download?.status,
									onDownload = { downloadManager.downloadSong(song.id) },
									onCancelDownload = { downloadManager.cancelDownload(song.id) },
									onDeleteDownload = { downloadManager.deleteDownload(song.id) },
									onPlayNext = { player.playNextSingle(song.toQueueSong()) },
									onAddToQueue = { player.addToQueueSingle(song.toQueueSong()) },
									rating = song.userRating ?: 0,
									onSetRating = { viewModel.rateSelectedSong(it) }
								)
							}
						}
					}

					val isCollectionEmpty = if (collection is DomainPlaylist) {
						pagedPlaylistSongs.itemCount == 0
					} else {
						collection.songs.isEmpty()
					}

					if (isCollectionEmpty) {
						item {
							ContentUnavailable(
								label = stringResource(R.string.info_no_songs)
							)
						}
					}

					item { CollectionDetailScreenFooterRow(collection) }

					(collection as? DomainAlbum)?.artistName?.let { artistName ->
						item {
							var albumToAddToPlaylist by remember<MutableState<DomainAlbum?>> {
								mutableStateOf(
									null
								)
							}

							ArtCarousel(
								title = stringResource(
									title_more_by_artist,
									formatArgs = arrayOf(artistName)
								),
								items = otherAlbums.sortedByDescending { it.playCount }
									.toImmutableList()
							) { album ->
								ArtCarouselItem(
									coverArtId = album.coverArtId,
									title = album.name ?: "[unknown album]",
									contentDescription = album.name,
									onSelect = {
										viewModel.selectAlbum(album)
									},
									onClick = dropUnlessResumed {
										backStack.add(CollectionDetail(album.id))
									}
								)
								if (selectedAlbum != null && selectedAlbum == album) {
									val isStarred = album.starredAt != null

									CollectionSheet(
										onDismissRequest = { viewModel.clearSelection() },
										collection = album,
										onShare = {
											shareId = album.id
										},
										onPlayNext = { player.playNext(selectedAlbum as DomainSongCollection) },
										onAddToQueue = { player.appendQueue(selectedAlbum as DomainSongCollection) },
										onAddAllToPlaylist = { albumToAddToPlaylist = album },
										onViewArtist = dropUnlessResumed {
											backStack.add(
												ArtistDetail(album.artistId)
											)
										},
										rating = album.userRating ?: 0,
										onSetRating = { viewModel.rateSelectedAlbum(it) },
										starred = isStarred,
										onSetStarred = {
											viewModel.starSelectedAlbum(!isStarred)
										}
									)
								}
							}
							if (albumToAddToPlaylist != null) {
								albumToAddToPlaylist?.let {
									PlaylistUpdateDialog(
										songIds = it.songs.map { song -> song.id }
											.toPersistentList(),
										onDismissRequest = { albumToAddToPlaylist = null }
									)
								}
							}
						}
					}
				}
			}
		}

		ShareSheet(
			id = shareId,
			onDismissRequest = {
				shareId = null
				viewModel.clearSelection()
			}
		)

		if (editSheetShown) {
			PlaylistEditSheet(
				playlistId = collectionId,
				onSaved = { viewModel.refreshCollection(false) },
				onDismissRequest = { editSheetShown = false }
			)
		}
	}
}
