/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.database.entity

import androidx.room3.Entity
import androidx.room3.PrimaryKey

@Entity
data class LyricEntity(
	@PrimaryKey val songId: String,
	val rawContent: String,
	val providerName: String
)
