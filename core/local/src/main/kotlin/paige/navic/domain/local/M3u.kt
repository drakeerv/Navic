/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.domain.local

import android.content.Context
import android.net.Uri
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader

data class M3UPlaylistImport(
	val sourceUri: String,
	val name: String?,
	val entries: List<List<LocalPath>>,
	val parsed: Boolean = true
)

data class ImportedPlaylist(val name: String?, val paths: List<List<LocalPath>>)

class LocalPlaylistImporter(private val context: Context) {
	private val volumeManager = LocalVolumeManager(context)

	fun import(uri: Uri): ImportedPlaylist? {
		val filePath = unpackDocumentUri(context, uri)
			?: LocalPath(Volume.ThirdParty(uri), Components.root())
		return try {
			context.contentResolverSafe().openInputStream(uri)?.use { stream ->
				val imported = readM3u(stream, filePath.directory) ?: return@use null
				val name = imported.name
				if (name != null) return@use imported
				val fileName = filePath.name ?: return@use imported
				var newName = fileName.split(".")[0]
				newName = newName.replace(Regex("[_-]"), " ")
				newName = newName.replace(Regex("\\s+"), " ")
				ImportedPlaylist(newName, imported.paths)
			}
		} catch (e: Exception) {
			null
		}
	}

	private fun readM3u(stream: InputStream, workingDirectory: LocalPath): ImportedPlaylist? {
		val volumes = volumeManager.volumes()
		val reader = BufferedReader(InputStreamReader(stream))
		val paths = mutableListOf<List<LocalPath>>()
		var name: String? = null
		consumeFile@ while (true) {
			var path: String?
			collectMetadata@ while (true) {
				val currentLine =
					(reader.readLine() ?: break@consumeFile).correctWhitespace()
						?: continue@collectMetadata
				if (currentLine.startsWith("#")) {
					val split = currentLine.split(":", limit = 2)
					if (split[0] == "#PLAYLIST") name = split.getOrNull(1)?.correctWhitespace()
				} else {
					path = currentLine
					break@collectMetadata
				}
			}
			val interpretations = interpretPath(path!!)
			val possibilities =
				interpretations.flatMap { expandInterpretation(it, workingDirectory, volumes) }
			paths.add(possibilities)
		}
		return if (paths.isNotEmpty()) ImportedPlaylist(name, paths) else null
	}

	private data class InterpretedPath(val components: Components, val likelyAbsolute: Boolean)

	private fun interpretPath(path: String): List<InterpretedPath> =
		when {
			path.startsWith('/') -> listOf(InterpretedPath(Components.parseUnix(path), true))
			path.startsWith("./") -> listOf(InterpretedPath(Components.parseUnix(path), false))
			path.matches(WINDOWS_VOLUME_PREFIX_REGEX) ->
				listOf(InterpretedPath(Components.parseWindows(path.substring(2)), true))

			path.startsWith("\\") -> listOf(InterpretedPath(Components.parseWindows(path), true))
			path.startsWith(".\\") -> listOf(InterpretedPath(Components.parseWindows(path), false))
			else -> listOf(
				InterpretedPath(Components.parseUnix(path), false),
				InterpretedPath(Components.parseWindows(path), true)
			)
		}

	private fun expandInterpretation(
		path: InterpretedPath,
		workingDirectory: LocalPath,
		volumes: List<Volume>
	): List<LocalPath> {
		val absoluteInterpretation = LocalPath(workingDirectory.volume, path.components)
		val relativeInterpretation = LocalPath(
			workingDirectory.volume,
			path.components.absoluteTo(workingDirectory.components)
		)
		val volumeExactMatch = volumes.find { it.components?.contains(path.components) == true }
		val volumeInterpretation = volumeExactMatch?.let {
			val components = it.components!!.containing(path.components)
			LocalPath(volumeExactMatch, components)
		}
		return if (path.likelyAbsolute) {
			listOfNotNull(volumeInterpretation, absoluteInterpretation, relativeInterpretation)
		} else {
			listOfNotNull(relativeInterpretation, volumeInterpretation, absoluteInterpretation)
		}
	}

	private fun Components.absoluteTo(workingDirectory: Components): Components {
		var absolute = workingDirectory
		for (component in components) {
			absolute = when (component) {
				".." -> absolute.parent()
				"." -> absolute
				else -> absolute.child(component)
			}
		}
		return absolute
	}

	private companion object {
		val WINDOWS_VOLUME_PREFIX_REGEX = Regex("^[A-Za-z]:\\\\.*")
	}
}
