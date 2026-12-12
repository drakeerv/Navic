/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.ui.screen.settings

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch
import org.json.JSONTokener
import org.koin.compose.koinInject
import paige.navic.R
import paige.navic.core.ui.component.SegmentedListItemDefaults
import paige.navic.core.ui.component.toolbar.NestedTopBar
import paige.navic.domain.manager.session.SessionManager
import paige.navic.domain.manager.session.supportsPlaySubmission
import paige.navic.domain.metadata.artist.lastfm.LASTFM_USER_AGENT
import paige.navic.domain.scrobble.ScrobbleService
import paige.navic.domain.scrobble.lastfm.LASTFM_AUTH_CALLBACK
import paige.navic.preferences.DEFAULT_LISTENBRAINZ_URL
import paige.navic.preferences.PreferenceManager
import paige.navic.ui.screen.settings.component.SettingsGroup
import paige.navic.ui.screen.settings.component.SettingsGroupDefaults
import paige.navic.ui.screen.settings.component.SettingsInputItem
import paige.navic.ui.screen.settings.component.SettingsNavItem
import paige.navic.ui.screen.settings.component.SettingsSliderItem
import paige.navic.ui.screen.settings.component.SettingsToggleItem
import kotlin.math.roundToInt

@Composable
fun ScrobblingSettingsScreen() {
	val preferenceManager = koinInject<PreferenceManager>()
	val sessionManager = koinInject<SessionManager>()
	val scrobbleService = koinInject<ScrobbleService>()
	val scope = rememberCoroutineScope()
	val showServerScrobbling = sessionManager.supportsPlaySubmission()
	val enableScrobbling = preferenceManager.enableScrobbling
	var lastFmAuthUrl by remember { mutableStateOf<String?>(null) }
	var lastFmAuthInProgress by remember { mutableStateOf(false) }

	val validateListenBrainz: () -> Unit = {
		val currentToken = preferenceManager.listenBrainzToken
		if (currentToken.isNotBlank()) {
			scope.launch {
				val user = scrobbleService.validateListenBrainzToken(currentToken).orEmpty()
				if (preferenceManager.listenBrainzToken == currentToken) {
					preferenceManager.listenBrainzUsername = user
				}
			}
		}
	}

	LaunchedEffect(scrobbleService) {
		validateListenBrainz()
	}

	Scaffold(
		topBar = { NestedTopBar({ Text(stringResource(R.string.title_scrobbling)) }) }
	) { innerPadding ->
		CompositionLocalProvider(
			LocalMinimumInteractiveComponentSize provides 0.dp
		) {
			Column(
				modifier = Modifier
					.padding(innerPadding)
					.verticalScroll(rememberScrollState())
					.padding(horizontal = 16.dp),
				verticalArrangement = Arrangement.spacedBy(SettingsGroupDefaults.GapBetweenGroups)
			) {
				SettingsGroup {
					val offset = if (showServerScrobbling) 1 else 0
					val count = if (enableScrobbling) 4 + offset else 1

					SettingsToggleItem(
						checked = enableScrobbling,
						onCheckedChange = { preferenceManager.enableScrobbling = it },
						content = { Text(stringResource(R.string.option_enable_scrobbling)) },
						supportingContent = { Text(stringResource(R.string.subtitle_enable_scrobbling)) },
						shapes = SegmentedListItemDefaults.segmentedShapes(
							index = 0,
							count = count
						)
					)

					AnimatedVisibility(visible = enableScrobbling && showServerScrobbling) {
						SettingsToggleItem(
							checked = preferenceManager.scrobbleToServer,
							onCheckedChange = { preferenceManager.scrobbleToServer = it },
							content = { Text(stringResource(R.string.option_scrobble_server)) },
							supportingContent = { Text(stringResource(R.string.subtitle_scrobble_server)) },
							shapes = SegmentedListItemDefaults.segmentedShapes(
								index = 1,
								count = count
							)
						)
					}

					AnimatedVisibility(visible = enableScrobbling) {
						SettingsToggleItem(
							checked = preferenceManager.loveOnStar,
							onCheckedChange = { preferenceManager.loveOnStar = it },
							content = { Text(stringResource(R.string.option_love_on_star)) },
							supportingContent = { Text(stringResource(R.string.subtitle_love_on_star)) },
							shapes = SegmentedListItemDefaults.segmentedShapes(
								index = 1 + offset,
								count = count
							)
						)
					}

					AnimatedVisibility(visible = enableScrobbling) {
						SettingsSliderItem(
							value = preferenceManager.scrobblePercentage,
							valueRange = 0f..1f,
							onValueChange = { preferenceManager.scrobblePercentage = it },
							trailingContent = { Text("${(preferenceManager.scrobblePercentage * 100).roundToInt()}%") },
							content = { Text(stringResource(R.string.option_scrobble_percentage)) },
							shapes = SegmentedListItemDefaults.segmentedShapes(
								index = 2 + offset,
								count = count
							)
						)
					}

					AnimatedVisibility(visible = enableScrobbling) {
						SettingsSliderItem(
							value = preferenceManager.minDurationToScrobble,
							valueRange = 0f..60f,
							onValueChange = { preferenceManager.minDurationToScrobble = it },
							trailingContent = { Text("${preferenceManager.minDurationToScrobble.toInt()}s") },
							content = { Text(stringResource(R.string.option_min_duration_to_scrobble)) },
							shapes = SegmentedListItemDefaults.segmentedShapes(
								index = 3 + offset,
								count = count
							)
						)
					}
				}

				AnimatedVisibility(visible = enableScrobbling) {
					SettingsGroup(title = { Text(stringResource(R.string.title_listenbrainz)) }) {
						val token = preferenceManager.listenBrainzToken
						val username = preferenceManager.listenBrainzUsername

						SettingsInputItem(
							value = token,
							onValueChanged = { newToken ->
								preferenceManager.listenBrainzToken = newToken.trim()
								preferenceManager.listenBrainzUsername = ""
								validateListenBrainz()
							},
							defaultValue = "",
							shapes = SegmentedListItemDefaults.segmentedShapes(
								index = 0,
								count = 2
							),
							supportingContent = {
								Text(
									when {
										token.isBlank() -> stringResource(R.string.subtitle_listenbrainz_token)
										username.isBlank() -> stringResource(R.string.subtitle_listenbrainz_invalid)
										else -> stringResource(
											R.string.subtitle_listenbrainz_connected,
											username
										)
									}
								)
							},
							content = { Text(stringResource(R.string.option_listenbrainz_token)) }
						)

						SettingsInputItem(
							value = preferenceManager.listenBrainzUrl,
							onValueChanged = { newUrl ->
								preferenceManager.listenBrainzUrl = newUrl.trim().trimEnd('/')
								preferenceManager.listenBrainzUsername = ""
								validateListenBrainz()
							},
							onValidate = { candidate ->
								candidate.isBlank() ||
									candidate.startsWith("https://") ||
									candidate.startsWith("http://")
							},
							defaultValue = DEFAULT_LISTENBRAINZ_URL,
							shapes = SegmentedListItemDefaults.segmentedShapes(
								index = 1,
								count = 2
							),
							supportingContent = { Text(stringResource(R.string.subtitle_listenbrainz_url)) },
							content = { Text(stringResource(R.string.option_listenbrainz_url)) }
						)
					}
				}

				AnimatedVisibility(visible = enableScrobbling) {
					SettingsGroup(title = { Text(stringResource(R.string.title_lastfm)) }) {
						val lastFmUsable = scrobbleService.lastFmConfigured
						val lastFmConnected = scrobbleService.lastFmConnected

						SettingsInputItem(
							value = preferenceManager.lastFmApiKey,
							onValueChanged = { newKey ->
								val trimmed = newKey.trim()
								if (trimmed != preferenceManager.lastFmApiKey) {
									preferenceManager.lastFmApiKey = trimmed
									preferenceManager.lastFmSessionKey = ""
								}
							},
							defaultValue = "",
							shapes = SegmentedListItemDefaults.segmentedShapes(
								index = 0,
								count = 3
							),
							supportingContent = { Text(stringResource(R.string.subtitle_lastfm_api_key)) },
							content = { Text(stringResource(R.string.option_lastfm_api_key)) }
						)

						SettingsInputItem(
							value = preferenceManager.lastFmApiSecret,
							onValueChanged = { newSecret ->
								val trimmed = newSecret.trim()
								if (trimmed != preferenceManager.lastFmApiSecret) {
									preferenceManager.lastFmApiSecret = trimmed
									preferenceManager.lastFmSessionKey = ""
								}
							},
							defaultValue = "",
							shapes = SegmentedListItemDefaults.segmentedShapes(
								index = 1,
								count = 3
							),
							supportingContent = { Text(stringResource(R.string.subtitle_lastfm_api_secret)) },
							content = { Text(stringResource(R.string.option_lastfm_api_secret)) }
						)

						SettingsNavItem(
							enabled = lastFmUsable,
							onClick = {
								if (lastFmConnected) {
									scope.launch { scrobbleService.disconnectLastFm() }
								} else {
									scope.launch {
										lastFmAuthUrl = scrobbleService.beginLastFmAuth()
									}
								}
							},
							shapes = SegmentedListItemDefaults.segmentedShapes(
								index = 2,
								count = 3
							),
							supportingContent = {
								Text(
									when {
										!lastFmUsable -> stringResource(R.string.subtitle_lastfm_add_keys)
										lastFmConnected -> stringResource(
											R.string.subtitle_lastfm_connected,
											scrobbleService.lastFmUsername
										)

										else -> stringResource(R.string.subtitle_lastfm)
									}
								)
							},
							content = {
								Text(
									stringResource(
										if (lastFmConnected) R.string.action_disconnect_lastfm
										else R.string.action_connect_lastfm
									)
								)
							}
						)
					}
				}
			}
		}
	}

	lastFmAuthUrl?.let { url ->
		LastFmLoginDialog(
			url = url,
			onAuthorized = { token, username ->
				if (!lastFmAuthInProgress) {
					lastFmAuthInProgress = true
					scope.launch {
						if (scrobbleService.finishLastFmAuth(token, username)) {
							CookieManager.getInstance().flush()
							lastFmAuthUrl = null
						}
						lastFmAuthInProgress = false
					}
				}
			},
			onDismiss = {
				CookieManager.getInstance().flush()
				lastFmAuthUrl = null
			}
		)
	}
}

private const val LASTFM_USERNAME_SCRIPT =
	"(function(){var a=document.querySelectorAll('a');for(var i=0;i<a.length;i++){" +
		"var c=String(a[i].className||'');var l=a[i].getAttribute('data-analytics-label')||'';" +
		"if(/auth-link|user-nav-link--profile|masthead-avatar/.test(c)||l==='profile'){" +
		"var h=a[i].getAttribute('href')||'';var m=h.match(/^\\/user\\/([^\\/?#]+)/);" +
		"if(m){return decodeURIComponent(m[1]);}}}return null;})()"

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun LastFmLoginDialog(
	url: String,
	onAuthorized: (token: String?, username: String?) -> Unit,
	onDismiss: () -> Unit
) {
	Dialog(
		onDismissRequest = onDismiss,
		properties = DialogProperties(usePlatformDefaultWidth = false)
	) {
		Surface(modifier = Modifier.fillMaxSize()) {
			Column {
				Row(
					modifier = Modifier
						.fillMaxWidth()
						.padding(horizontal = 8.dp),
					verticalAlignment = Alignment.CenterVertically
				) {
					Text(
						text = stringResource(R.string.action_connect_lastfm),
						modifier = Modifier
							.weight(1f)
							.padding(horizontal = 8.dp)
					)
					TextButton(onClick = onDismiss) {
						Text(stringResource(R.string.action_cancel))
					}
				}
				AndroidView(
					modifier = Modifier.weight(1f),
					factory = { context ->
						WebView(context).apply {
							settings.javaScriptEnabled = true
							settings.domStorageEnabled = true
							settings.userAgentString = LASTFM_USER_AGENT
							webViewClient = object : WebViewClient() {
								override fun shouldOverrideUrlLoading(
									view: WebView,
									request: WebResourceRequest
								): Boolean {
									if (!request.url.toString().startsWith(LASTFM_AUTH_CALLBACK)) {
										return false
									}
									view.evaluateJavascript(LASTFM_USERNAME_SCRIPT) { raw ->
										val username = runCatching {
											JSONTokener(raw).nextValue() as? String
										}.getOrNull()
										onAuthorized(
											request.url.getQueryParameter("token"),
											username
										)
									}
									return true
								}
							}
							loadUrl(url)
						}
					}
				)
			}
		}
	}
}
