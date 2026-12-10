/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.database

import androidx.room3.ColumnTypeConverter
import kotlinx.serialization.json.Json
import paige.navic.domain.model.DomainContributor
import paige.navic.domain.model.DomainDiscTitle
import paige.navic.domain.model.DomainExplicitStatus
import paige.navic.domain.model.DomainReplayGain
import paige.navic.domain.model.DomainSongArtist
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant

class Converters {
	// Duration
	@ColumnTypeConverter
	fun fromDuration(duration: Duration?): Long? {
		return duration?.inWholeMilliseconds
	}

	@ColumnTypeConverter
	fun toDuration(millis: Long?): Duration? {
		return millis?.milliseconds
	}

	// Instant
	@ColumnTypeConverter
	fun fromInstant(instant: Instant?): Long? {
		return instant?.toEpochMilliseconds()
	}

	@ColumnTypeConverter
	fun toInstant(millis: Long?): Instant? {
		return millis?.let { Instant.fromEpochMilliseconds(it) }
	}

	private val json = Json

	// List<String>
	@ColumnTypeConverter
	fun fromStringList(list: List<String>?): String? {
		return list?.let { json.encodeToString(it) }
	}

	@ColumnTypeConverter
	fun toStringList(data: String?): List<String>? {
		return data?.let {
			runCatching { json.decodeFromString<List<String>>(it) }.getOrNull()
		}
	}

	// List<DomainContributor>
	@ColumnTypeConverter
	fun fromContributorList(list: List<DomainContributor>?): String? {
		return list?.let { json.encodeToString(it) }
	}

	@ColumnTypeConverter
	fun toContributorList(data: String?): List<DomainContributor>? {
		return data?.let { runCatching { json.decodeFromString<List<DomainContributor>>(it) }.getOrElse { emptyList() } }
	}

	// List<DomainSongArtist>
	@ColumnTypeConverter
	fun fromDomainSongArtistList(list: List<DomainSongArtist>?): String? {
		return list?.let { json.encodeToString(it) }
	}

	@ColumnTypeConverter
	fun toDomainSongArtistList(data: String?): List<DomainSongArtist>? {
		return data?.let { runCatching { json.decodeFromString<List<DomainSongArtist>>(it) }.getOrElse { emptyList() } }
	}

	// List<DomainDiscTitle>
	@ColumnTypeConverter
	fun fromDomainDiscTitleList(list: List<DomainDiscTitle>?): String? {
		return list?.let { json.encodeToString(it) }
	}

	@ColumnTypeConverter
	fun toDomainDiscTitleList(data: String?): List<DomainDiscTitle>? {
		return data?.let { runCatching { json.decodeFromString<List<DomainDiscTitle>>(it) }.getOrElse { emptyList() } }
	}

	// ReplayGain
	@ColumnTypeConverter
	fun fromReplayGain(rg: DomainReplayGain?): String? {
		return rg?.let { json.encodeToString(it) }
	}

	@ColumnTypeConverter
	fun toReplayGain(data: String?): DomainReplayGain? {
		return data?.let {
			runCatching {
				json.decodeFromString<DomainReplayGain>(it)
			}.getOrNull()
		}
	}

	// DomainExplicitStatus
	@ColumnTypeConverter
	fun fromExplicitStatus(explicitStatus: DomainExplicitStatus) = explicitStatus.ordinal

	@ColumnTypeConverter
	fun toExplicitStatus(ordinal: Int) =
		DomainExplicitStatus.entries.getOrNull(ordinal) ?: DomainExplicitStatus.Unknown
}
