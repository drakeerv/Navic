/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.ui.screen.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.plus
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import paige.navic.R
import paige.navic.core.common.compat.PlatformSupport
import paige.navic.core.ui.component.SegmentedListItem
import paige.navic.core.ui.component.SegmentedListItemDefaults
import paige.navic.core.ui.component.SwipeToDismissBox
import paige.navic.core.ui.component.toolbar.NestedTopBar
import paige.navic.designsystem.theme.googleSans
import paige.navic.designsystem.theme.oneUiSans
import paige.navic.domain.model.settings.FontOption
import paige.navic.icons.Icons
import paige.navic.icons.outlined.Add
import paige.navic.icons.outlined.Check
import paige.navic.icons.outlined.Delete
import paige.navic.preferences.PreferenceManager
import paige.navic.ui.screen.settings.viewmodel.FontsSettingsViewModel
import java.io.File

@Composable
fun FontsSettingsScreen() {
	val viewModel = koinViewModel<FontsSettingsViewModel>()
	val fontPaths by viewModel.fontPaths.collectAsStateWithLifecycle()
	val preferenceManager = koinInject<PreferenceManager>()

	Scaffold(
		topBar = { NestedTopBar({ Text(stringResource(R.string.title_choose_font)) }) }
	) { contentPadding ->
		CompositionLocalProvider(
			LocalMinimumInteractiveComponentSize provides 0.dp
		) {
			LazyColumn(
				modifier = Modifier.selectableGroup(),
				verticalArrangement = Arrangement.spacedBy(3.dp),
				contentPadding = contentPadding + PaddingValues(
					top = 16.dp, end = 16.dp, start = 16.dp
				)
			) {
				inbuiltFonts(
					onSelectFont = {
						preferenceManager.font = it
						preferenceManager.fontPath = ""
					},
					selectedFont = preferenceManager.font
				)
				externalFonts(
					fontPaths = fontPaths,
					onSelectFont = {
						preferenceManager.font = FontOption.Custom
						preferenceManager.fontPath = it
					},
					selectedFont = preferenceManager.fontPath,
					onImportFont = viewModel::importFont,
					onDeleteFont = {
						preferenceManager.font = FontOption.GoogleSans
						preferenceManager.fontPath = ""
						viewModel.deleteFont(it)
					}
				)
			}
		}
	}
}

private fun LazyListScope.heading(resource: Int) {
	item {
		Text(
			stringResource(resource),
			style = MaterialTheme.typography.titleSmallEmphasized,
			modifier = Modifier
				.padding(horizontal = 12.dp)
				.semantics {
					heading()
				}
		)
	}
}

private fun LazyListScope.inbuiltFonts(
	onSelectFont: (FontOption) -> Unit,
	selectedFont: FontOption
) {
	val count = if (PlatformSupport.SUPPORTS_ONE_UI_SANS) 3 else 2

	heading(R.string.title_fonts_inbuilt)
	item {
		FontRow(
			fontName = "System",
			fontFamily = FontFamily.Default,
			index = 0,
			count = count,
			onClick = { onSelectFont(FontOption.System) },
			selected = selectedFont == FontOption.System
		)
	}
	item {
		FontRow(
			fontName = "Google Sans",
			fontFamily = FontFamily.googleSans(),
			index = 1,
			count = count,
			onClick = { onSelectFont(FontOption.GoogleSans) },
			selected = selectedFont == FontOption.GoogleSans
		)
		if (!PlatformSupport.SUPPORTS_ONE_UI_SANS) {
			Spacer(Modifier.height(10.dp))
		}
	}
	if (PlatformSupport.SUPPORTS_ONE_UI_SANS) {
		item {
			FontRow(
				fontName = "One UI Sans",
				fontFamily = FontFamily.oneUiSans(),
				index = 2,
				count = count,
				onClick = { onSelectFont(FontOption.OneUISans) },
				selected = selectedFont == FontOption.OneUISans
			)
			Spacer(Modifier.height(10.dp))
		}
	}
}

private fun LazyListScope.externalFonts(
	fontPaths: ImmutableList<String>,
	onSelectFont: (String) -> Unit,
	selectedFont: String,
	onImportFont: (Uri) -> Unit,
	onDeleteFont: (String) -> Unit
) {
	heading(R.string.title_fonts_external)
	itemsIndexed(fontPaths) { index, path ->
		val file = remember { File(path) }

		val dismissState = rememberSwipeToDismissBoxState()
		val scope = rememberCoroutineScope()

		val itemShape = SegmentedListItemDefaults.segmentedShapes(
			index = index,
			count = fontPaths.size,
			dismissDirection = dismissState.dismissDirection
		)

		SwipeToDismissBox(
			state = dismissState,
			onDismiss = {
				onDeleteFont(path)
				scope.launch {
					dismissState.reset()
				}
			},
			backgroundContent = {
				Box(
					modifier = Modifier
						.fillMaxSize()
						.clip(itemShape.shape)
						.background(MaterialTheme.colorScheme.errorContainer)
						.padding(horizontal = 20.dp)
				) {
					Icon(
						imageVector = Icons.Outlined.Delete,
						contentDescription = stringResource(R.string.action_delete),
						tint = MaterialTheme.colorScheme.onErrorContainer,
						modifier = Modifier.align(
							when (dismissState.dismissDirection) {
								SwipeToDismissBoxValue.StartToEnd -> Alignment.CenterStart
								else -> Alignment.CenterEnd
							}
						)
					)
				}
			}
		) {
			FontRow(
				fontName = file.name,
				fontFamily = FontFamily(Font(file)),
				index = index,
				count = fontPaths.size,
				onClick = { onSelectFont(path) },
				selected = selectedFont == path
			)
		}
	}
	item {
		val localFileChooserLauncher = rememberLauncherForActivityResult(
			contract = ActivityResultContracts.OpenDocument(),
			onResult = {
				it?.let { onImportFont(it) }
			}
		)
		FilledTonalButton(
			modifier = Modifier.padding(top = 8.dp),
			onClick = {
				localFileChooserLauncher.launch(
					arrayOf(
						"font/*",
						"application/x-font-*",
						"application/font-*"
					)
				)
			}
		) {
			Icon(Icons.Outlined.Add, null)
			Spacer(Modifier.width(8.dp))
			Text(stringResource(R.string.action_import_font))
		}
	}
}

@Composable
private fun FontRow(
	fontName: String,
	fontFamily: FontFamily?,
	selected: Boolean,
	index: Int,
	@Suppress("SameParameterValue")
	count: Int,
	onClick: () -> Unit
) {
	SegmentedListItem(
		onClick = onClick,
		selected = selected,
		colors = SegmentedListItemDefaults.segmentedColors(
			selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
			selectedContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
			selectedSupportingContentColor = MaterialTheme.colorScheme.onSecondaryContainer
		),
		shapes = SegmentedListItemDefaults.segmentedShapes(
			index = index,
			count = count
		),
		content = {
			Text(fontName)
		},
		supportingContent = {
			Text(
				"The quick brown fox jumps over the lazy dog",
				fontFamily = fontFamily,
				modifier = Modifier.semantics { hideFromAccessibility() }
			)
		},
		trailingContent = {
			if (selected) {
				Box(Modifier.background(MaterialTheme.colorScheme.primary, CircleShape)) {
					Icon(
						Icons.Outlined.Check,
						contentDescription = null,
						modifier = Modifier.size(16.dp),
						tint = MaterialTheme.colorScheme.onPrimary
					)
				}
			}
		}
	)
}
