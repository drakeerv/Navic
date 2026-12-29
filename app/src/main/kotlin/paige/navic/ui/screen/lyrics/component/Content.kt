/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.ui.screen.lyrics.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.plus
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.delay
import org.koin.compose.koinInject
import paige.navic.R
import paige.navic.core.common.compat.PlatformSupport
import paige.navic.core.ui.component.backwardsCompatibleBlur
import paige.navic.domain.model.lyrics.LyricsResult
import paige.navic.domain.model.util.calculateWordProgress
import paige.navic.playback.PlayerRepository
import paige.navic.preferences.PreferenceManager
import paige.navic.ui.screen.lyrics.model.LyricsRow
import paige.navic.ui.screen.lyrics.model.buildLyricsRows
import paige.navic.ui.util.formatLyricsProviderName
import kotlin.math.abs
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

private const val SCROLL_LEAD_MS = 300L
private const val ANCHOR_FRACTION = 0.5f
private val OVERSCAN = 240.dp

private fun findRow(rows: List<LyricsRow>, t: Long): Int {
	var low = 0
	var high = rows.size - 1
	var ans = -1
	while (low <= high) {
		val mid = (low + high) ushr 1
		if (rows[mid].startMs <= t) {
			ans = mid
			low = mid + 1
		} else {
			high = mid - 1
		}
	}
	if (ans == -1) return -1
	return when (val row = rows[ans]) {
		is LyricsRow.Line -> ans
		is LyricsRow.Interlude -> if (t < row.endMs) ans else -1
	}
}

@Composable
fun LyricsScreenContent(
	data: LyricsResult?,
	onRefresh: () -> Unit,
	onOpenSources: () -> Unit,
	isSelecting: Boolean,
	selectedIndices: ImmutableList<Int>,
	onAddSelectedIndex: (Int) -> Unit,
	onRemoveSelectedIndex: (Int) -> Unit,
	onRestartAtIndex: (Int) -> Unit,
	duration: Duration,
	fallbackPositionMs: () -> Long,
	contentPadding: PaddingValues,
) {
	val context = LocalContext.current
	val density = LocalDensity.current
	val player = koinInject<PlayerRepository>()
	val preferenceManager = koinInject<PreferenceManager>()

	val anchorState = player.playbackPositionAnchor.collectAsStateWithLifecycle()
	val clockState = rememberLyricClock(
		anchorState = anchorState,
		fallbackPositionMs = fallbackPositionMs,
		lyricsOffsetMs = preferenceManager.lyricsOffsetMs,
	)

	val listState = rememberLazyListState()
	val isDragged by listState.interactionSource.collectIsDraggedAsState()
	val cascade = rememberLyricsCascade()

	val lyrics = data?.lines
	val isSynced = data?.isSynced == true
	val providerName = data?.providerName
	val maxSelectionChars = 150
	fun totalSelectedChars(): Int =
		selectedIndices.sumOf { lyrics?.getOrNull(it)?.text?.length ?: 0 }

	val rows = remember(lyrics, isSynced) {
		buildLyricsRows(lyrics, isSynced)
	}

	if (lyrics.isNullOrEmpty()) return LyricsScreenPlaceholder(
		onRefresh = onRefresh,
		onOpenSources = onOpenSources
	)

	val activeRowIndex by remember(rows, isSynced) {
		derivedStateOf {
			if (!isSynced) -1 else findRow(rows, clockState.value)
		}
	}
	val scrollRowIndex by remember(rows, isSynced) {
		derivedStateOf {
			if (!isSynced) -1 else findRow(rows, clockState.value + SCROLL_LEAD_MS)
		}
	}

	val lyricsAutoscroll = preferenceManager.lyricsAutoscroll && !isSelecting && isSynced

	var userHold by remember { mutableStateOf(value = false) }
	LaunchedEffect(isDragged) {
		if (isDragged) {
			cascade.clear()
			userHold = true
		} else if (userHold) {
			delay(3000.milliseconds)
			userHold = false
		}
	}

	LaunchedEffect(scrollRowIndex, userHold) {
		if (!lyricsAutoscroll || userHold || (scrollRowIndex < 0)) return@LaunchedEffect

		val isReduceMotion = PlatformSupport.isReduceMotionEnabled(context)
		val layoutInfo = listState.layoutInfo
		val overscanPx = with(density) { OVERSCAN.toPx() }
		val target = overscanPx + (layoutInfo.viewportSize.height - overscanPx) * ANCHOR_FRACTION
		val activeItem = layoutInfo.visibleItemsInfo
			.firstOrNull { it.index == scrollRowIndex }

		if (activeItem != null) {
			val itemCenter = activeItem.offset + activeItem.size / 2f
			val distance = itemCenter - layoutInfo.viewportStartOffset - target

			if (abs(distance) > with(density) { 4.dp.toPx() }) {
				val consumed = listState.scrollBy(distance)
				if (!isReduceMotion) cascade.push(consumed, scrollRowIndex)
			}
		} else {
			val scrollOffset = (layoutInfo.beforeContentPadding - target).toInt()

			if (isReduceMotion) {
				listState.scrollToItem(index = scrollRowIndex, scrollOffset = scrollOffset)
			} else {
				listState.animateScrollToItem(index = scrollRowIndex, scrollOffset = scrollOffset)
			}
		}
	}

	val blurSpec = if (PlatformSupport.SUPPORTS_COMPOSE_BLUR) {
		spring<Dp>(stiffness = Spring.StiffnessLow)
	} else {
		snap()
	}

	LazyColumn(
		modifier = Modifier
			.fillMaxSize()
			.layout { measurable, constraints ->
				val extra = OVERSCAN.roundToPx()
				val height = constraints.maxHeight + extra
				val placeable = measurable.measure(
					constraints.copy(minHeight = height, maxHeight = height),
				)
				layout(placeable.width, constraints.maxHeight) {
					placeable.place(0, -extra)
				}
			},
		state = listState,
		contentPadding = contentPadding + PaddingValues(top = OVERSCAN + 16.dp),
	) {
		itemsIndexed(
			items = rows,
			key = { _, row ->
				when (row) {
					is LyricsRow.Line -> "line_${row.originalIndex}"
					is LyricsRow.Interlude -> "interlude_${row.startMs}"
				}
			},
		) { rowIndex, row ->
			when (row) {
				is LyricsRow.Interlude -> {
					InterludeDots(
						startMs = row.startMs,
						endMs = row.endMs,
						clock = clockState,
						modifier = Modifier.graphicsLayer {
							translationY = cascade.offsetFor(rowIndex)
						},
					)
				}
				is LyricsRow.Line -> {
					val index = row.originalIndex
					val line = row.line

					val isActive = !isSynced || rowIndex == activeRowIndex
					val isSelected = selectedIndices.contains(index)
					val distance = abs(rowIndex - activeRowIndex)

					val lineBackgroundColor by animateColorAsState(
						targetValue = if (isSelected) {
							MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
						} else {
							MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0f)
						},
					)
					val lineBlurRadius by animateDpAsState(
						targetValue = when {
							isSelecting -> 0.dp
							!isSynced -> 0.dp
							userHold -> 0.dp
							isActive -> 0.dp
							distance == 1 -> 0.75.dp
							distance == 2 -> 1.5.dp
							else -> 2.5.dp
						},
						animationSpec = blurSpec,
					)

					val highlight = if (isSelecting) isSelected else isActive
					val hasWords = !line.words.isNullOrEmpty()

					val progress by remember(line, index, isActive, isSelecting, isSelected, isSynced) {
						derivedStateOf {
							when {
								isSelecting -> if (isSelected) 1f else 0f
								!isSynced -> 1f
								!isActive -> 0f
								else -> {
									val ms = clockState.value.milliseconds
									line.words?.takeIf { it.isNotEmpty() }?.calculateWordProgress(line.text, ms)
										?: run {
											val lineTime = line.time ?: 0.milliseconds
											val preEmphasis = 200.milliseconds
											val nextTime = lyrics.getOrNull(index + 1)?.time ?: duration
											val lineDuration = (nextTime - lineTime).coerceAtLeast(1.milliseconds)
											val effectiveStart = lineTime - preEmphasis
											val effectiveDuration = lineDuration + preEmphasis
											when {
												ms < effectiveStart -> 0f
												ms >= effectiveStart + effectiveDuration -> 1f
												else -> ((ms - effectiveStart) / effectiveDuration)
													.toFloat()
													.coerceIn(0f, 1f)
											}
										}
								}
							}
						}
					}

					LyricsScreenKaraokeText(
						line = line,
						clock = clockState,
						progress = progress,
						isActive = highlight,
						isSynced = isSynced,
						isSelecting = isSelecting,
						isBeatByBeat = hasWords || preferenceManager.lyricsFakeBeatByBeat,
						onClick = {
							if (isSelecting) {
								val lineTextLength = line.text.length
								if (selectedIndices.isEmpty()) {
									if (lineTextLength <= maxSelectionChars) {
										onAddSelectedIndex(index)
									}
								} else {
									if (index in selectedIndices) {
										val isEndpoint =
											index == selectedIndices.first() || index == selectedIndices.last()

										if (isEndpoint) {
											onRemoveSelectedIndex(index)
										} else {
											onRestartAtIndex(index)
										}
									} else {
										val minIndex = selectedIndices.minOrNull() ?: index
										val maxIndex = selectedIndices.maxOrNull() ?: index
										val isAdjacent = index == minIndex - 1 || index == maxIndex + 1
										val newChars = totalSelectedChars() + lineTextLength

										if (newChars <= maxSelectionChars) {
											if (isAdjacent) {
												onAddSelectedIndex(index)
											} else {
												onRestartAtIndex(index)
											}
										}
									}
								}
							} else {
								val time = line.time
								if (time != null) {
									player.seek(time.inWholeMilliseconds)
									if (player.uiState.value.isPaused) {
										player.resume()
									}
								}
							}
						},
						modifier = Modifier
							.graphicsLayer {
								translationY = cascade.offsetFor(rowIndex)
								clip = false
							}
							.padding(horizontal = 28.dp, vertical = 16.dp)
							.then(
								if (lineBlurRadius > 0.dp && !isSelecting && preferenceManager.lyricsBlur) {
									Modifier.backwardsCompatibleBlur(lineBlurRadius)
								} else {
									Modifier
								}
							)
							.background(lineBackgroundColor, MaterialTheme.shapes.medium),
					)
				}
			}
		}
		providerName?.let { name ->
			item {
				Text(
					text = stringResource(
						R.string.info_lyrics_provider,
						formatLyricsProviderName(name)
					),
					textAlign = TextAlign.Center,
					color = MaterialTheme.colorScheme.onSurfaceVariant,
					modifier = Modifier
						.fillMaxWidth()
						.clickable(onClick = onOpenSources)
						.padding(vertical = 12.dp)
						.graphicsLayer { translationY = cascade.offsetFor(rows.size) },
				)
			}
		}
	}
}
