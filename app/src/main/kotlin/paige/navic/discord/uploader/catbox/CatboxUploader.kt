/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.discord.uploader.catbox

import io.ktor.client.HttpClient

class CatboxUploader(
	client: HttpClient,
	override val endpoint: String = "https://catbox.moe/user/api.php",
	override val time: String? = null,
) : CatboxAbstractUploader(client)
