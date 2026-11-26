/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.ui.screen.collection.component

import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.dropUnlessResumed
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import org.koin.compose.koinInject
import paige.navic.R
import paige.navic.core.navigation.LocalNavStack
import paige.navic.core.navigation.Screen
import paige.navic.core.ui.component.StarredTitle
import paige.navic.designsystem.theme.preferredFont
import paige.navic.di.LocalSharedTransitionScope
import paige.navic.domain.model.DomainAlbum
import paige.navic.domain.model.DomainPlaylist
import paige.navic.domain.model.DomainSongCollection
import paige.navic.performance.PerformanceMonitor
import paige.navic.ui.component.common.CoverArt
import paige.navic.ui.component.common.CoverArtPlaceholderIcon
import paige.navic.ui.component.sheet.ModalBottomSheet
import paige.navic.ui.util.EmphasizedDecelerateEasing

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CollectionDetailScreenHeadingRow(
	collection: DomainSongCollection,
	titleAlpha: () -> Float,
	embedded: Boolean = false,
	isCoverAbsent: Boolean = false
) {
	val performanceMonitor = koinInject<PerformanceMonitor>()
	val performanceMode by performanceMonitor.mode.collectAsStateWithLifecycle()

	val backStack = LocalNavStack.current
	val sharedTransitionKey = "${collection.id}-cover"

	val montageCoverArtIds = if (isCoverAbsent && collection is DomainPlaylist) {
		collection.songs
			.mapNotNull { it.coverArtId }
			.filter { it.isNotBlank() }
			.distinct()
			.take(4)
	} else {
		emptyList()
	}
	val showMontage = montageCoverArtIds.isNotEmpty()

	with(LocalSharedTransitionScope.current) {
		CoverArt(
			coverArtId = if (showMontage) null else collection.coverArtId,
			montageCoverArtIds = montageCoverArtIds,
			coverVersion = (collection as? DomainPlaylist)
				?.modifiedAt
				?.toEpochMilliseconds()
				?.toString(),
			contentDescription = collection.name,
			placeholderIcon = when (collection) {
				is DomainPlaylist -> CoverArtPlaceholderIcon.Playlist
				else -> CoverArtPlaceholderIcon.Album
			},
			modifier = Modifier
				.widthIn(0.dp, 420.dp)
				.padding(horizontal = 64.dp)
				.aspectRatio(1f)
				.then(
					if (embedded) {
						Modifier
					} else {
						Modifier.sharedElement(
							sharedContentState = this@with.rememberSharedContentState(
								sharedTransitionKey
							),
							boundsTransform = BoundsTransform { _, _ ->
								if (performanceMode.allowsLayoutAnimations) {
									tween(
										durationMillis = 500,
										easing = EmphasizedDecelerateEasing
									)
								} else {
									snap(200)
								}
							},
							animatedVisibilityScope = LocalNavAnimatedContentScope.current
						)
					}
				)
				.graphicsLayer { alpha = titleAlpha() },
			crossfadeMs = 0,
			onClick = if (embedded || showMontage) null else collection.coverArtId?.let { coverArtId ->
				dropUnlessResumed {
					backStack.add(
						Screen.ImageView(
							coverArtId = coverArtId,
							title = collection.name ?: "[unknown album]",
							sharedTransitionKey = sharedTransitionKey
						)
					)
				}
			}
		)
		Column(
			modifier = Modifier
				.padding(horizontal = 31.dp)
				.padding(top = 10.dp, bottom = 8.dp)
				.graphicsLayer { alpha = titleAlpha() },
			horizontalAlignment = Alignment.CenterHorizontally
		) {
			StarredTitle(
				starred = (collection as? DomainAlbum)?.starredAt != null
			) {
				Text(
					text = collection.name ?: "[unknown album]",
					style = MaterialTheme.typography.headlineSmall,
					textAlign = TextAlign.Center,
					modifier = Modifier.weight(1f, fill = false)
				)
			}
			val subtitle = when (collection) {
				is DomainAlbum -> collection.displayArtist ?: collection.artistName
				is DomainPlaylist -> collection.comment
			}
			subtitle?.let { subtitle ->
				if (collection is DomainAlbum) {
					Text(
						text = subtitle,
						color = MaterialTheme.colorScheme.primary,
						modifier = Modifier
							.clickable(
								onClick = dropUnlessResumed {
									collection.artistId.let { id ->
										backStack.add(Screen.ArtistDetail(id))
									}
								}
							)
							.sizeIn(maxWidth = 300.dp),
						style = MaterialTheme.typography.bodyMedium,
						fontFamily = FontFamily.preferredFont(grade = 100, round = 100f),
						overflow = TextOverflow.Ellipsis,
						maxLines = 1
					)
				} else {
					val preview = subtitle.replace('\n', ' ')
					var overflowing by remember(preview) { mutableStateOf(false) }
					var showDescription by remember(preview) { mutableStateOf(false) }
					Row(
						modifier = Modifier.sizeIn(maxWidth = 300.dp),
						verticalAlignment = Alignment.CenterVertically,
						horizontalArrangement = Arrangement.spacedBy(4.dp)
					) {
						Text(
							text = preview,
							color = MaterialTheme.colorScheme.onSurfaceVariant,
							modifier = Modifier.weight(1f, fill = false),
							style = MaterialTheme.typography.bodyMedium,
							fontFamily = FontFamily.preferredFont(grade = 100, round = 100f),
							overflow = TextOverflow.Ellipsis,
							maxLines = 1,
							onTextLayout = { result -> overflowing = result.hasVisualOverflow }
						)
						if (overflowing) {
							Text(
								text = stringResource(R.string.action_more),
								color = MaterialTheme.colorScheme.primary,
								style = MaterialTheme.typography.bodyMedium,
								fontFamily = FontFamily.preferredFont(grade = 100, round = 100f),
								modifier = Modifier.clickable { showDescription = true }
							)
						}
					}
					if (showDescription) {
						ModalBottomSheet(
							onDismissRequest = { showDescription = false },
							sheetTitle = collection.name
						) {
							SelectionContainer(
								modifier = Modifier
									.padding(
										start = 24.dp,
										end = 24.dp,
										bottom = 24.dp
									)
									.fillMaxWidth()
									.verticalScroll(rememberScrollState())
							) {
								Text(
									text = subtitle,
									modifier = Modifier.fillMaxWidth(),
									style = MaterialTheme.typography.bodyMedium
								)
							}
						}
					}
				}
			}
			Text(
				text = buildAnnotatedString {
					if (collection is DomainAlbum) {
						append(
							"${collection.genre ?: stringResource(R.string.info_unknown_genre)} • ${
								collection.year ?: stringResource(
									R.string.info_unknown_year
								)
							}"
						)
					} else {
						val owner = (collection as DomainPlaylist).owner

						if (owner != null) {
							val byAuthor = stringResource(
								R.string.subtitle_playlist_by_author,
								owner
							)
							append(byAuthor)
							val start = byAuthor.indexOf(owner)
							if (start >= 0) {
								addStyle(
									SpanStyle(color = MaterialTheme.colorScheme.primary),
									start,
									start + owner.length
								)
							}
						} else {
							append(
								stringResource(R.string.subtitle_playlist)
							)
						}
					}
				},
				color = MaterialTheme.colorScheme.onSurfaceVariant,
				style = MaterialTheme.typography.bodySmall,
				fontFamily = FontFamily.preferredFont(grade = 100, round = 100f),
				overflow = TextOverflow.Ellipsis,
				maxLines = 1
			)
		}
	}
}
