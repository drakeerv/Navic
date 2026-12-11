/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.ui.screen.artist.component

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.fromHtml
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import paige.navic.R
import paige.navic.core.ui.component.MarqueeText
import paige.navic.icons.Icons
import paige.navic.icons.outlined.External
import paige.navic.ui.component.dialog.LinkConfirmationDialog
import paige.navic.ui.component.sheet.ModalBottomSheet
import java.text.NumberFormat

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArtistBioSheet(
	artistName: String,
	biography: String?,
	externalUrl: String?,
	listeners: Long?,
	location: String?,
	bornYear: String?,
	yearsActive: String?,
	genres: List<String>,
	presented: Boolean,
	onDismissRequest: () -> Unit
) {
	if (!presented || biography.isNullOrBlank()) return
	val uriHandler = LocalUriHandler.current
	var linkToOpen by rememberSaveable { mutableStateOf<String?>(null) }
	val linkInteractionListener = remember {
		LinkInteractionListener { link ->
			(link as? LinkAnnotation.Url)?.let { linkToOpen = it.url }
		}
	}
	val linkColor = MaterialTheme.colorScheme.primary
	val bioText = remember(biography, linkColor, linkInteractionListener) {
		biography.asAnnotatedBio(linkColor, linkInteractionListener)
	}
	val scrollState = rememberScrollState()
	val backgroundColor = BottomSheetDefaults.ContainerColor
	val shadowHeightPx = with(LocalDensity.current) { 48.dp.toPx() }

	val scrolled by remember { derivedStateOf { scrollState.value > 0 } }
	val shadowAlpha by animateFloatAsState(
		targetValue = if (scrolled) 1f else 0f,
		animationSpec = tween(durationMillis = 200),
		label = "shadowAlpha"
	)

	ModalBottomSheet(
		onDismissRequest = onDismissRequest,
		sheetTitle = artistName
	) {
		Column(
			modifier = Modifier
				.drawWithContent {
					drawContent()
					if (shadowAlpha > 0f) {
						drawRect(
							brush = Brush.verticalGradient(
								colors = listOf(
									backgroundColor.copy(alpha = shadowAlpha),
									Color.Transparent
								),
								startY = 0f,
								endY = shadowHeightPx
							),
							size = Size(width = size.width, height = shadowHeightPx)
						)
					}
				}
				.verticalScroll(scrollState)
		) {
			Row(
				modifier = Modifier
					.padding(
						start = 24.dp,
						end = 24.dp
					),
				verticalAlignment = Alignment.CenterVertically,
				horizontalArrangement = Arrangement.spacedBy(8.dp)
			) {
				Column(modifier = Modifier.weight(1f)) {
					MarqueeText(
						text = artistName,
						style = MaterialTheme.typography.headlineLarge.copy(
							fontWeight = FontWeight.Bold
						),
						color = MaterialTheme.colorScheme.onSurface
					)

					if (listeners != null && listeners > 0) {
						Text(
							text = pluralStringResource(
								R.plurals.count_listeners,
								listeners.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
								NumberFormat.getIntegerInstance().format(listeners)
							),
							style = MaterialTheme.typography.bodyMedium,
							color = MaterialTheme.colorScheme.onSurfaceVariant
						)
					}
				}
				if (!externalUrl.isNullOrBlank()) {
					IconButton(onClick = { uriHandler.openUri(externalUrl) }) {
						Icon(
							imageVector = Icons.Outlined.External,
							contentDescription = null
						)
					}
				}
			}

			HorizontalDivider(
				modifier = Modifier.padding(
					start = 24.dp,
					end = 24.dp,
					top = 16.dp,
					bottom = 16.dp
				)
			)

			Column(
				modifier = Modifier
					.fillMaxWidth()
					.padding(start = 24.dp, end = 24.dp, bottom = 32.dp),
				verticalArrangement = Arrangement.spacedBy(16.dp)
			) {
				val facts = buildList {
					if (!location.isNullOrBlank()) {
						add(R.string.artist_metadata_from to location)
					}
					if (!bornYear.isNullOrBlank()) {
						add(R.string.artist_metadata_born to bornYear)
					} else if (!yearsActive.isNullOrBlank()) {
						add(R.string.artist_metadata_active to yearsActive)
					}
				}
				if (facts.isNotEmpty()) {
					Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
						facts.forEach { [label, value] ->
							Column(modifier = Modifier.weight(1f)) {
								Text(
									text = stringResource(label),
									style = MaterialTheme.typography.bodyMedium,
									color = MaterialTheme.colorScheme.onSurfaceVariant
								)
								Text(
									text = value,
									style = MaterialTheme.typography.titleMedium,
									color = MaterialTheme.colorScheme.onSurface
								)
							}
						}
					}
				}

				if (genres.isNotEmpty()) {
					Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
						Text(
							text = stringResource(R.string.artist_metadata_genre),
							style = MaterialTheme.typography.bodyMedium,
							color = MaterialTheme.colorScheme.onSurfaceVariant
						)
						FlowRow(
							horizontalArrangement = Arrangement.spacedBy(8.dp)
						) {
							genres.forEach { genre ->
								SuggestionChip(
									onClick = {},
									label = { Text(genre) }
								)
							}
						}
					}
				}

				Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
					Text(
						text = stringResource(R.string.artist_metadata_about),
						style = MaterialTheme.typography.titleLargeEmphasized,
						color = MaterialTheme.colorScheme.onSurface
					)
					SelectionContainer {
						Text(
							text = bioText,
							style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
							color = MaterialTheme.colorScheme.onSurfaceVariant
						)
					}
				}
			}
		}
	}

	LinkConfirmationDialog(
		linkToOpen = linkToOpen,
		onDismissRequest = { linkToOpen = null }
	)
}

private val BIO_HTML_TAG_REGEX = Regex("""<(br|p|b|strong|i|em|u|a)\b""", RegexOption.IGNORE_CASE)

private fun String.asAnnotatedBio(
	linkColor: Color,
	linkInteractionListener: LinkInteractionListener
): AnnotatedString {
	if (!BIO_HTML_TAG_REGEX.containsMatchIn(this)) return AnnotatedString(this)
	return AnnotatedString.fromHtml(
		this,
		linkStyles = TextLinkStyles(
			style = SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)
		),
		linkInteractionListener = linkInteractionListener
	)
}
