/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.ui.component.common

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import paige.navic.R
import paige.navic.database.entity.DownloadStatus
import paige.navic.designsystem.theme.preferredFont
import paige.navic.icons.Icons
import paige.navic.icons.filled.Play
import paige.navic.icons.outlined.Shuffle

@Composable
fun PlayButton(
	onClick: () -> Unit,
	enabled: Boolean,
	modifier: Modifier = Modifier,
	shape: Shape = ButtonDefaults.shape,
	colors: ButtonColors = ButtonDefaults.buttonColors(),
	iconSize: Dp = 24.dp,
	iconPaddingEnd: Dp = 2.dp,
	textStyle: TextStyle? = null,
	fontSize: TextUnit = TextUnit.Unspecified,
	autoSize: Boolean = true,
	autoSizeMax: TextUnit = 15.sp
) {
	Button(
		modifier = modifier,
		onClick = onClick,
		enabled = enabled,
		shape = shape,
		colors = colors
	) {
		Icon(
			imageVector = Icons.Filled.Play,
			contentDescription = null,
			modifier = Modifier
				.size(iconSize)
				.padding(end = iconPaddingEnd)
		)
		if (autoSize) {
			Text(
				text = stringResource(R.string.action_play),
				maxLines = 1,
				style = textStyle ?: LocalTextStyle.current,
				fontSize = fontSize,
				autoSize = TextAutoSize.StepBased(
					minFontSize = 1.sp,
					maxFontSize = autoSizeMax
				),
				fontWeight = FontWeight.SemiBold,
				fontFamily = FontFamily.preferredFont(round = 100f)
			)
		} else {
			Text(
				text = stringResource(R.string.action_play),
				maxLines = 1,
				style = textStyle ?: LocalTextStyle.current,
				fontSize = fontSize,
				fontWeight = FontWeight.SemiBold,
				fontFamily = FontFamily.preferredFont(round = 100f)
			)
		}
	}
}

@Composable
fun ShuffleButton(
	onClick: () -> Unit,
	enabled: Boolean,
	modifier: Modifier = Modifier,
	showLabel: Boolean = true,
	shape: Shape = ButtonDefaults.shape,
	contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
	iconSize: Dp = 24.dp,
	iconPaddingEnd: Dp = 3.dp
) {
	OutlinedButton(
		modifier = modifier,
		onClick = onClick,
		shape = shape,
		enabled = enabled,
		contentPadding = contentPadding
	) {
		if (showLabel) {
			Icon(
				imageVector = Icons.Outlined.Shuffle,
				contentDescription = null,
				modifier = Modifier
					.size(iconSize)
					.padding(end = iconPaddingEnd)
			)
			Text(
				text = stringResource(R.string.action_shuffle),
				maxLines = 1,
				autoSize = TextAutoSize.StepBased(
					minFontSize = 1.sp,
					maxFontSize = 15.sp
				),
				fontWeight = FontWeight.SemiBold,
				fontFamily = FontFamily.preferredFont(round = 100f)
			)
		} else {
			Icon(
				imageVector = Icons.Outlined.Shuffle,
				contentDescription = stringResource(R.string.action_shuffle),
				modifier = Modifier.size(iconSize)
			)
		}
	}
}

@Composable
fun DownloadActionButton(
	status: DownloadStatus,
	enabled: Boolean,
	onDownload: () -> Unit,
	onCancelDownload: () -> Unit,
	onDeleteDownload: () -> Unit,
	modifier: Modifier = Modifier,
	shape: Shape = ButtonDefaults.shape,
	strokeWidth: Dp = 2.dp,
	cancelDescription: String = stringResource(R.string.action_cancel_download)
) {
	OutlinedButton(
		modifier = modifier,
		onClick = {
			when (status) {
				DownloadStatus.NOT_DOWNLOADED, DownloadStatus.FAILED -> onDownload()
				DownloadStatus.DOWNLOADING -> onCancelDownload()
				DownloadStatus.DOWNLOADED -> onDeleteDownload()
			}
		},
		shape = shape,
		enabled = enabled,
		contentPadding = PaddingValues(0.dp)
	) {
		DownloadActionIcon(
			status = status,
			cancelDescription = cancelDescription,
			strokeWidth = strokeWidth
		)
	}
}
