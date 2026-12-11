/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.core.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import paige.navic.icons.Icons
import paige.navic.icons.outlined.Check
import paige.navic.icons.outlined.Copy
import kotlin.time.Duration.Companion.seconds

@Composable
fun ErrorCodeBlock(error: Throwable) {
	val clipboard = LocalClipboard.current
	val clipboardScope = rememberCoroutineScope()
	var copied by remember { mutableStateOf(false) }

	LaunchedEffect(copied) {
		if (copied) {
			delay(2.seconds)
			copied = false
		}
	}

	Box {
		SelectionContainer(
			Modifier
				.background(
					MaterialTheme.colorScheme.surfaceContainer,
					MaterialTheme.shapes.extraSmall
				)
				.padding(8.dp)
				.horizontalScroll(rememberScrollState())
		) {
			Text(
				error.stackTraceToString(),
				fontFamily = FontFamily.Monospace,
				fontSize = 10.sp,
				lineHeight = 10.sp,
				color = MaterialTheme.colorScheme.onSurface,
				modifier = Modifier.padding(end = 48.dp)
			)
		}
		IconButton(
			modifier = Modifier
				.align(Alignment.TopEnd)
				.padding(6.dp),
			onClick = {
				clipboardScope.launch {
					clipboard.setClipEntry(ClipEntry.withText(error.stackTraceToString()))
					copied = true
				}
			},
			content = {
				Icon(
					if (copied) Icons.Outlined.Check else Icons.Outlined.Copy,
					null
				)
			},
			colors = IconButtonDefaults.iconButtonColors(MaterialTheme.colorScheme.surfaceContainerHighest)
		)
	}
}
