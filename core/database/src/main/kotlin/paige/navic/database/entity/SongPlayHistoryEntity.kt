/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.database.entity

import androidx.room3.Entity
import androidx.room3.PrimaryKey
import kotlin.time.Instant

// separate from SongEntity because library sync upserts wipe song rows
@Entity
data class SongPlayHistoryEntity(
	@PrimaryKey val songId: String,
	val playedAt: Instant
)
