/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

@file:OptIn(ExperimentalMaterial3Api::class)

package paige.navic.ui.screen.playlist.sheet

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.paging.LoadState
import androidx.paging.compose.collectAsLazyPagingItems
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import paige.navic.R
import paige.navic.core.navigation.LocalNavStack
import paige.navic.core.navigation.Screen
import paige.navic.domain.model.DomainAlbumListType
import paige.navic.domain.model.DomainArtistListType
import paige.navic.domain.model.DomainSong
import paige.navic.domain.model.DomainSongListType
import paige.navic.icons.Icons
import paige.navic.icons.outlined.Add
import paige.navic.icons.outlined.Album
import paige.navic.icons.outlined.ArrowBack
import paige.navic.icons.outlined.Artist
import paige.navic.icons.outlined.Check
import paige.navic.icons.outlined.Grid
import paige.navic.icons.outlined.Note
import paige.navic.icons.outlined.Search
import paige.navic.icons.outlined.Sort
import paige.navic.ui.component.layout.ArtGrid
import paige.navic.ui.component.layout.artGridPlaceholder
import paige.navic.ui.component.layout.horizontalSection
import paige.navic.ui.component.sheet.ModalBottomSheet
import paige.navic.ui.component.sheet.SheetDragHandle
import paige.navic.ui.screen.album.component.AlbumListScreenGridItem
import paige.navic.ui.screen.album.viewmodel.AlbumListViewModel
import paige.navic.ui.screen.artist.ArtistDetailScreen
import paige.navic.ui.screen.artist.ArtistListScreenGridItem
import paige.navic.ui.screen.artist.viewmodel.ArtistListViewModel
import paige.navic.ui.screen.collection.CollectionDetailScreen
import paige.navic.ui.screen.playlist.component.PlaylistListScreenGridItem
import paige.navic.ui.screen.playlist.component.SelectionTopRow
import paige.navic.ui.screen.playlist.viewmodel.PlaylistListViewModel
import paige.navic.ui.screen.search.SearchScreen
import paige.navic.ui.screen.song.component.SongListScreenItem
import paige.navic.ui.screen.song.viewmodel.SongListViewModel
import paige.navic.ui.util.label

@Composable
fun PlaylistAddMusicSheet(
	onDismissRequest: () -> Unit,
	onAddSongs: (List<String>) -> Unit
) {
	val sheetState = rememberBottomSheetState(
		initialValue = SheetValue.Hidden,
		enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
	)
	var selectedTab by rememberSaveable { mutableStateOf(MusicTab.Library) }
	var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
	// private stack so the library screens open inside this sheet
	val navStack = remember { NavBackStack<NavKey>() }

	val toggle: (DomainSong) -> Unit = { song ->
		selectedIds = if (song.id in selectedIds) selectedIds - song.id else selectedIds + song.id
	}

	val albumsViewModel = koinViewModel<AlbumListViewModel>(
		key = "playlistAddMusicAlbums",
		parameters = { parametersOf(DomainAlbumListType.AlphabeticalByName) }
	)
	val albumsState by albumsViewModel.uiState.collectAsStateWithLifecycle()
	val albums = albumsState.data?.items?.collectAsLazyPagingItems()

	val artistsViewModel = koinViewModel<ArtistListViewModel>(
		key = "playlistAddMusicArtists",
		parameters = { parametersOf(DomainArtistListType.AlphabeticalByName) }
	)
	val artistsState by artistsViewModel.uiState.collectAsStateWithLifecycle()
	val artists = artistsState.data?.items?.collectAsLazyPagingItems()

	val songsViewModel = koinViewModel<SongListViewModel>(key = "playlistAddMusicSongs")
	val songsState by songsViewModel.uiState.collectAsStateWithLifecycle()
	val songs = songsState.data?.items?.collectAsLazyPagingItems()

	val libraryAlbumsViewModel = koinViewModel<AlbumListViewModel>(
		key = "playlistAddMusicLibraryAlbums",
		parameters = { parametersOf(DomainAlbumListType.Recent) }
	)
	val libraryAlbumsState by libraryAlbumsViewModel.uiState.collectAsStateWithLifecycle()
	val libraryAlbums = libraryAlbumsState.data?.items?.collectAsLazyPagingItems()

	val libraryPlaylistsViewModel = koinViewModel<PlaylistListViewModel>(
		key = "playlistAddMusicLibraryPlaylists"
	)
	val libraryPlaylistsState by libraryPlaylistsViewModel.uiState.collectAsStateWithLifecycle()
	val libraryPlaylists = libraryPlaylistsState.data?.items?.collectAsLazyPagingItems()

	val albumSorting by albumsViewModel.listType.collectAsStateWithLifecycle()
	val artistSorting by artistsViewModel.listType.collectAsStateWithLifecycle()
	val songSorting by songsViewModel.selectedSorting.collectAsStateWithLifecycle()
	var sortMenuShown by remember { mutableStateOf(false) }
	val tabsScrollState = rememberScrollState()
	val tabsCanScrollForward by remember {
		derivedStateOf { tabsScrollState.canScrollForward }
	}
	val tabsCanScrollBackward by remember {
		derivedStateOf { tabsScrollState.canScrollBackward }
	}

	val selectionActive = selectedIds.isNotEmpty()
	val statusBarColor = if (selectionActive) {
		MaterialTheme.colorScheme.secondaryContainer
	} else {
		MaterialTheme.colorScheme.background
	}
	val lightSystemBars = statusBarColor.luminance() > 0.5f

	ModalBottomSheet(
		onDismissRequest = onDismissRequest,
		containerColor = MaterialTheme.colorScheme.background,
		sheetState = sheetState,
		contentWindowInsets = { WindowInsets.navigationBars },
		properties = ModalBottomSheetProperties(
			isAppearanceLightStatusBars = lightSystemBars,
			isAppearanceLightNavigationBars = lightSystemBars
		),
		dragHandle = {
			Column(
				modifier = Modifier
					.fillMaxWidth()
					.background(statusBarColor),
				horizontalAlignment = Alignment.CenterHorizontally
			) {
				Box(modifier = Modifier.statusBarsPadding()) {
					SheetDragHandle()
				}
			}
		}
	) {
		BackHandler(enabled = navStack.isNotEmpty()) {
			navStack.removeLastOrNull()
		}
		val current = navStack.lastOrNull()
		val atRoot = current == null
		val contentPadding = PaddingValues(
			top = SheetTopBarHeight + SheetTabsHeight,
			bottom = 16.dp
		)

		AnimatedVisibility(
			visible = selectionActive,
			enter = expandVertically(),
			exit = shrinkVertically()
		) {
			SelectionTopRow(
				modifier = Modifier
					.fillMaxWidth()
					.background(statusBarColor),
				icon = {
					Icon(
						Icons.Outlined.Add,
						stringResource(R.string.action_add)
					)
				},
				count = selectedIds.size,
				onSelection = {
					onAddSongs(selectedIds.toList())
					selectedIds = emptySet()
				},
				onDismiss = {
					selectedIds = emptySet()
				}
			)
		}

		CompositionLocalProvider(LocalNavStack provides navStack) {
			Box(
				modifier = Modifier
					.weight(1f)
					.fillMaxWidth()
			) {
				when (current) {
					null -> Unit

					is Screen.Search -> SearchScreen(
						nested = true,
						embedded = true,
						selectedSongIds = selectedIds,
						onToggleSongSelection = toggle
					)

					is Screen.CollectionDetail -> CollectionDetailScreen(
						collectionId = current.collectionId,
						selectedSongIds = selectedIds,
						onToggleSongSelection = toggle,
						embedded = true,
						topContentPadding = SheetTopBarHeight,
					)

					is Screen.ArtistDetail -> ArtistDetailScreen(
						artistId = current.artist,
						selectedSongIds = selectedIds,
						onToggleSongSelection = toggle,
						embedded = true,
						topContentPadding = SheetTopBarHeight,
					)

					// unsupported destinations (cover viewer, song list shortcut) pop back out
					else -> LaunchedEffect(current) {
						navStack.removeLastOrNull()
					}
				}

				if (atRoot) {
					when (selectedTab) {
						MusicTab.Albums -> ArtGrid(contentPadding = contentPadding) {
							if ((albums?.itemCount ?: 0) == 0 &&
								albums?.loadState?.refresh is LoadState.Loading
							) {
								artGridPlaceholder()
							} else {
								items(
									albums?.itemCount ?: 0,
									key = { index ->
										albums?.peek(index)?.id ?: index
									}
								) { index ->
									val album = albums?.get(index) ?: return@items
									AlbumListScreenGridItem(
										album = album,
										onLongClick = {},
										onClick = {
											navStack.add(
												Screen.CollectionDetail(album.id)
											)
										}
									)
								}
							}
						}

						MusicTab.Artists -> ArtGrid(contentPadding = contentPadding) {
							if ((artists?.itemCount ?: 0) == 0 &&
								artists?.loadState?.refresh is LoadState.Loading
							) {
								artGridPlaceholder()
							} else {
								items(
									artists?.itemCount ?: 0,
									key = { index ->
										artists?.peek(index)?.id ?: index
									}
								) { index ->
									val artist = artists?.get(index) ?: return@items
									ArtistListScreenGridItem(
										artist = artist,
										onLongClick = {},
										onClick = {
											navStack.add(
												Screen.ArtistDetail(artist.id)
											)
										}
									)
								}
							}
						}

						MusicTab.Songs -> LazyColumn(
							modifier = Modifier.fillMaxSize(),
							contentPadding = contentPadding
						) {
							items(songs?.itemCount ?: 0) { index ->
								val song = songs?.get(index) ?: return@items
								SongListScreenItem(
									modifier = Modifier,
									song = song,
									onClick = { toggle(song) },
									onLongClick = {},
									onPlayNext = {},
									onAddToQueue = {},
									download = null,
									selected = song.id in selectedIds,
									onSelectedChange = { toggle(song) },
									swipeGesturesEnabled = false
								)
							}
						}

						MusicTab.Library -> LazyVerticalGrid(
							columns = GridCells.Fixed(2),
							modifier = Modifier.fillMaxSize(),
							contentPadding = contentPadding,
							verticalArrangement = Arrangement.spacedBy(5.dp)
						) {
							horizontalSection(
								seeAll = false,
								title = R.string.option_sort_recent,
								destination = Screen.AlbumList(
									true,
									DomainAlbumListType.Recent
								),
								state = libraryAlbums
							) { album ->
								AlbumListScreenGridItem(
									modifier = Modifier.width(150.dp),
									album = album,
									onLongClick = {},
									onClick = {
										navStack.add(Screen.CollectionDetail(album.id))
									}
								)
							}
							horizontalSection(
								seeAll = false,
								title = R.string.title_playlists,
								destination = Screen.PlaylistList(true),
								state = libraryPlaylists
							) { playlist ->
								PlaylistListScreenGridItem(
									modifier = Modifier.width(150.dp),
									playlist = playlist,
									onLongClick = {}
								)
							}
							horizontalSection(
								seeAll = false,
								title = R.string.title_artists,
								destination = Screen.ArtistList(true),
								state = artists
							) { artist ->
								ArtistListScreenGridItem(
									modifier = Modifier.width(150.dp),
									artist = artist,
									onLongClick = {},
									onClick = {
										navStack.add(Screen.ArtistDetail(artist.id))
									}
								)
							}
						}
					}
				}

				if (current !is Screen.Search) {
					Column(
						modifier = Modifier
							.align(Alignment.TopStart)
							.fillMaxWidth()
							.background(
								if (atRoot) {
									SolidColor(MaterialTheme.colorScheme.background)
								} else {
									Brush.verticalGradient(
										0f to MaterialTheme.colorScheme.background,
										0.5f to MaterialTheme.colorScheme.background.copy(alpha = 0.5f),
										1f to Color.Transparent
									)
								}
							)
					) {
						Row(
							modifier = Modifier
								.fillMaxWidth()
								.height(SheetTopBarHeight)
								.padding(horizontal = 12.dp),
							verticalAlignment = Alignment.CenterVertically
						) {
							FilledTonalIconButton(
								onClick = {
									if (current != null) {
										navStack.removeLastOrNull()
									} else {
										onDismissRequest()
									}
								}
							) {
								Icon(
									imageVector = Icons.Outlined.ArrowBack,
									contentDescription = stringResource(R.string.action_navigate_back)
								)
							}

							Spacer(Modifier.weight(1f))

							if (atRoot && selectedTab != MusicTab.Library) {
								Box {
									IconButton(onClick = { sortMenuShown = true }) {
										Icon(
											imageVector = Icons.Outlined.Sort,
											contentDescription = stringResource(R.string.title_sort_by)
										)
									}
									DropdownMenu(
										expanded = sortMenuShown,
										onDismissRequest = { sortMenuShown = false }
									) {
										when (selectedTab) {
											MusicTab.Albums -> listOf(
												DomainAlbumListType.AlphabeticalByArtist,
												DomainAlbumListType.AlphabeticalByName,
												DomainAlbumListType.Frequent,
												DomainAlbumListType.Recent,
												DomainAlbumListType.Newest,
												DomainAlbumListType.Highest,
												DomainAlbumListType.Random,
												DomainAlbumListType.Year
											).forEach { entry ->
												SortMenuItem(
													label = entry.label(),
													selected = entry == albumSorting,
													onClick = {
														albumsViewModel.setListType(
															entry
														)
														sortMenuShown = false
													}
												)
											}

											MusicTab.Artists -> listOf(
												DomainArtistListType.AlphabeticalByName,
												DomainArtistListType.Random
											).forEach { entry ->
												SortMenuItem(
													label = stringResource(
														when (entry) {
															DomainArtistListType.AlphabeticalByName -> {
																R.string.option_sort_alphabetical_by_name
															}

															DomainArtistListType.Random -> {
																R.string.option_sort_random
															}
														}
													),
													selected = entry == artistSorting,
													onClick = {
														artistsViewModel.setListType(
															entry
														)
														sortMenuShown = false
													}
												)
											}

											MusicTab.Library -> Unit

											MusicTab.Songs -> listOf(
												DomainSongListType.FrequentlyPlayed,
												DomainSongListType.RecentlyPlayed,
												DomainSongListType.Newest,
												DomainSongListType.Random,
												DomainSongListType.Rating,
												DomainSongListType.Year
											).forEach { entry ->
												SortMenuItem(
													label = entry.label(),
													selected = entry == songSorting,
													onClick = {
														songsViewModel.setSorting(entry)
														sortMenuShown = false
													}
												)
											}
										}
									}
								}
							}
							if (atRoot) {
								IconButton(
									onClick = {
										navStack.add(Screen.Search(true))
									}
								) {
									Icon(
										imageVector = Icons.Outlined.Search,
										contentDescription = null
									)
								}
							}
						}

						if (atRoot) {
							Row(
								modifier = Modifier
									.fillMaxWidth()
									.horizontalScroll(tabsScrollState)
									.padding(horizontal = 16.dp, vertical = 4.dp)
									.graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
									.drawWithContent {
										drawContent()
										if (tabsCanScrollBackward) {
											drawRect(
												brush = Brush.horizontalGradient(
													colors = listOf(
														Color.Black,
														Color.Transparent
													),
													startX = 0f,
													endX = 40.dp.toPx()
												),
												blendMode = BlendMode.DstOut
											)
										}
										if (tabsCanScrollForward) {
											drawRect(
												brush = Brush.horizontalGradient(
													colors = listOf(
														Color.Transparent,
														Color.Black
													),
													startX = size.width - 40.dp.toPx(),
													endX = size.width
												),
												blendMode = BlendMode.DstOut
											)
										}
									},
								horizontalArrangement = Arrangement.spacedBy(8.dp),
								verticalAlignment = Alignment.CenterVertically
							) {
								MusicTab.entries.forEach { tab ->
									val isSelected = tab == selectedTab
									FilterChip(
										selected = isSelected,
										onClick = { selectedTab = tab },
										label = { Text(stringResource(tab.label)) },
										leadingIcon = {
											Icon(
												imageVector = if (isSelected) {
													Icons.Outlined.Check
												} else {
													tab.icon
												},
												contentDescription = null,
												modifier = Modifier.size(FilterChipDefaults.IconSize)
											)
										},
										shape = MaterialTheme.shapes.small
									)
								}
							}
						}
					}
				}
			}
		}
	}
}

private val SheetTopBarHeight = 56.dp
private val SheetTabsHeight = FilterChipDefaults.Height + 8.dp

private enum class MusicTab(
	val label: Int,
	val icon: ImageVector
) {
	Library(R.string.title_library, Icons.Outlined.Grid),
	Albums(R.string.title_albums, Icons.Outlined.Album),
	Songs(R.string.title_songs, Icons.Outlined.Note),
	Artists(R.string.title_artists, Icons.Outlined.Artist)
}

@Composable
private fun SortMenuItem(
	label: String,
	selected: Boolean,
	onClick: () -> Unit
) {
	DropdownMenuItem(
		text = { Text(label) },
		trailingIcon = {
			if (selected) {
				Icon(Icons.Outlined.Check, contentDescription = null)
			}
		},
		onClick = onClick
	)
}
