/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.database.entity

import androidx.room3.Entity
import androidx.room3.PrimaryKey

@Entity
data class RadioEntity(
	@PrimaryKey val radioId: String,
	val coverArtId: String?,
	val name: String,
	val streamUrl: String,
	val homepageUrl: String? = null
)
