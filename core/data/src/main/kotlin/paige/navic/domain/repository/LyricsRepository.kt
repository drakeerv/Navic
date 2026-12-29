/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.domain.repository

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.net.toUri
import com.russhwolf.settings.Settings
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.accept
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.Url
import io.ktor.http.isSuccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import org.mozilla.universalchardet.ReaderFactory
import paige.navic.core.common.util.Logger
import paige.navic.database.dao.LyricDao
import paige.navic.database.dao.SongDao
import paige.navic.database.entity.LyricEntity
import paige.navic.database.mapper.toDomainModel
import paige.navic.domain.local.LyricsReader
import paige.navic.domain.manager.session.SessionManager
import paige.navic.domain.manager.session.isLocal
import paige.navic.domain.model.DomainSong
import paige.navic.domain.model.lyrics.LyricsCandidate
import paige.navic.domain.model.lyrics.LyricsConfig
import paige.navic.domain.model.lyrics.LyricsLine
import paige.navic.domain.model.lyrics.LyricsProvider
import paige.navic.domain.model.lyrics.LyricsResult
import paige.navic.domain.parser.LyricsContentParser
import java.io.File
import kotlin.math.abs
import kotlin.time.Duration.Companion.milliseconds

class LyricsRepository(
	private val context: Context,
	private val lyricDao: LyricDao,
	private val songDao: SongDao,
	private val settings: Settings,
	private val sessionManager: SessionManager,
	private val okHttpClient: OkHttpClient
) {
	private val client = HttpClient(OkHttp) {
		install(HttpTimeout) {
			requestTimeoutMillis = 40000
			connectTimeoutMillis = 40000
			socketTimeoutMillis = 40000
		}

		engine {
			preconfigured = okHttpClient
		}
	}
	private val json = Json { ignoreUnknownKeys = true }

	private val candidateCacheLock = Any()
	private val candidateCache =
		object : LinkedHashMap<String, MutableMap<String, List<LyricsCandidate>>>(32, 0.75f, true) {
			override fun removeEldestEntry(
				eldest: MutableMap.MutableEntry<String, MutableMap<String, List<LyricsCandidate>>>?
			): Boolean = size > MAX_CACHED_SONGS
		}

	companion object {
		const val PROVIDER_LOCAL_FILE = "Local file"
		const val PROVIDER_EMBEDDED = "Embedded"

		// regex for finding parenthesis as they are often for crediting producers which can make lrclib
		// miss a search. example "songTitle (prod. producer123)"
		private val PARENTHETICAL = Regex("""\([^)]*\)""")
		private val REPEATED_WHITESPACE = Regex("""\s+""")
		private val MIRROR_TIMEOUT = 8_000.milliseconds
		private const val MAX_CACHED_SONGS = 30
	}

	fun isLocalSession(): Boolean = sessionManager.isLocal()

	fun getConfiguredProviders(): List<LyricsProvider> = getConfig().providers

	fun getCachedCandidates(songId: String): Map<String, List<LyricsCandidate>> =
		synchronized(candidateCacheLock) {
			candidateCache[songId]?.toMap().orEmpty()
		}

	private fun putCachedCandidates(
		songId: String,
		providerKey: String,
		candidates: List<LyricsCandidate>
	) {
		synchronized(candidateCacheLock) {
			val byProvider = candidateCache.getOrPut(songId) { LinkedHashMap() }
			byProvider[providerKey] = candidates
		}
	}

	private fun getConfig(): LyricsConfig {
		try {
			val raw = settings.getStringOrNull(LyricsConfig.KEY)
				?: return LyricsConfig.Default
			val config: LyricsConfig = json.decodeFromString(raw)
			return config.takeIf { it.version == LyricsConfig.VERSION }
				?: LyricsConfig.Default
		} catch (ex: Exception) {
			Logger.w("LyricsRepository", "failed to load config", ex)
			return LyricsConfig.Default
		}
	}

	suspend fun fetchLyrics(songId: String, forceRefresh: Boolean = false): LyricsResult? {
		val song = songDao.getSongById(songId)?.toDomainModel() ?: return null
		val isLocal = sessionManager.isLocal()
		val config = getConfig()

		if (!forceRefresh) {
			try {
				val cached = lyricDao.getLyrics(songId)
				if (cached != null) {
					val parsed = LyricsContentParser.parse(cached.rawContent)
					if (!parsed.isNullOrEmpty()) {
						return LyricsResult(
							lines = parsed,
							providerName = cached.providerName,
							rawContent = cached.rawContent
						)
					}
				}
			} catch (ex: Exception) {
				Logger.w("LyricsRepository", "failed getting cached lyrics", ex)
			}
		}

		val providerKeys = buildList {
			if (isLocal) {
				add(PROVIDER_LOCAL_FILE)
				add(PROVIDER_EMBEDDED)
			}
			config.providers
				.filter { it.enabled }
				.forEach { add(it.id.name) }
		}

		val fetchedByProvider = coroutineScope {
			providerKeys.map { key ->
				async {
					val candidates = fetchCandidatesInternal(song, key, config)
					key to candidates
				}
			}.awaitAll()
		}

		val allCandidates = mutableListOf<LyricsCandidate>()
		fetchedByProvider.forEach { [key, candidates] ->
			putCachedCandidates(songId, key, candidates)
			allCandidates.addAll(candidates)
		}

		val best = rankCandidates(allCandidates, song, config).firstOrNull() ?: return null
		persistSelection(songId, best)
		return best.toResult()
	}

	suspend fun fetchProviderCandidates(
		songId: String,
		providerKey: String,
		forceRefresh: Boolean = false
	): List<LyricsCandidate> {
		if (!forceRefresh) {
			synchronized(candidateCacheLock) {
				candidateCache[songId]?.get(providerKey)?.let { return it }
			}
		}

		val song = songDao.getSongById(songId)?.toDomainModel() ?: return emptyList()
		val config = getConfig()
		val candidates = fetchCandidatesInternal(song, providerKey, config)
		putCachedCandidates(songId, providerKey, candidates)
		return candidates
	}

	suspend fun selectCandidate(songId: String, candidate: LyricsCandidate): LyricsResult {
		persistSelection(songId, candidate)
		return candidate.toResult()
	}

	private suspend fun persistSelection(songId: String, candidate: LyricsCandidate) {
		try {
			lyricDao.insertLyrics(
				LyricEntity(
					songId = songId,
					providerName = candidate.providerName,
					rawContent = candidate.rawContent
				)
			)
		} catch (e: Exception) {
			Logger.e("LyricsRepository", "Failed to cache lyrics for $songId", e)
		}
	}

	private fun rankCandidates(
		candidates: List<LyricsCandidate>,
		song: DomainSong,
		config: LyricsConfig
	): List<LyricsCandidate> {
		val songDurationMs = song.duration.inWholeMilliseconds
		val providerPriority = config.providers
			.filter { it.enabled }
			.mapIndexed { index, provider -> provider.id.name to index }
			.toMap()

		fun priorityOf(providerKey: String): Int = when (providerKey) {
			PROVIDER_LOCAL_FILE -> -2
			PROVIDER_EMBEDDED -> -1
			else -> providerPriority[providerKey] ?: Int.MAX_VALUE
		}

		return candidates.sortedWith(
			compareByDescending<LyricsCandidate> { it.syncType.rank }
				.thenBy { priorityOf(it.providerKey) }
				.thenBy { candidate ->
					candidate.durationMs?.let { abs(it - songDurationMs) } ?: Long.MAX_VALUE
				}
		)
	}

	private suspend fun fetchCandidatesInternal(
		song: DomainSong,
		providerKey: String,
		config: LyricsConfig
	): List<LyricsCandidate> = try {
		when (providerKey) {
			PROVIDER_LOCAL_FILE -> readSidecarCandidate(song)
			PROVIDER_EMBEDDED -> readEmbeddedCandidate(song)
			LyricsProvider.Id.SERVER_PROVIDED.name -> fetchServerCandidates(song)
			LyricsProvider.Id.LRCLIB.name -> fetchLrcLibCandidates(song, config)
			LyricsProvider.Id.LYRICS_PLUS.name -> fetchLyricsPlusCandidates(song, config)
			else -> emptyList()
		}
	} catch (e: Exception) {
		Logger.e("LyricsRepository", "Provider $providerKey failed!", e)
		emptyList()
	}

	private suspend fun readSidecarCandidate(song: DomainSong): List<LyricsCandidate> {
		val raw = readSidecarLyrics(song) ?: return emptyList()
		val parsed = LyricsContentParser.parse(raw) ?: return emptyList()
		if (parsed.isEmpty()) return emptyList()
		return listOf(
			LyricsCandidate(
				id = "local_file:${song.id}",
				providerKey = PROVIDER_LOCAL_FILE,
				providerName = PROVIDER_LOCAL_FILE,
				title = song.title,
				subtitle = "${parsed.size} lines",
				durationMs = song.duration.inWholeMilliseconds,
				lines = parsed,
				rawContent = raw
			)
		)
	}

	private suspend fun readEmbeddedCandidate(song: DomainSong): List<LyricsCandidate> {
		val raw = readEmbeddedLyrics(song) ?: return emptyList()
		val parsed = LyricsContentParser.parse(raw) ?: return emptyList()
		if (parsed.isEmpty()) return emptyList()
		return listOf(
			LyricsCandidate(
				id = "embedded:${song.id}",
				providerKey = PROVIDER_EMBEDDED,
				providerName = PROVIDER_EMBEDDED,
				title = song.title,
				subtitle = "${parsed.size} lines",
				durationMs = song.duration.inWholeMilliseconds,
				lines = parsed,
				rawContent = raw
			)
		)
	}

	private suspend fun fetchServerCandidates(song: DomainSong): List<LyricsCandidate> {
		val serverLyricsList = sessionManager.server?.getLyricsList(song.id).orEmpty()
		val candidates = serverLyricsList.mapIndexedNotNull { index, serverLyrics ->
			val lines = serverLyrics.lines.flatMap { line ->
				if (!serverLyrics.synced && line.text.contains("\n")) {
					line.text.lineSequence()
						.filter { it.isNotBlank() }
						.map { LyricsLine(time = null, text = it.trim()) }
						.toList()
				} else {
					val time = if (serverLyrics.synced) line.startMillis?.milliseconds else null
					listOf(LyricsLine(time = time, text = line.text))
				}
			}
			if (lines.isEmpty()) return@mapIndexedNotNull null

			val rawContent = lines.joinToString("\n") { l ->
				val t = l.time
				if (t != null) {
					val m = t.inWholeMinutes.toString().padStart(2, '0')
					val s = (t.inWholeSeconds % 60).toString().padStart(2, '0')
					val ms = ((t.inWholeMilliseconds % 1000) / 10).toString().padStart(2, '0')
					"[$m:$s.$ms]${l.text}"
				} else {
					l.text
				}
			}

			val langLabel = serverLyrics.lang?.takeIf { it.isNotBlank() }?.uppercase()
			LyricsCandidate(
				id = "server:$index:${rawContent.hashCode()}",
				providerKey = LyricsProvider.Id.SERVER_PROVIDED.name,
				providerName = LyricsProvider.Id.SERVER_PROVIDED.name,
				title = langLabel ?: song.title,
				subtitle = "${lines.size} lines",
				durationMs = null,
				lines = lines,
				rawContent = rawContent
			)
		}

		return candidates.sortedByDescending { it.syncType.rank }
	}

	private suspend fun readSidecarLyrics(song: DomainSong): String? {
		val filePath = song.filePath ?: return null
		return withContext(Dispatchers.IO) {
			val uri = filePath.toUri()
			if (uri.scheme == "file") {
				val path = uri.path ?: return@withContext null
				readSidecarFile(File(path).parentFile, File(path).name)
			} else {
				readSidecarUri(uri)
			}
		}
	}

	private suspend fun readEmbeddedLyrics(song: DomainSong): String? {
		val filePath = song.filePath ?: return null
		return LyricsReader.read(context, filePath.toUri(), song.mimeType)
	}

	private fun readSidecarFile(directory: File?, fileName: String): String? {
		if (directory == null) return null
		val base = fileName.substringBeforeLast('.', fileName)
		return listOf("$base.lrc", "$fileName.lrc")
			.map { directory.resolve(it) }
			.firstOrNull { it.isFile && it.canRead() }
			?.readBytes()
			?.let {
				ReaderFactory.createBufferedReader(it).readText()
			}
	}

	private fun readSidecarUri(uri: Uri): String? = runCatching {
		val treeUri = DocumentsContract.buildTreeDocumentUri(
			uri.authority ?: return@runCatching null,
			DocumentsContract.getTreeDocumentId(uri)
		)
		val documentId = DocumentsContract.getDocumentId(uri)
		val slash = documentId.lastIndexOf('/')
		val directory = if (slash >= 0) documentId.substring(0, slash + 1) else ""
		val fileName = documentId.substring(slash + 1)
		val base = fileName.substringBeforeLast('.', fileName)
		listOf("$directory$base.lrc", "$directory$fileName.lrc")
			.firstNotNullOfOrNull { siblingId ->
				runCatching {
					val siblingUri =
						DocumentsContract.buildDocumentUriUsingTree(treeUri, siblingId)
					context.contentResolver.openInputStream(siblingUri)?.use { inputStream ->
						inputStream.readBytes().let {
							ReaderFactory.createBufferedReader(it).readText()
						}
					}
				}.getOrNull()
			}
	}.getOrNull()

	private suspend fun fetchLrcLibCandidates(
		song: DomainSong,
		config: LyricsConfig
	): List<LyricsCandidate> {
		return try {
			val response = client.get(config.lrcLibBaseUrl) {
				// using /api/search with q param to search for lyrics more loosely, finds lyrics
				// more consistently because of how one may tag their music. Also looking at how i.e
				// navidrome tags albumless songs with [Unknown Album] which will never find a result
				parameter("q", "${song.title.withoutParentheticals()} ${song.artistName}")
				accept(ContentType.Application.Json)
			}
			if (!response.status.isSuccess()) {
				throw Exception("unsuccessful status code ${response.status.value}")
			}

			val results = json.parseToJsonElement(response.bodyAsText()).jsonArray
			val songDurationMs = song.duration.inWholeMilliseconds

			results.mapIndexedNotNull { index, element ->
				val obj = element.jsonObject
				if (obj.lyricsOrNull("syncedLyrics") == null &&
					obj.lyricsOrNull("plainLyrics") == null
				) {
					return@mapIndexedNotNull null
				}

				val raw = element.toString()
				val parsed = LyricsContentParser.parse(raw) ?: return@mapIndexedNotNull null
				if (parsed.isEmpty()) return@mapIndexedNotNull null

				val itemId = obj["id"]?.jsonPrimitive?.contentOrNull ?: index.toString()
				val trackName = obj["trackName"]?.jsonPrimitive?.contentOrNull
					?: obj["name"]?.jsonPrimitive?.contentOrNull
					?: song.title
				val artistName = obj["artistName"]?.jsonPrimitive?.contentOrNull
				val albumName = obj["albumName"]?.jsonPrimitive?.contentOrNull
				val durationMs = obj["duration"]?.jsonPrimitive?.doubleOrNull
					?.let { (it * 1000.0).toLong() }

				val subtitle = listOfNotNull(
					artistName?.takeIf { it.isNotBlank() },
					albumName?.takeIf { it.isNotBlank() }
				).joinToString(" • ").ifBlank { null }

				LyricsCandidate(
					id = "lrclib:$itemId",
					providerKey = LyricsProvider.Id.LRCLIB.name,
					providerName = LyricsProvider.Id.LRCLIB.name,
					title = trackName,
					subtitle = subtitle,
					durationMs = durationMs,
					lines = parsed,
					rawContent = raw
				)
			}.sortedWith(
				compareByDescending<LyricsCandidate> { it.syncType.rank }
					.thenBy { candidate ->
						candidate.durationMs?.let { abs(it - songDurationMs) } ?: Long.MAX_VALUE
					}
			)
		} catch (ex: Exception) {
			Logger.w("LyricsRepository", "failed fetching from lrclib", ex)
			emptyList()
		}
	}

	private fun JsonElement.lyricsOrNull(key: String): String? =
		jsonObject[key]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }

	// remove parts of song title as defined by regex PARENTHETICAL
	private fun String.withoutParentheticals(): String =
		replace(PARENTHETICAL, " ")
			.replace(REPEATED_WHITESPACE, " ")
			.trim()
			.ifEmpty { this }

	private suspend fun fetchLyricsPlusCandidates(
		song: DomainSong,
		config: LyricsConfig
	): List<LyricsCandidate> = coroutineScope {
		val responses = config.lyricsPlusMirrors.map { baseUrl ->
			async {
				withTimeoutOrNull(MIRROR_TIMEOUT) {
					try {
						val response = client.get("$baseUrl/v2/lyrics/get") {
							parameter("title", song.title)
							parameter("artist", song.artistName)
							parameter("album", song.albumTitle)
							parameter("duration", song.duration)
							accept(ContentType.Application.Json)
						}
						if (response.status.isSuccess()) {
							baseUrl to response.bodyAsText()
						} else {
							throw Exception("unsuccessful status code ${response.status.value}")
						}
					} catch (ex: Exception) {
						Logger.w(
							"LyricsRepository",
							"failed fetching from provider $baseUrl",
							ex
						)
						null
					}
				}
			}
		}.awaitAll().filterNotNull()

		val seenRaw = mutableSetOf<String>()
		responses.mapNotNull { [baseUrl, body] ->
			val normalized = body.trim()
			if (!seenRaw.add(normalized)) return@mapNotNull null

			val parsed = LyricsContentParser.parse(body) ?: return@mapNotNull null
			if (parsed.isEmpty()) return@mapNotNull null

			val host = runCatching { Url(baseUrl).host }.getOrDefault(baseUrl)
			val metadata = runCatching {
				json.parseToJsonElement(body).jsonObject["metadata"]?.jsonObject
			}.getOrNull()
			val source = metadata?.get("source")?.jsonPrimitive?.contentOrNull
				?.takeIf { it.isNotBlank() }
			val title = metadata?.get("title")?.jsonPrimitive?.contentOrNull
				?.takeIf { it.isNotBlank() }
				?: song.title
			val subtitle = listOfNotNull(source, host).joinToString(" • ").ifBlank { null }

			LyricsCandidate(
				id = "lyricsplus:${normalized.hashCode()}",
				providerKey = LyricsProvider.Id.LYRICS_PLUS.name,
				providerName = LyricsProvider.Id.LYRICS_PLUS.name,
				title = title,
				subtitle = subtitle,
				durationMs = null,
				lines = parsed,
				rawContent = body
			)
		}.sortedByDescending { it.syncType.rank }
	}
}
