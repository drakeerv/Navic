/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.preferences

import com.materialkolor.PaletteStyle
import com.materialkolor.dynamiccolor.ColorSpec
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import paige.navic.core.common.compat.PlatformSupport
import paige.navic.domain.model.DomainAlbumListType
import paige.navic.domain.model.DomainArtistListType
import paige.navic.domain.model.DomainPlaylistListType
import paige.navic.domain.model.DomainSongListType
import paige.navic.domain.model.settings.AnimationStyle
import paige.navic.domain.model.settings.AppIconVariant
import paige.navic.domain.model.settings.ArtistAlbumViewMode
import paige.navic.domain.model.settings.ArtistMetadataProvidersConfig
import paige.navic.domain.model.settings.BottomBarCollapseMode
import paige.navic.domain.model.settings.BottomBarVisibilityMode
import paige.navic.domain.model.settings.CoverArtProvidersConfig
import paige.navic.domain.model.settings.CoverArtQuality
import paige.navic.domain.model.settings.CoverArtShape
import paige.navic.domain.model.settings.CoverArtTapAction
import paige.navic.domain.model.settings.CrossfadeMode
import paige.navic.domain.model.settings.DiscordStatusType
import paige.navic.domain.model.settings.DownloadDeletionType
import paige.navic.domain.model.settings.DownloadStorage
import paige.navic.domain.model.settings.ExplicitContentPlayback
import paige.navic.domain.model.settings.FontOption
import paige.navic.domain.model.settings.GridSize
import paige.navic.domain.model.settings.ListViewMode
import paige.navic.domain.model.settings.LyricsKaraokeMode
import paige.navic.domain.model.settings.MarqueeSpeed
import paige.navic.domain.model.settings.MiniPlayerProgressStyle
import paige.navic.domain.model.settings.MiniPlayerStyle
import paige.navic.domain.model.settings.NowPlayingBackgroundStyle
import paige.navic.domain.model.settings.NowPlayingSliderStyle
import paige.navic.domain.model.settings.OfflineMode
import paige.navic.domain.model.settings.QueueInfoType
import paige.navic.domain.model.settings.ReplayGainMode
import paige.navic.domain.model.settings.SkipSilenceMode
import paige.navic.domain.model.settings.StatsCalculationMode
import paige.navic.domain.model.settings.StreamingQuality
import paige.navic.domain.model.settings.Theme
import paige.navic.domain.model.settings.ThemeMode
import paige.navic.domain.model.settings.ThemeStyle
import paige.navic.domain.model.settings.ToolbarPosition
import paige.navic.preferences.base.BasePreferenceManager
import com.russhwolf.settings.Settings as KmpSettings

const val DEFAULT_LISTENBRAINZ_URL = "https://api.listenbrainz.org"

class PreferenceManager(
	settings: KmpSettings
) : BasePreferenceManager(
	settings,
	migrations = listOf(::shiftQualityOrdinals, ::skipSilenceToMode)
) {
	var queueInfoType by preference(QueueInfoType.Full)
	var appIconVariant by preference(AppIconVariant.Default)
	var font by preference(
		if (PlatformSupport.SUPPORTS_ONE_UI_SANS) FontOption.OneUISans else FontOption.GoogleSans
	)
	var fontPath by preference("")
	var animationStyle by preference(AnimationStyle.Expressive)
	var disableAnimations by preference(false)
	var nowPlayingBackgroundStyle by preference(NowPlayingBackgroundStyle.Dynamic)
	var swipeToSkip by preference(true)
	var miniPlayerSwipeToDismiss by preference(true)
	var hideIfIdle by preference(true)
	var enablePredictiveBackAnimations by preference(true)
	var gridSize by preference(GridSize.TwoByTwo)
	var coverArtShape by preference(CoverArtShape.Soft)
	var artistImageShape by preference(CoverArtShape.Soft)
	var coverArtQuality by preference(CoverArtQuality.High)
	var artGridItemSize by preference(150f)
	var marqueeSpeed by preference(MarqueeSpeed.Slow)
	var alphabeticalScroll by preference(false)
	var enableRatings by preference(true)
	var lyricsAutoscroll by preference(true)
	var lyricsBeatByBeat by preference(true)
	var lyricsKaraokeMode by preference(LyricsKaraokeMode.Auto)
	var lyricsFakeBeatByBeat by preference(false)
	var lyricsKeepAlive by preference(true)
	var lyricsBlur by preference(false)
	var lyricsBrightInactive by preference(false)
	var lyricsOffsetMs by preference(250)
	var enableScrobbling by preference(true)
	var scrobbleToServer by preference(true)
	var scrobblePercentage by preference(.5f)
	var minDurationToScrobble by preference(30f)
	var loveOnStar by preference(false)
	var listenBrainzToken by preference("")
	var listenBrainzUrl by preference(DEFAULT_LISTENBRAINZ_URL)
	var listenBrainzUsername by preference("")
	var lastFmApiKey by preference("")
	var lastFmApiSecret by preference("")
	var lastFmSessionKey by preference("")
	var lastFmUsername by preference("")
	var lastFmWebSession by preference(false)
	var replayGainMode by preference(ReplayGainMode.Off)
	var rgAmpGain by preference(0f)
	var ampGain by preference(0f)
	var preventClipping by preference(true)
	var gaplessPlayback by preference(true)
	var skipSilenceMode by preference(SkipSilenceMode.Off)
	var crossfadeMode by preference(CrossfadeMode.Off)
	var crossfadeDuration by preference(6f)
	var audioOffload by preference(false)
	var floatOutputEnabled by preference(false)
	var nativeAudioTrackSink by preference(false)

	// TODO: better names and strings for these transcoding settings
	var streamingQualityWifi by preference(StreamingQuality.Automatic)
	var streamingQualityCellular by preference(StreamingQuality.Automatic)
	var isAdvancedTranscodingActive by preference(false)

	var customWifiMaxBitrate by preference(0)
	var customWifiFormat by preference("")
	var customCellularMaxBitrate by preference(0)
	var customCellularFormat by preference("")

	var streamCacheMaxMb by preference(5120)
	var transcodeCacheMaxMb by preference(64)

	var downloadStorage by preference(DownloadStorage.Internal)
	var downloadQuality by preference(StreamingQuality.Original)
	var pauseDownloadsOnMetered by preference(false)
	var isAdvancedDownloadTranscodingActive by preference(false)
	var customDownloadMaxBitrate by preference(0)
	var customDownloadFormat by preference("")
	var confirmDeleteTypes by jsonPreference(
		null,
		DownloadDeletionType.entries.toSet()
	)
	var syncIntervalMins by preference(15L)

	fun isConfirmDeleteEnabled(type: DownloadDeletionType): Boolean {
		return confirmDeleteTypes.contains(type)
	}

	fun toggleConfirmDelete(type: DownloadDeletionType) {
		val current = confirmDeleteTypes
		confirmDeleteTypes = if (current.contains(type)) {
			current - type
		} else {
			current + type
		}
	}

	var nowPlayingToolbarPosition by preference(ToolbarPosition.Bottom)
	var nowPlayingSongInfo by preference(true)
	var nowPlayingSliderStyle by preference(NowPlayingSliderStyle.Squiggly)
	var nowPlayingCoverArtAction by preference(CoverArtTapAction.ShowLyrics)
	var nowPlayingShowTimeRemaining by preference(false)
	var checkForUpdates by preference(true)
	var explicitContentPlayback by preference(ExplicitContentPlayback.Allowed)
	var autoFillQueue by preference(false)
	var shushQueueDuplicateDialog by preference(false)
	var showAirPlayDuplicates by preference(false)

	// forces the gles blur fallback on api 31+, so it can be tested on newer devices
	var forceGlesBlur by preference(false)
	var statsCalculationMode by preference(StatsCalculationMode.Duration)

	// navigation bar settings
	var bottomBarCollapseMode by preference(BottomBarCollapseMode.OnScroll)
	var bottomBarVisibilityMode by preference(BottomBarVisibilityMode.AllScreens)
	var miniPlayerStyle by preference(MiniPlayerStyle.Detached)
	var miniPlayerProgressStyle by preference(MiniPlayerProgressStyle.Line)

	// theme related settings
	var theme by preference(Theme.getDefaultTheme())
	var themeStyle by preference(ThemeStyle.Default)
	var themeMode by preference(ThemeMode.getDefaultMode())
	var amoled by preference(false)
	var dynamicTheming by preference(false)
	var paletteStyle by preference(
		if (PlatformSupport.SUPPORTS_DYNAMIC_THEME) PaletteStyle.TonalSpot else PaletteStyle.Monochrome
	)
	var paletteSpec by preference(ColorSpec.SpecVersion.SPEC_2025)
	var paletteAccentH by preference(0f)
	var paletteAccentS by preference(1f)
	var paletteAccentV by preference(1f)

	// sorting/view mode preferences
	var albumListViewMode by preference(ListViewMode.Grid)
	var playlistListViewMode by preference(ListViewMode.List)
	var artistListViewMode by preference(ListViewMode.List)
	var artistAlbumViewMode by preference(ArtistAlbumViewMode.Grid)

	var albumSortType by jsonPreference<DomainAlbumListType>(DomainAlbumListType.AlphabeticalByArtist)
	var albumSortReversed by preference(false)

	var songSortType by jsonPreference<DomainSongListType>(DomainSongListType.FrequentlyPlayed)
	var songSortReversed by preference(false)

	var artistSortType by preference(DomainArtistListType.AlphabeticalByName)

	var playlistSortType by preference(DomainPlaylistListType.DateModified)
	var playlistSortReversed by preference(false)

	// these values are bitmasks of `DomainFilter`
	var albumFilters by preference(0)
	var songFilters by preference(0)
	var artistFilters by preference(0)
	var playlistFilters by preference(0)

	var offlineMode by preference(OfflineMode.Auto)
	var offlineShowFullLibrary by preference(false)

	private val viewJson = Json { ignoreUnknownKeys = true }

	fun <T> viewValue(key: String, default: T, serializer: KSerializer<T>): T {
		val raw = settings.getString("view.$key", "")
		if (raw.isBlank()) return default
		return runCatching { viewJson.decodeFromString(serializer, raw) }.getOrDefault(default)
	}

	fun <T> setViewValue(key: String, value: T, serializer: KSerializer<T>) {
		settings.putString("view.$key", viewJson.encodeToString(serializer, value))
	}

	fun viewString(key: String, default: String): String =
		settings.getString("view.$key", default)

	fun setViewString(key: String, value: String) {
		settings.putString("view.$key", value)
	}

	fun viewBoolean(key: String, default: Boolean): Boolean =
		settings.getBoolean("view.$key", default)

	fun setViewBoolean(key: String, value: Boolean) {
		settings.putBoolean("view.$key", value)
	}

	fun viewInt(key: String, default: Int): Int = settings.getInt("view.$key", default)

	fun setViewInt(key: String, value: Int) {
		settings.putInt("view.$key", value)
	}

	var enableDiscordIntegration by preference(false)
	var disableRpcWhenPowerSaving by preference(true)
	var discordAppId by preference("1554936646405984446")
	var discordStatusType by preference(DiscordStatusType.AppName)
	var discordCoverArtProviders by jsonPreference(CoverArtProvidersConfig.Default)
	var discordCoverArtApiKeyProviders by encryptedJsonPreference<Map<String, String>>(emptyMap())

	var artistMetadataEnabled by preference(true)
	var artistMetadataProviders by jsonPreference(ArtistMetadataProvidersConfig.Default)

	var proxyUrl by preference("")
	var dangerousSslNoopEnabled by preference(false)
	var cronetEnabled by preference(false)
}

private fun shiftQualityOrdinals(settings: KmpSettings) {
	for (key in listOf("streamingQualityWifi", "streamingQualityCellular", "downloadQuality")) {
		val ordinal = settings.getInt(key, -1)
		if (ordinal >= 0) settings.putInt(key, ordinal + 1)
	}
}

// skipSilence was a boolean, now a SkipSilenceMode enum
private fun skipSilenceToMode(settings: KmpSettings) {
	val enabled = settings.getBoolean("skipSilence", false)
	settings.remove("skipSilence")
	if (enabled) settings.putInt("skipSilenceMode", SkipSilenceMode.Always.ordinal)
}
