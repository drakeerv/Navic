/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.domain.local

import android.content.Context

interface LocalCache {
	suspend fun read(file: LocalFile): CacheRead

	suspend fun write(audio: ExtractedAudio)

	suspend fun cleanup(excluding: List<LocalFile>)
}

interface LibraryWriter {
	suspend fun begin()

	suspend fun write(song: PreSong)

	suspend fun write(playlist: M3UPlaylistImport) {}

	suspend fun finish(): Set<String>
}

class LocalLibraryScanner(
	private val context: Context,
	private val fileSystem: LocalFileSystem,
	private val separators: String,
	private val cache: LocalCache,
	private val writer: LibraryWriter,
	private val coverStore: LocalCoverStore
) {
	private val reader = KTagLibReader(context)
	private val interpreter = TagInterpreter(Separators.from(separators))
	private val playlistImporter = LocalPlaylistImporter(context)

	suspend fun run(onProgress: suspend (loaded: Int, explored: Int) -> Unit) {
		writer.begin()
		val files = fileSystem.explore()
		val explored = files.size
		onProgress(0, explored)
		val exclude = mutableListOf<LocalFile>()
		var loaded = 0
		for (file in files) {
			if (file.isM3u()) {
				val imported = playlistImporter.import(file.uri)
				writer.write(
					M3UPlaylistImport(
						sourceUri = file.uri.toString(),
						name = imported?.name,
						entries = imported?.paths.orEmpty(),
						parsed = imported != null
					)
				)
			} else if (file.isAudioCandidate()) {
				val audio = when (val cached = cache.read(file)) {
					is CacheRead.Hit -> {
						val coverId = cached.audio.coverId
						if (coverId != null && !coverStore.exists(coverId)) {
							extract(file, cached.audio.addedMs)
						} else {
							cached.audio
						}
					}

					is CacheRead.Stale -> extract(file, cached.addedMs)
					CacheRead.Miss -> extract(file, null)
				}
				if (audio != null) {
					exclude.add(file)
					writer.write(interpreter.interpret(audio))
				}
			}
			loaded++
			onProgress(loaded, explored)
		}
		cache.cleanup(exclude)
		val usedCovers = writer.finish()
		coverStore.cleanup(usedCovers)
	}

	private suspend fun extract(file: LocalFile, fallbackAddedMs: Long?): ExtractedAudio? {
		val raw = reader.readMetadata(file) ?: return null
		val tags = TagParser.parse(raw.propertyMap, raw.properties.durationMs)
		val artwork = reader.readArtwork(file)
		val coverId = coverStore.create(file, artwork)
		val addedMs = file.resolveAddedMs() ?: fallbackAddedMs ?: System.currentTimeMillis()
		val audio = ExtractedAudio(
			file = file,
			properties = raw.properties,
			tags = tags,
			coverId = coverId,
			addedMs = addedMs
		)
		cache.write(audio)
		return audio
	}

	private fun LocalFile.isM3u(): Boolean =
		mimeType.equals("audio/x-mpegurl", ignoreCase = true) ||
			path.name?.substringAfterLast('.', "")?.lowercase() in setOf("m3u", "m3u8")

	private fun LocalFile.isAudioCandidate(): Boolean =
		mimeType.startsWith("audio/") ||
			mimeType == "application/ogg" ||
			mimeType == "application/x-ogg" ||
			mimeType == "application/octet-stream"
}
