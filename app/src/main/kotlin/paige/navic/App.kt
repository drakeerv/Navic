/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.EaseOutQuart
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.unveilIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy.Companion.detailPane
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy.Companion.listPane
import androidx.compose.material3.adaptive.navigation3.rememberListDetailSceneStrategy
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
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
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import androidx.navigation3.ui.NavDisplay.popTransitionSpec
import androidx.navigation3.ui.NavDisplay.predictivePopTransitionSpec
import androidx.navigation3.ui.NavDisplay.transitionSpec
import androidx.savedstate.serialization.SavedStateConfiguration
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.modules.SerializersModule
import kotlinx.serialization.modules.polymorphic
import org.koin.compose.koinInject
import paige.navic.core.common.util.AppIntents
import paige.navic.core.navigation.LocalNavStack
import paige.navic.core.navigation.Screen
import paige.navic.core.navigation.navigate
import paige.navic.core.navigation.showsRootBottomBar
import paige.navic.core.ui.component.ErrorCodeBlock
import paige.navic.core.ui.component.SyncProgressBar
import paige.navic.core.ui.component.dialog.AlertDialog
import paige.navic.core.ui.component.snackbar.NavicSnackBar
import paige.navic.core.ui.component.snackbar.SwipeableSnackBarHost
import paige.navic.designsystem.theme.LocalReduceMotion
import paige.navic.designsystem.theme.LocalSizeClass
import paige.navic.designsystem.theme.NavicTheme
import paige.navic.di.LocalBottomBarHeight
import paige.navic.di.LocalBottomBarScrollManager
import paige.navic.di.LocalSharedTransitionScope
import paige.navic.di.LocalSnackBarState
import paige.navic.domain.manager.session.SessionManager
import paige.navic.domain.manager.session.SessionState
import paige.navic.domain.manager.session.SyncManager
import paige.navic.domain.manager.session.connectivity.ReachabilityFlow
import paige.navic.domain.manager.ui.BottomBarScrollManager
import paige.navic.domain.manager.ui.SnackBarManager
import paige.navic.domain.model.settings.BottomBarVisibilityMode
import paige.navic.domain.model.settings.ExplicitContentPlayback
import paige.navic.domain.model.settings.PerformanceMode
import paige.navic.domain.model.snackbars.SnackBarEvent
import paige.navic.domain.server.ServerCommand
import paige.navic.icons.Icons
import paige.navic.icons.outlined.Offline
import paige.navic.performance.PerformanceMonitor
import paige.navic.playback.PlayerRepository
import paige.navic.playback.exoplayer.ExoStateHolder
import paige.navic.preferences.PreferenceManager
import paige.navic.ui.component.dialog.QueueReplaceConfirmationDialog
import paige.navic.ui.component.layout.RootBottomBar
import paige.navic.ui.component.layout.SideBar
import paige.navic.ui.navigation.NowPlayingSceneStrategy
import paige.navic.ui.screen.album.AlbumListScreen
import paige.navic.ui.screen.artist.ArtistDetailScreen
import paige.navic.ui.screen.artist.ArtistListScreen
import paige.navic.ui.screen.chat.ChatScreen
import paige.navic.ui.screen.collection.CollectionDetailScreen
import paige.navic.ui.screen.genre.GenreDetailScreen
import paige.navic.ui.screen.genre.GenreListScreen
import paige.navic.ui.screen.imageView.ImageViewScreen
import paige.navic.ui.screen.library.LibraryScreen
import paige.navic.ui.screen.login.LoginScreen
import paige.navic.ui.screen.lyrics.LyricsScreen
import paige.navic.ui.screen.nowPlaying.NowPlayingScreen
import paige.navic.ui.screen.playlist.PlaylistListScreen
import paige.navic.ui.screen.radio.RadioListScreen
import paige.navic.ui.screen.search.SearchScreen
import paige.navic.ui.screen.settings.AboutSettingsScreen
import paige.navic.ui.screen.settings.AlternativeAddressesSettingsScreen
import paige.navic.ui.screen.settings.AppIconSettingsScreen
import paige.navic.ui.screen.settings.AppearanceSettingsScreen
import paige.navic.ui.screen.settings.AudioEffectsSettingsScreen
import paige.navic.ui.screen.settings.BottomBarSettingsScreen
import paige.navic.ui.screen.settings.ConnectionOptionsSettingsScreen
import paige.navic.ui.screen.settings.CustomHeadersSettingsScreen
import paige.navic.ui.screen.settings.DataStorageSettingsScreen
import paige.navic.ui.screen.settings.DeveloperSettingsScreen
import paige.navic.ui.screen.settings.DiagnosticsSettingsScreen
import paige.navic.ui.screen.settings.DownloadQualitySettingsScreen
import paige.navic.ui.screen.settings.EqualizerSettingsScreen
import paige.navic.ui.screen.settings.FontsSettingsScreen
import paige.navic.ui.screen.settings.LocalLibrarySettingsScreen
import paige.navic.ui.screen.settings.LogsSettingsScreen
import paige.navic.ui.screen.settings.MainSettingsScreen
import paige.navic.ui.screen.settings.NowPlayingSettingsScreen
import paige.navic.ui.screen.settings.PlaybackSettingsScreen
import paige.navic.ui.screen.settings.ScrobblingSettingsScreen
import paige.navic.ui.screen.settings.StreamingQualitySettingsScreen
import paige.navic.ui.screen.settings.ThemesSettingsScreen
import paige.navic.ui.screen.share.ShareListScreen
import paige.navic.ui.screen.song.SongListScreen
import paige.navic.ui.screen.starred.StarredScreen
import paige.navic.ui.screen.stats.StatisticsScreen
import paige.navic.ui.util.Material3Transitions
import paige.navic.update.UpdateSupport

@OptIn(ExperimentalSerializationApi::class)
private val config = SavedStateConfiguration {
	serializersModule = SerializersModule {
		polymorphic(NavKey::class) {
			subclassesOfSealed<Screen>()
		}
	}
}

@OptIn(ExperimentalMaterial3AdaptiveApi::class, ExperimentalMaterial3WindowSizeClassApi::class)
@Composable
fun App(
	intentFlow: StateFlow<Intent?>? = (LocalActivity.current as? MainActivity)?.intentFlow
) {
	val density = LocalDensity.current
	val activity = LocalActivity.current!!
	val resources = LocalResources.current
	val context = koinInject<Context>()

	val sizeClass = calculateWindowSizeClass(activity)
	val sessionManager = koinInject<SessionManager>()
	val preferenceManager = koinInject<PreferenceManager>()
	val performanceMonitor = koinInject<PerformanceMonitor>()
	val player = koinInject<PlayerRepository>()
	val syncManager = koinInject<SyncManager>()
	val reachability = koinInject<ReachabilityFlow>()

	val performanceMode by performanceMonitor.mode.collectAsStateWithLifecycle()
	val reduceMotion = preferenceManager.disableAnimations ||
		performanceMode == PerformanceMode.Minimal

	val syncState by syncManager.syncState.collectAsStateWithLifecycle()
	val isReachable by reachability.isReachable.collectAsStateWithLifecycle()

	val sessionState by sessionManager.sessionState.collectAsStateWithLifecycle()
	val backStack = rememberNavBackStack(
		config, if (sessionState is SessionState.Unauthenticated) {
			Screen.Login()
		} else {
			Screen.Library()
		}
	)

	val mainActivity = LocalActivity.current as? MainActivity
	val activeIntentFlow = intentFlow ?: remember { MutableStateFlow(null) }
	val currentIntent by activeIntentFlow.collectAsStateWithLifecycle()

	LaunchedEffect(currentIntent, sessionState) {
		val intent = currentIntent ?: return@LaunchedEffect

		if (sessionState !is SessionState.Unauthenticated) {
			val destination = intent.getStringExtra("destination")
			when (destination) {
				AppIntents.DESTINATION_ARTIST -> {
					val id = intent.getStringExtra("id")!!
					backStack.navigate(Screen.ArtistDetail(artist = id))
				}

				AppIntents.DESTINATION_PLAYLIST -> {
					val id = intent.getStringExtra("id")!!
					backStack.navigate(Screen.CollectionDetail(collectionId = id))
				}
			}
		}

		if (intent.getBooleanExtra(ExoStateHolder.EXTRA_OPEN_NOW_PLAYING, false)) {
			if (sessionState !is SessionState.Unauthenticated) {
				if (backStack.lastOrNull() !is Screen.Settings) {
					backStack.navigate(Screen.NowPlaying)
				}
				intent.removeExtra(ExoStateHolder.EXTRA_OPEN_NOW_PLAYING)
				(activeIntentFlow as? MutableStateFlow<Intent?>)?.value = null
				mainActivity?.intentFlow?.value = null
			}
		}
	}

	LaunchedEffect(sessionState) {
		when (sessionState) {
			is SessionState.Unauthenticated if backStack.lastOrNull() != Screen.Login -> {
				backStack.clear()
				backStack.add(Screen.Login())
			}

			is SessionState.Authenticated if backStack.lastOrNull() == Screen.Login -> {
				backStack.clear()
				backStack.add(Screen.Library())
			}

			is SessionState.Restoring if backStack.lastOrNull() == Screen.Login -> {
				backStack.clear()
				backStack.add(Screen.Library())
			}

			else -> {}
		}
	}

	val snackBarState = remember { SnackbarHostState() }
	val snackBarManager = koinInject<SnackBarManager>()
	var errorToShow by remember { mutableStateOf<Exception?>(null) }

	LaunchedEffect(Unit) {
		snackBarManager.events.collectLatest { event ->
			if (event is SnackBarEvent.Actionable) {
				val actionLabelRes = event.actionLabelRes
				val actionLabel = actionLabelRes?.let { resources.getString(it) }
				val duration = if (actionLabelRes != null) {
					SnackbarDuration.Long
				} else {
					SnackbarDuration.Short
				}

				val result = snackBarState.showSnackbar(
					message = resources.getString(event.resource, *event.args.toTypedArray()),
					actionLabel = actionLabel,
					duration = duration
				)
				if (result == SnackbarResult.ActionPerformed) {
					event.onAction?.invoke(context)
				}
			} else {
				if (event !is SnackBarEvent.Error) return@collectLatest

				val result = snackBarState.showSnackbar(
					message = resources.getString(R.string.info_error),
					actionLabel = resources.getString(R.string.info_error_show),
					duration = SnackbarDuration.Long
				)
				if (result == SnackbarResult.ActionPerformed) {
					errorToShow = event.exception
				}
			}
		}
	}

	val scrollManager = remember {
		BottomBarScrollManager(with(density) { 50.dp.toPx() })
	}

	var appStarted by rememberSaveable { mutableStateOf(false) }

	LaunchedEffect(Unit) {
		if (!appStarted) {
			appStarted = true
			if (preferenceManager.explicitContentPlayback == ExplicitContentPlayback.SkipForThisSession) {
				preferenceManager.explicitContentPlayback = ExplicitContentPlayback.Allowed
			}
		}
	}

	// there's probably a better place to put this
	LaunchedEffect(sessionManager.commandFlow) {
		sessionManager.commandFlow?.commands?.collectLatest { command ->
			when (command) {
				is ServerCommand.DisplayMessage -> snackBarState.showSnackbar(
					message = "Message from server: ${command.message}"
				)

				is ServerCommand.PlaybackCommand.Stop,
				is ServerCommand.PlaybackCommand.Pause -> player.pause()

				is ServerCommand.PlaybackCommand.Resume -> player.resume()
				is ServerCommand.PlaybackCommand.Toggle -> player.togglePlay()
				is ServerCommand.PlaybackCommand.PreviousTrack -> player.previous()
				is ServerCommand.PlaybackCommand.NextTrack -> player.next()
				is ServerCommand.PlaybackCommand.Seek -> player.seek(command.positionMs)
			}
		}
	}

	var bottomBarHeight by remember { mutableStateOf(0.dp) }
	var nowPlayingExpanded by remember { mutableStateOf(false) }
	val showBottomBar by remember(backStack, sizeClass, nowPlayingExpanded) {
		derivedStateOf {
			val allScreens =
				preferenceManager.bottomBarVisibilityMode == BottomBarVisibilityMode.AllScreens
			val nowPlayingIndex = backStack.indexOfLast { it == Screen.NowPlaying }
			val shouldShow = if (nowPlayingIndex >= 0 && !nowPlayingExpanded) {
				backStack.getOrNull(nowPlayingIndex - 1).showsRootBottomBar(allScreens)
			} else {
				backStack.lastOrNull().showsRootBottomBar(allScreens)
			}
			sizeClass.widthSizeClass < WindowWidthSizeClass.Medium && shouldShow
		}
	}

	SharedTransitionLayout {
		CompositionLocalProvider(
			LocalNavStack provides backStack,
			LocalSnackBarState provides snackBarState,
			LocalSharedTransitionScope provides this@SharedTransitionLayout,
			LocalBottomBarScrollManager provides scrollManager,
			LocalBottomBarHeight provides if (showBottomBar) bottomBarHeight else 0.dp,
			LocalSizeClass provides sizeClass,
			LocalReduceMotion provides reduceMotion
		) {
			NavicTheme {
				val pendingReplaceAction by player.pendingReplaceAction.collectAsStateWithLifecycle()

				QueueReplaceConfirmationDialog(
					action = pendingReplaceAction,
					onDismissRequest = player::dismissReplaceQueueDialog,
					onReplaceQueue = player::onConfirmReplaceQueue,
					onPlayNext = player::onPlayNextForReplaceAction,
					onAddToQueue = player::onAddToQueueForReplaceAction
				)

				errorToShow?.let { error ->
					AlertDialog(
						onDismissRequest = { errorToShow = null },
						title = { Text(resources.getString(R.string.info_error)) },
						text = { ErrorCodeBlock(error) },
						confirmButton = {
							TextButton(onClick = { errorToShow = null }) {
								Text(resources.getString(R.string.action_ok))
							}
						}
					)
				}
				Row(modifier = Modifier.fillMaxSize()) rowScope@{
					if (sizeClass.widthSizeClass >= WindowWidthSizeClass.Medium
						&& !backStack.any { it is Screen.Login }
					) {
						SideBar()
					}
					@SuppressLint("UnusedMaterial3ScaffoldPaddingParameter")
					Scaffold(
						modifier = Modifier.nestedScroll(scrollManager.connection),
						topBar = {
							SyncProgressBar(
								modifier = Modifier.systemBarsPadding(),
								visible = syncState.isSyncing && Screen.Settings.Root !in backStack,
								progress = if (syncState.isSyncing) {
									syncState.progress.takeIf { it > 0f }
								} else {
									null
								}
							)
						},
						snackbarHost = {
							SwipeableSnackBarHost(hostState = snackBarState) { snackBarData, offset ->
								NavicSnackBar(
									snackBarData = snackBarData,
									modifier = Modifier.offset(x = offset)
								)
							}
						}
					) { _ ->
						val showOfflineBanner =
							!isReachable && !backStack.any { it is Screen.Login }
						Column(modifier = Modifier.fillMaxSize()) {
							AnimatedVisibility(
								visible = showOfflineBanner,
								enter = expandVertically(),
								exit = shrinkVertically()
							) {
								Row(
									modifier = Modifier
										.fillMaxWidth()
										.background(MaterialTheme.colorScheme.surfaceContainerHigh)
										.statusBarsPadding()
										.padding(horizontal = 16.dp, vertical = 6.dp),
									horizontalArrangement = Arrangement.spacedBy(
										8.dp,
										Alignment.CenterHorizontally
									),
									verticalAlignment = Alignment.CenterVertically
								) {
									Icon(
										imageVector = Icons.Outlined.Offline,
										contentDescription = null,
										modifier = Modifier.size(16.dp),
										tint = MaterialTheme.colorScheme.onSurfaceVariant
									)
									Text(
										text = resources.getString(R.string.info_offline),
										style = MaterialTheme.typography.labelMedium,
										color = MaterialTheme.colorScheme.onSurfaceVariant
									)
								}
							}
							Box(
								modifier = Modifier
									.weight(1f)
									.fillMaxWidth()
									.then(
										if (showOfflineBanner) {
											Modifier.consumeWindowInsets(WindowInsets.statusBars)
										} else {
											Modifier
										}
									)
							) {
								NavDisplay(
									modifier = Modifier
										.fillMaxSize()
										.consumeWindowInsets(
											WindowInsets.safeDrawing.only(WindowInsetsSides.Start)
										),
									backStack = backStack,
									sceneStrategies = listOf(
										remember {
											NowPlayingSceneStrategy {
												nowPlayingExpanded = it
											}
										},
										rememberListDetailSceneStrategy()
									),
									entryDecorators = listOf(
										rememberSaveableStateHolderNavEntryDecorator(),

										// makes it so that ViewModels get destroyed if their
										// associated screen is removed from the back stack
										//
										// this might not always be desirable, so the
										// `PersistentViewModelStoreOwner` class is used for
										// certain ViewModels to work around this
										rememberViewModelStoreNavEntryDecorator()
									),
									onBack = {
										if (backStack.size >= 2) {
											backStack.removeLastOrNull()
										}
									},
									entryProvider = entryProvider(backStack),
									sharedTransitionScope = this@SharedTransitionLayout,
									transitionSpec = {
										Material3Transitions.SharedXAxisEnterTransition(
											density
										) togetherWith Material3Transitions.SharedXAxisExitTransition(
											density
										)
									},
									popTransitionSpec = {
										Material3Transitions.SharedXAxisPopEnterTransition(
											density
										) togetherWith Material3Transitions.SharedXAxisPopExitTransition(
											density
										)
									},
									predictivePopTransitionSpec = {// edge ->
										if (preferenceManager.enablePredictiveBackAnimations) {
											val multi =
												1 // if (edge == NavigationEvent.EDGE_RIGHT) -1 else 1
											val enter = unveilIn()
												.plus(scaleIn(initialScale = 0.25f))
												.plus(
													slideInHorizontally(
														animationSpec = tween(
															500,
															easing = EaseOutQuart
														),
														initialOffsetX = { (-it * 25) * multi }
													))
											val exit = scaleOut(targetScale = 0.9f)
												.plus(
													slideOutHorizontally(
														animationSpec = tween(
															300,
															easing = EaseOutQuart
														),
														targetOffsetX = { (it / 10) * multi }
													))
											enter togetherWith exit
										} else {
											ContentTransform(
												EnterTransition.None,
												ExitTransition.None
											)
										}
									}
								)
								this@rowScope.AnimatedVisibility(
									visible = showBottomBar,
									modifier = Modifier.align(Alignment.BottomCenter),
									enter = fadeIn(tween(220)) + slideInVertically(tween(220)) { it },
									exit = ExitTransition.None
								) {
									RootBottomBar(
										scrolled = scrollManager.isTriggered,
										modifier = Modifier
											.onSizeChanged {
												bottomBarHeight = with(density) { it.height.toDp() }
											}
									)
								}
							}
						}
					}
				}
				if (preferenceManager.checkForUpdates) {
					UpdateSupport.Sheet()
				}
			}
		}
	}
}

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
private fun entryProvider(
	backStack: NavBackStack<NavKey>
): (NavKey) -> (NavEntry<NavKey>) {
	val fadeSpec = ContentTransform(fadeIn(), fadeOut())

	val navtabMetadata = if (backStack.size == 1)
		listPane("root")
			.plus(transitionSpec { fadeSpec })
			.plus(popTransitionSpec { fadeSpec })
			.plus(predictivePopTransitionSpec { fadeSpec })
	else listPane("root")
	val imageViewMetadata = transitionSpec { ContentTransform(fadeIn(), ExitTransition.None) }
		.plus(popTransitionSpec { ContentTransform(EnterTransition.None, fadeOut()) })
		.plus(predictivePopTransitionSpec { ContentTransform(EnterTransition.None, fadeOut()) })

	return androidx.navigation3.runtime.entryProvider {
		// tabs
		entry<Screen.Library>(metadata = navtabMetadata) {
			LibraryScreen()
		}
		entry<Screen.Starred>(metadata = navtabMetadata) {
			StarredScreen()
		}
		entry<Screen.AlbumList>(metadata = navtabMetadata) { key ->
			AlbumListScreen(key.nested, key.listType)
		}
		entry<Screen.PlaylistList>(metadata = navtabMetadata) { key ->
			PlaylistListScreen(key.nested)
		}
		entry<Screen.ArtistList>(metadata = navtabMetadata) { key ->
			ArtistListScreen(key.nested, key.listType)
		}
		entry<Screen.GenreList>(metadata = navtabMetadata) { key ->
			GenreListScreen(key.nested)
		}
		entry<Screen.GenreDetail> { key ->
			GenreDetailScreen(key.genreName)
		}
		entry<Screen.SongList>(metadata = navtabMetadata) { key ->
			SongListScreen(key.nested, key.listType, key.filters)
		}

		entry<Screen.RadioList>(metadata = navtabMetadata) { key ->
			RadioListScreen(key.nested)
		}

		// misc
		entry<Screen.Login> { key ->
			LoginScreen(showAccounts = key.showAccounts)
		}
		entry<Screen.ImageView>(metadata = imageViewMetadata) { key ->
			ImageViewScreen(
				coverArtId = key.coverArtId,
				title = key.title,
				sharedTransitionKey = key.sharedTransitionKey
			)
		}
		entry<Screen.Chat> {
			ChatScreen()
		}
		entry<Screen.NowPlaying>(
			metadata = NowPlayingSceneStrategy.bottomSheet(maxWidth = Dp.Unspecified)
		) {
			NowPlayingScreen()
		}
		entry<Screen.Lyrics>(metadata = NowPlayingSceneStrategy.bottomSheet(isTransparent = true)) {
			val player = koinInject<PlayerRepository>()
			val playerState by player.uiState.collectAsStateWithLifecycle()
			val song = playerState.currentSong
			LyricsScreen(song)
		}
		entry<Screen.CollectionDetail>(metadata = detailPane("root")) { key ->
			CollectionDetailScreen(key.collectionId)
		}
		entry<Screen.Search>(metadata = navtabMetadata) { key ->
			SearchScreen(key.nested)
		}
		entry<Screen.ShareList> {
			ShareListScreen()
		}
		entry<Screen.ArtistDetail> { key ->
			ArtistDetailScreen(key.artist)
		}

		entry<Screen.Statistics>(metadata = navtabMetadata) { key ->
			StatisticsScreen(key.nested)
		}

		// settings
		entry<Screen.Settings.Root>(metadata = listPane("settings")) {
			MainSettingsScreen()
		}
		entry<Screen.Settings.Appearance>(metadata = detailPane("settings")) {
			AppearanceSettingsScreen()
		}
		entry<Screen.Settings.BottomAppBar>(metadata = detailPane("settings")) {
			BottomBarSettingsScreen()
		}
		entry<Screen.Settings.NowPlaying>(metadata = detailPane("settings")) {
			NowPlayingSettingsScreen()
		}
		entry<Screen.Settings.Playback>(metadata = detailPane("settings")) {
			PlaybackSettingsScreen()
		}
		entry<Screen.Settings.Effects>(metadata = detailPane("settings")) {
			AudioEffectsSettingsScreen()
		}
		entry<Screen.Settings.Developer>(metadata = detailPane("settings")) {
			DeveloperSettingsScreen()
		}
		entry<Screen.Settings.Diagnostics> {
			DiagnosticsSettingsScreen()
		}
		entry<Screen.Settings.About>(metadata = detailPane("settings")) {
			AboutSettingsScreen()
		}
		entry<Screen.Settings.DataStorage>(metadata = detailPane("settings")) {
			DataStorageSettingsScreen()
		}
		entry<Screen.Settings.LocalLibrary> {
			LocalLibrarySettingsScreen()
		}
		entry<Screen.Settings.Fonts> {
			FontsSettingsScreen()
		}
		entry<Screen.Settings.Themes> {
			ThemesSettingsScreen()
		}
		entry<Screen.Settings.ConnectionOptions> {
			ConnectionOptionsSettingsScreen()
		}
		entry<Screen.Settings.AlternativeAddresses> {
			AlternativeAddressesSettingsScreen()
		}
		entry<Screen.Settings.CustomHeaders> {
			CustomHeadersSettingsScreen()
		}
		entry<Screen.Settings.StreamingQuality> {
			StreamingQualitySettingsScreen()
		}
		entry<Screen.Settings.Scrobbling> {
			ScrobblingSettingsScreen()
		}
		entry<Screen.Settings.DownloadQuality> {
			DownloadQualitySettingsScreen()
		}
		entry<Screen.Settings.Logs> {
			LogsSettingsScreen()
		}
		entry<Screen.Settings.AppIcon>(metadata = detailPane("settings")) {
			AppIconSettingsScreen()
		}
		entry<Screen.Settings.Equalizer> {
			EqualizerSettingsScreen()
		}
	}
}
