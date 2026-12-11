/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.ui.component.sheet

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.koin.compose.koinInject
import paige.navic.R
import paige.navic.core.ui.component.MarqueeText
import paige.navic.domain.model.DomainRadio
import paige.navic.icons.Icons
import paige.navic.icons.outlined.Delete
import paige.navic.icons.outlined.Edit
import paige.navic.preferences.PreferenceManager
import paige.navic.ui.component.common.CoverArt
import paige.navic.ui.component.common.CoverArtPlaceholderIcon

@Composable
fun RadioSheet(
	onDismissRequest: () -> Unit,
	radio: DomainRadio,
	onUpdateRadioRequest: () -> Unit,
	onDeleteRadioRequest: () -> Unit
) {
	val preferenceManager = koinInject<PreferenceManager>()

	val colors = ListItemDefaults.colors(
		containerColor = Color.Transparent,
		trailingIconColor = MaterialTheme.colorScheme.onSurface,
		headlineColor = MaterialTheme.colorScheme.onSurface
	)

	ActionSheet(
		onDismissRequest = onDismissRequest,
		containerColor = MaterialTheme.colorScheme.surface
	) {
		ListItem(
			content = { MarqueeText(text = radio.name) },
			supportingContent = { MarqueeText(text = radio.streamUrl) },
			leadingContent = {
				CoverArt(
					coverArtId = radio.coverArtId,
					modifier = Modifier.size(50.dp),
					placeholderIcon = CoverArtPlaceholderIcon.Radio,
					shape = preferenceManager.coverArtShape.decreasedShape
				)
			},
			colors = colors
		)

		HorizontalDivider(Modifier.padding(horizontal = 8.dp, vertical = 2.dp))

		Column(Modifier.verticalScroll(rememberScrollState())) {
			SheetActionItem(
				icon = Icons.Outlined.Edit,
				label = stringResource(R.string.action_edit),
				onDismissRequest = onDismissRequest,
				onClick = onUpdateRadioRequest,
				dismissOnClick = false
			)
			SheetActionItem(
				icon = Icons.Outlined.Delete,
				label = stringResource(R.string.action_delete),
				onDismissRequest = onDismissRequest,
				onClick = onDeleteRadioRequest,
				dismissOnClick = false
			)
		}
	}
}
