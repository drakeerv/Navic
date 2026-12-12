/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.domain.metadata.artist.lastfm

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.isSuccess

const val LASTFM_USER_AGENT =
	"Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"

interface LastFmPageLoader {
	suspend fun load(url: String): String?
}

class LastFmHttpLoader(
	private val client: HttpClient
) : LastFmPageLoader {
	override suspend fun load(url: String): String? = runCatching {
		val response = client.get(url) {
			header(HttpHeaders.UserAgent, LASTFM_USER_AGENT)
			header(HttpHeaders.AcceptLanguage, "en-US,en;q=0.9")
		}
		if (response.status.isSuccess()) response.bodyAsText() else null
	}.getOrNull()?.takeUnless(String::isChallengePage)
}

internal fun String.isChallengePage(): Boolean =
	contains("Client Challenge") || contains("Rate Limited") || contains("Temporarily Unavailable")
