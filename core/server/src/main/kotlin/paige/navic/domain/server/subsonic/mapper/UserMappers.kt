/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.domain.server.subsonic.mapper

import paige.navic.domain.model.DomainUser
import dev.zt64.subsonic.api.model.User as ApiUser

fun ApiUser.toDomainModel() = DomainUser(
	username = name,
	email = email,
	scrobblingEnabled = scrobblingEnabled,
	roles = roles.map { it.name.lowercase() }.toSet()
)
