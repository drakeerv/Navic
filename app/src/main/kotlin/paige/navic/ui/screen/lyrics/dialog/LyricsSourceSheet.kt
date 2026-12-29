/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.ui.screen.lyrics.dialog

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.ToggleButtonShapes
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import paige.navic.R
import paige.navic.core.ui.component.SegmentedListItem
import paige.navic.core.ui.component.SegmentedListItemDefaults
import paige.navic.designsystem.theme.NavicTheme
import paige.navic.domain.model.lyrics.LyricsCandidate
import paige.navic.domain.model.lyrics.LyricsProvider
import paige.navic.domain.model.lyrics.LyricsResult
import paige.navic.domain.model.lyrics.LyricsSyncType
import paige.navic.domain.repository.LyricsRepository
import paige.navic.icons.Icons
import paige.navic.icons.outlined.Check
import paige.navic.icons.outlined.Lyrics
import paige.navic.icons.outlined.Refresh
import paige.navic.ui.component.sheet.ModalBottomSheet
import paige.navic.ui.component.sheet.SheetDragHandle
import paige.navic.ui.screen.lyrics.viewmodel.LyricsSourcePickerState
import paige.navic.ui.theme.ThemeConstants
import paige.navic.ui.util.formatLyricsProviderName
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LyricsSourceSheet(
	state: LyricsSourcePickerState,
	activeLyrics: LyricsResult?,
	songDurationMs: Long,
	onSelectProvider: (String) -> Unit,
	onRefreshProvider: (String) -> Unit,
	onRefetchAll: () -> Unit,
	onSelectCandidate: (LyricsCandidate) -> Unit,
	onDismissRequest: () -> Unit
) {
	NavicTheme {
		val title = stringResource(R.string.title_lyrics_sources)
		val selectedProviderKey = state.selectedProviderKey
		val selectedProvider = state.providers.firstOrNull { it.key == selectedProviderKey }
		val isSelectedLoading =
			selectedProviderKey != null && selectedProviderKey in state.loadingProviders
		val isRefreshing = state.isRefetchingAll || isSelectedLoading
		val candidates = selectedProviderKey?.let { state.candidatesByProvider[it] }

		val handleRefetch = {
			if (selectedProvider != null && !selectedProvider.enabled) {
				onRefreshProvider(selectedProvider.key)
			} else {
				onRefetchAll()
			}
		}

		ModalBottomSheet(
			onDismissRequest = onDismissRequest,
			sheetTitle = title,
			containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
			dragHandle = { SheetDragHandle() }
		) {
			Column(
				modifier = Modifier
					.fillMaxWidth()
					.padding(top = ThemeConstants.TopSpacer, bottom = 16.dp)
			) {
				Row(
					modifier = Modifier
						.fillMaxWidth()
						.padding(horizontal = 16.dp),
					verticalAlignment = Alignment.CenterVertically,
					horizontalArrangement = Arrangement.spacedBy(12.dp)
				) {
					Column(modifier = Modifier.weight(1f)) {
						Text(
							text = title,
							style = MaterialTheme.typography.headlineSmall
						)
						val subtitleText = when {
							selectedProvider != null && !selectedProvider.enabled ->
								stringResource(R.string.info_lyrics_disabled_provider_note)

							activeLyrics != null -> stringResource(
								R.string.info_lyrics_provider,
								formatLyricsProviderName(activeLyrics.providerName)
							)

							else -> stringResource(R.string.subtitle_configure_lyric_providers)
						}
						Text(
							text = subtitleText,
							style = MaterialTheme.typography.bodySmall,
							color = MaterialTheme.colorScheme.onSurfaceVariant,
							maxLines = 1,
							overflow = TextOverflow.Ellipsis
						)
					}

					FilledTonalIconButton(
						onClick = handleRefetch,
						enabled = !isRefreshing
					) {
						if (isRefreshing) {
							CircularProgressIndicator(
								modifier = Modifier.size(18.dp),
								strokeWidth = 2.dp
							)
						} else {
							Icon(
								imageVector = Icons.Outlined.Refresh,
								contentDescription = stringResource(R.string.action_refetch)
							)
						}
					}
				}

				Spacer(Modifier.height(14.dp))

				Row(
					modifier = Modifier
						.fillMaxWidth()
						.horizontalScroll(rememberScrollState())
						.padding(horizontal = 16.dp),
					horizontalArrangement = Arrangement.spacedBy(
						ButtonGroupDefaults.ConnectedSpaceBetween,
						Alignment.CenterHorizontally
					)
				) {
					state.providers.forEachIndexed { index, provider ->
						val checked = provider.key == selectedProviderKey
						val count = state.candidatesByProvider[provider.key]?.size
						val shapes = when {
							state.providers.size == 1 -> ToggleButtonShapes(
								shape = ToggleButtonDefaults.shape,
								pressedShape = ToggleButtonDefaults.pressedShape,
								checkedShape = ToggleButtonDefaults.checkedShape
							)

							index == 0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
							index == state.providers.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
							else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
						}
						ToggleButton(
							checked = checked,
							onCheckedChange = { onSelectProvider(provider.key) },
							shapes = shapes,
							colors = ToggleButtonDefaults.colors(
								containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
							),
							modifier = Modifier.semantics { role = Role.RadioButton }
						) {
							if (checked) {
								Icon(
									imageVector = Icons.Outlined.Check,
									contentDescription = null,
									modifier = Modifier.size(ToggleButtonDefaults.IconSize)
								)
								Spacer(Modifier.size(ToggleButtonDefaults.IconSpacing))
							}
							Text(
								text = providerTabLabel(provider.key),
								maxLines = 1
							)
							if (count != null && count > 0) {
								Spacer(Modifier.width(6.dp))
								Surface(
									shape = MaterialTheme.shapes.extraLarge,
									color = if (checked) {
										MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.2f)
									} else {
										MaterialTheme.colorScheme.surfaceContainerHighest
									}
								) {
									Text(
										text = count.toString(),
										style = MaterialTheme.typography.labelSmall,
										fontWeight = FontWeight.SemiBold,
										modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
									)
								}
							}
						}
					}
				}

				Spacer(Modifier.height(14.dp))

				val contentState = when {
					isSelectedLoading || (state.isRefetchingAll && candidates == null) -> 0
					candidates.isNullOrEmpty() -> 1
					else -> 2
				}

				AnimatedContent(
					targetState = contentState to selectedProviderKey,
					transitionSpec = { fadeIn() togetherWith fadeOut() },
					modifier = Modifier
						.fillMaxWidth()
						.heightIn(min = 168.dp, max = 420.dp),
					label = "lyrics_source_candidates"
				) { [mode, _] ->
					when (mode) {
						0 -> {
							Box(
								modifier = Modifier
									.fillMaxWidth()
									.height(168.dp),
								contentAlignment = Alignment.Center
							) {
								ContainedLoadingIndicator(Modifier.size(48.dp))
							}
						}

						1 -> {
							Column(
								modifier = Modifier
									.fillMaxWidth()
									.height(168.dp)
									.padding(horizontal = 24.dp),
								horizontalAlignment = Alignment.CenterHorizontally,
								verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)
							) {
								Icon(
									imageVector = Icons.Outlined.Lyrics,
									contentDescription = null,
									tint = MaterialTheme.colorScheme.onSurfaceVariant,
									modifier = Modifier.size(32.dp)
								)
								Text(
									text = stringResource(R.string.info_no_lyrics_from_provider),
									style = MaterialTheme.typography.bodyMedium,
									color = MaterialTheme.colorScheme.onSurfaceVariant
								)
							}
						}

						else -> {
							val list = candidates.orEmpty()
							LazyColumn(
								contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp),
								verticalArrangement = Arrangement.spacedBy(
									SegmentedListItemDefaults.segmentedGap()
								)
							) {
								itemsIndexed(
									items = list,
									key = { _, candidate -> candidate.id }
								) { index, candidate ->
									val isSelected =
										activeLyrics != null &&
											activeLyrics.providerName == candidate.providerName &&
											activeLyrics.rawContent?.trim() == candidate.rawContent.trim()
									LyricsCandidateRow(
										candidate = candidate,
										songDurationMs = songDurationMs,
										isSelected = isSelected,
										index = index,
										count = list.size,
										onClick = { onSelectCandidate(candidate) }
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

@Composable
private fun LyricsCandidateRow(
	candidate: LyricsCandidate,
	songDurationMs: Long,
	isSelected: Boolean,
	index: Int,
	count: Int,
	onClick: () -> Unit
) {
	val metaParts = buildList {
		candidate.subtitle?.let { add(it) }
		candidate.durationMs?.let { candidateMs ->
			add(formatDurationWithDelta(candidateMs, songDurationMs))
		}
	}

	val colors = if (isSelected) {
		SegmentedListItemDefaults.segmentedTonalColors()
	} else {
		SegmentedListItemDefaults.segmentedColors(
			containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
		)
	}

	SegmentedListItem(
		selected = isSelected,
		onClick = onClick,
		shapes = SegmentedListItemDefaults.segmentedShapes(index = index, count = count),
		colors = colors,
		overlineContent = {
			SyncTypeBadge(
				syncType = candidate.syncType,
				onSelectedContainer = isSelected
			)
		},
		supportingContent = if (metaParts.isNotEmpty()) {
			{
				Text(
					text = metaParts.joinToString(" • "),
					maxLines = 2,
					overflow = TextOverflow.Ellipsis
				)
			}
		} else {
			null
		},
		trailingContent = if (isSelected) {
			{
				Icon(
					imageVector = Icons.Outlined.Check,
					contentDescription = null,
					modifier = Modifier.size(20.dp)
				)
			}
		} else {
			null
		},
		content = {
			Text(
				text = candidate.title ?: formatLyricsProviderName(candidate.providerName),
				fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
				maxLines = 1,
				overflow = TextOverflow.Ellipsis
			)
		}
	)
}

@Composable
private fun SyncTypeBadge(
	syncType: LyricsSyncType,
	onSelectedContainer: Boolean
) {
	val [labelRes, bgColor, fgColor] = when (syncType) {
		LyricsSyncType.WORD_SYNCED -> Triple(
			R.string.info_lyrics_sync_word,
			if (onSelectedContainer) {
				MaterialTheme.colorScheme.primary
			} else {
				MaterialTheme.colorScheme.primaryContainer
			},
			if (onSelectedContainer) {
				MaterialTheme.colorScheme.onPrimary
			} else {
				MaterialTheme.colorScheme.onPrimaryContainer
			}
		)

		LyricsSyncType.LINE_SYNCED -> Triple(
			R.string.info_lyrics_sync_line,
			MaterialTheme.colorScheme.tertiaryContainer,
			MaterialTheme.colorScheme.onTertiaryContainer
		)

		LyricsSyncType.UNSYNCED -> Triple(
			R.string.info_lyrics_sync_plain,
			MaterialTheme.colorScheme.surfaceContainerHighest,
			MaterialTheme.colorScheme.onSurfaceVariant
		)
	}

	Surface(
		shape = MaterialTheme.shapes.extraLarge,
		color = bgColor,
		contentColor = fgColor
	) {
		Text(
			text = stringResource(labelRes),
			style = MaterialTheme.typography.labelSmall,
			fontWeight = FontWeight.SemiBold,
			modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
		)
	}
}

private fun formatDurationWithDelta(candidateMs: Long, songMs: Long): String {
	val totalSeconds = (candidateMs / 1000L).coerceAtLeast(0L)
	val formatted = "${totalSeconds / 60}:${(totalSeconds % 60).toString().padStart(2, '0')}"
	if (songMs <= 0L) return formatted
	val diffSeconds = ((candidateMs - songMs) / 1000L)
	return when {
		abs(diffSeconds) <= 1L -> formatted
		diffSeconds > 0L -> "$formatted (+${diffSeconds}s)"
		else -> "$formatted (${diffSeconds}s)"
	}
}

private fun providerTabLabel(key: String): String = when (key) {
	LyricsProvider.Id.SERVER_PROVIDED.name -> "Server"
	LyricsProvider.Id.LRCLIB.name -> "LRCLIB"
	LyricsProvider.Id.LYRICS_PLUS.name -> "LyricsPlus"
	LyricsRepository.PROVIDER_LOCAL_FILE -> "File"
	LyricsRepository.PROVIDER_EMBEDDED -> "Embedded"
	else -> formatLyricsProviderName(key)
}
