/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.domain.scrobble.lastfm

import android.webkit.CookieManager
import io.ktor.client.HttpClient
import io.ktor.client.request.forms.FormDataContent
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.Parameters
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import paige.navic.core.common.util.Logger
import paige.navic.domain.metadata.artist.lastfm.LASTFM_USER_AGENT
import java.net.URLEncoder

private const val LASTFM_BASE_URL = "https://www.last.fm"

const val LASTFM_AUTH_CALLBACK = "navic://auth/lastfm"

internal fun lastFmLovedUrl(user: String) =
	"$LASTFM_BASE_URL/user/${URLEncoder.encode(user, "UTF-8")}/loved"

internal fun lastFmCsrfToken(cookies: String): String? =
	Regex("(?:^|;\\s*)csrftoken=([^;]+)").find(cookies)?.groupValues?.getOrNull(1)

internal fun lastFmLoveFields(csrf: String, artist: String, track: String, loved: Boolean) =
	mapOf(
		"csrfmiddlewaretoken" to csrf,
		"action" to if (loved) "love" else "unlove",
		"track" to track,
		"artist" to artist,
		"ajax" to "1"
	)

class LastFmWebsiteClient(
	private val client: HttpClient
) {
	private companion object {
		const val TAG = "LastFmWebsiteClient"
	}

	private val json = Json { ignoreUnknownKeys = true }

	suspend fun setLoved(user: String, artist: String, track: String, loved: Boolean): Boolean {
		if (user.isBlank()) {
			Logger.w(TAG, "no last.fm username, connect again")
			return false
		}
		val cookies = CookieManager.getInstance().getCookie("$LASTFM_BASE_URL/").orEmpty()
		if (cookies.isBlank()) {
			Logger.w(TAG, "no last.fm cookies, log in again")
			return false
		}
		val csrf = lastFmCsrfToken(cookies) ?: run {
			Logger.w(TAG, "no csrf token in last.fm cookies")
			return false
		}

		val url = lastFmLovedUrl(user)
		return runCatching {
			val response = client.post(url) {
				header(HttpHeaders.Cookie, cookies)
				header(HttpHeaders.UserAgent, LASTFM_USER_AGENT)
				header(HttpHeaders.Origin, LASTFM_BASE_URL)
				header("Referer", url)
				header("X-Requested-With", "XMLHttpRequest")
				contentType(ContentType.Application.FormUrlEncoded)
				setBody(
					FormDataContent(
						Parameters.build {
							lastFmLoveFields(csrf, artist, track, loved)
								.forEach { (key, value) -> append(key, value) }
						}
					)
				)
			}
			val accepted = response.status.isSuccess() && runCatching {
				json.parseToJsonElement(response.bodyAsText()).jsonObject["result"]
					?.jsonPrimitive?.content == "true"
			}.getOrDefault(false)
			if (!accepted) {
				Logger.w(
					TAG,
					"last.fm rejected ${if (loved) "love" else "unlove"} for $artist - $track"
				)
			}
			accepted
		}.onFailure {
			Logger.w(TAG, "could not set loved for $artist - $track", it)
		}.getOrDefault(false)
	}
}
