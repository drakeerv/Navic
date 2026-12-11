/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.discord.uploader.catbox

import io.ktor.client.HttpClient

class LitterboxUploader(
	client: HttpClient,
	override val endpoint: String = "https://litterbox.catbox.moe/resources/internals/api.php",
	override val time: String? = "72h",
) : CatboxAbstractUploader(client)
