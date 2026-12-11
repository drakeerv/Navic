/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.domain.server.subsonic.mapper

import paige.navic.domain.model.DomainSearchResult
import dev.zt64.subsonic.api.model.SearchResult as ApiSearchResult

fun ApiSearchResult.toDomainModel() = DomainSearchResult(
	albums = albums.map { it.toDomainModel() },
	artists = artists.map { it.toDomainModel() },
	songs = songs.map { it.toDomainModel() }
)
