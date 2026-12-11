/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.domain.server.subsonic.mapper

import paige.navic.domain.model.DomainShare
import paige.navic.domain.model.DomainShareItem
import dev.zt64.subsonic.api.model.Share as ApiShare
import dev.zt64.subsonic.api.model.SubsonicResource as ApiSubsonicResource

fun ApiSubsonicResource.toDomainModel() = DomainShareItem(
	id = id,
	coverArtId = coverArtId
)

fun ApiShare.toDomainModel() = DomainShare(
	id = id,
	url = url,
	description = description,
	username = username,
	createdAt = createdAt,
	expiresAt = expiresAt,
	lastVisited = lastVisited,
	visitCount = visitCount,
	items = items.map { it.toDomainModel() }
)
