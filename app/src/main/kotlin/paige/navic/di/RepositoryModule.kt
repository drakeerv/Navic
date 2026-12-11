/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.di

import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.module
import paige.navic.domain.metadata.artist.ArtistMetadataService
import paige.navic.domain.metadata.artist.domain.ArtistMetadataProvider
import paige.navic.domain.recommendation.LocalRecommender
import paige.navic.domain.recommendation.RecommenderFeedbackStore
import paige.navic.domain.repository.AlbumRepository
import paige.navic.domain.repository.ArtistRepository
import paige.navic.domain.repository.CollectionRepository
import paige.navic.domain.repository.DbRepository
import paige.navic.domain.repository.GenreRepository
import paige.navic.domain.repository.LyricsRepository
import paige.navic.domain.repository.PlayerStateRepository
import paige.navic.domain.repository.PlaylistRepository
import paige.navic.domain.repository.QueueRepository
import paige.navic.domain.repository.QueueStore
import paige.navic.domain.repository.RadioRepository
import paige.navic.domain.repository.SearchRepository
import paige.navic.domain.repository.ShareRepository
import paige.navic.domain.repository.SongRepository
import paige.navic.domain.scrobble.ScrobbleService
import paige.navic.domain.scrobble.lastfm.LastFmTarget
import paige.navic.domain.scrobble.listenbrainz.ListenBrainzTarget
import paige.navic.playback.PlaybackSignals

val repositoryModule = module {
	singleOf(::AlbumRepository)
	singleOf(::ArtistRepository)
	singleOf(::CollectionRepository)
	singleOf(::DbRepository)
	single<ArtistMetadataProvider> { get<ArtistMetadataService>() }
	singleOf(::GenreRepository)
	singleOf(::LyricsRepository)
	singleOf(::PlayerStateRepository)
	single { QueueStore(androidContext(), get()) }
	singleOf(::QueueRepository)
	singleOf(::PlaylistRepository)
	singleOf(::RadioRepository)
	singleOf(::SearchRepository)
	singleOf(::ShareRepository)
	singleOf(::SongRepository)
	single { RecommenderFeedbackStore(feedbackDao = get()) }
	single { LocalRecommender(songDao = get(), feedbackStore = get()) }
	singleOf(::PlaybackSignals)
	singleOf(::LastFmTarget)
	singleOf(::ListenBrainzTarget)
	singleOf(::ScrobbleService)
}
