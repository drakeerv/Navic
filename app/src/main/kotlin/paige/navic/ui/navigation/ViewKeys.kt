/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.ui.navigation

import paige.navic.domain.model.DomainAlbumListType
import paige.navic.domain.model.DomainArtistListType
import paige.navic.domain.model.DomainPlaylistListType
import paige.navic.domain.model.DomainSongListType

object ViewKeys {
	const val ALBUM_LIST = "albumList"
	const val ARTIST_LIST = "artistList"
	const val PLAYLIST_LIST = "playlistList"
	const val SONG_LIST = "songList"

	const val LIBRARY_ALBUM_LIST = "library.albumList"
	const val LIBRARY_ARTIST_LIST = "library.artistList"
	const val LIBRARY_PLAYLIST_LIST = "library.playlistList"

	const val STARRED_ALBUM_LIST = "starred.albumList"
	const val STARRED_ARTIST_LIST = "starred.artistList"
	const val STARRED_PLAYLIST_LIST = "starred.playlistList"
	const val STARRED_SONG_LIST = "starred.songList"

	fun albumList(nested: Boolean, listType: DomainAlbumListType?): String =
		if (nested) "$ALBUM_LIST.${listType ?: "nested"}" else ALBUM_LIST

	fun artistList(nested: Boolean, listType: DomainArtistListType?): String =
		if (nested) "$ARTIST_LIST.${listType ?: "nested"}" else ARTIST_LIST

	fun playlistList(nested: Boolean, listType: DomainPlaylistListType?): String =
		if (nested) "$PLAYLIST_LIST.${listType ?: "nested"}" else PLAYLIST_LIST

	fun songList(
		nested: Boolean,
		listType: DomainSongListType?,
		filters: Int?
	): String =
		if (nested) "$SONG_LIST.${listType ?: "nested"}.${filters ?: 0}" else SONG_LIST
}
