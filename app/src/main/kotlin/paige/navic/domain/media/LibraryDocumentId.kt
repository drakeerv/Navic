/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.domain.media

internal object LibraryDocumentId {
	const val ROOT = "root"
	const val ACCOUNTS = "accounts"

	const val ARTISTS = "artists"
	const val ALBUMS = "albums"
	const val PLAYLISTS = "playlists"
	const val SONGS = "songs"

	const val ARTIST = "artist"
	const val ALBUM = "album"
	const val PLAYLIST = "playlist"
	const val SONG = "song"

	private const val ACCOUNT = "account/"

	val sections = setOf(ARTISTS, ALBUMS, PLAYLISTS, SONGS)
	val kinds = setOf(ARTIST, ALBUM, PLAYLIST, SONG)

	sealed interface Node {
		data object Root : Node
		data object Accounts : Node
		data class Account(val accountId: String) : Node
		data class Section(val accountId: String, val section: String) : Node
		data class Entry(val accountId: String, val kind: String, val id: String) : Node
	}

	fun account(accountId: String) = ACCOUNT + accountId

	fun section(accountId: String, section: String) = account(accountId) + "/" + section

	fun entry(accountId: String, kind: String, id: String) = account(accountId) + "/" + kind + "/" + id

	fun parse(documentId: String): Node? {
		if (documentId == ROOT) return Node.Root
		if (documentId == ACCOUNTS) return Node.Accounts
		if (!documentId.startsWith(ACCOUNT)) return null

		val rest = documentId.removePrefix(ACCOUNT)
		val accountId = rest.substringBefore('/')
		if (accountId.isEmpty()) return null

		val tail = rest.substringAfter('/', "")
		if (tail.isEmpty()) return Node.Account(accountId)
		if (tail in sections) return Node.Section(accountId, tail)

		val kind = tail.substringBefore('/')
		val id = tail.substringAfter('/', "")
		if (kind !in kinds || id.isEmpty()) return null
		return Node.Entry(accountId, kind, id)
	}

	fun isDescendant(ancestorId: String, documentId: String): Boolean {
		val ancestor = parse(ancestorId) ?: return false
		if (parse(documentId) == null || ancestorId == documentId) return false

		val accountId = accountOf(ancestor) ?: return true
		return documentId.startsWith(account(accountId) + "/")
	}

	private fun accountOf(node: Node): String? = when (node) {
		Node.Root, Node.Accounts -> null
		is Node.Account -> node.accountId
		is Node.Section -> node.accountId
		is Node.Entry -> node.accountId
	}
}
