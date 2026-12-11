/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.domain.server.subsonic.mapper

import paige.navic.domain.model.DomainChatMessage
import dev.zt64.subsonic.api.model.ChatMessage as ApiChatMessage

fun ApiChatMessage.toDomainModel() = DomainChatMessage(
	username = username,
	time = time,
	message = message
)
