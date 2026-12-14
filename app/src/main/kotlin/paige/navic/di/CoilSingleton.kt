/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.di

import android.content.Context
import androidx.core.net.toUri
import coil3.ImageLoader
import coil3.annotation.ExperimentalCoilApi
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.intercept.Interceptor
import coil3.memory.MemoryCache
import coil3.network.ktor3.KtorNetworkFetcherFactory
import coil3.request.CachePolicy
import coil3.request.ImageResult
import coil3.request.crossfade
import coil3.serviceLoaderEnabled
import coil3.size.Dimension
import okhttp3.OkHttpClient
import paige.navic.domain.manager.session.connectivity.ReachabilityFlow
import paige.navic.domain.media.CoverArtCache
import paige.navic.util.network.buildKtorClient
import java.io.IOException
import kotlin.math.abs

class CoilSingleton(
	private val context: Context,
	private val coverArtCache: CoverArtCache,
	private val reachability: ReachabilityFlow,
	okHttpClient: OkHttpClient
) {
	private var sharedDiskCache: DiskCache? = null
	private var sharedMemoryCache: MemoryCache? = null

	@OptIn(ExperimentalCoilApi::class)
	private val networkFetcher = KtorNetworkFetcherFactory(
		httpClient = buildKtorClient(okHttpClient)
	)

	// https://slack-chats.kotlinlang.org/t/8294624/hi-i-m-using-coil-to-load-images-in-compose-and-i-need-to-se
	private inner class SizeInterceptor : Interceptor {
		private val sizes = listOf(50, 100, 200, 512, 1024, 4096)

		override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
			val request = chain.request
			val width = chain.size.width
			val newRequest = if (width is Dimension.Pixels && request.data is String) {
				val url = (request.data as String).replace(
					Regex("[?&]size=[0-9]+"), ""
				)

				val targetSize = sizes.minBy { abs(it - width.px) }.toString()

				val uri = url.toUri()
				val newUri = uri
					.buildUpon()
					.appendQueryParameter("size", targetSize)
					.build()

				val idParam = uri.getQueryParameter("id")
				val baseKey = idParam ?: request.diskCacheKey ?: url
				val sizedKey = "${baseKey}#size=$targetSize"

				val diskCache = getDiskCache()
				val [finalData, finalCacheKey] = when {
					diskCache.openSnapshot(sizedKey)?.use { true } == true -> {
						newUri to sizedKey
					}

					diskCache.openSnapshot(baseKey)?.use { true } == true -> {
						request.data to baseKey
					}

					else -> {
						newUri to sizedKey
					}
				}

				val builder = request.newBuilder().data(finalData)
				request.memoryCacheKey?.let {
					builder.memoryCacheKey(finalCacheKey)
				}
				request.diskCacheKey?.let {
					builder.diskCacheKey(finalCacheKey)
				}
				builder.build()
			} else {
				request
			}
			return chain.withRequest(newRequest).proceed()
		}
	}

	private inner class LocalCoverInterceptor : Interceptor {
		override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
			val request = chain.request
			val dataStr = request.data as? String
			val coverId = when {
				dataStr == null -> null
				dataStr.startsWith("ar_") -> dataStr
				else -> dataStr.toUri().getQueryParameter("id")
			} ?: request.diskCacheKey?.substringBefore("#size=")

			val requestedSize = (chain.size.width as? Dimension.Pixels)?.px
			val file = coverId?.let { coverArtCache.file(it, requestedSize) }
				?: return chain.proceed()

			return chain.withRequest(
				request.newBuilder()
					.data(file)
					.diskCachePolicy(CachePolicy.DISABLED)
					.build()
			).proceed()
		}
	}

	private val sizeInterceptor = SizeInterceptor()
	private val localCoverInterceptor = LocalCoverInterceptor()

	private inner class OfflineNetworkInterceptor : Interceptor {
		override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
			val data = chain.request.data
			val remote = data is String &&
				(data.startsWith("http://") || data.startsWith("https://"))
			if (!remote || reachability.isReachable.value) return chain.proceed()
			throw IOException("Offline")
		}
	}

	private val offlineNetworkInterceptor = OfflineNetworkInterceptor()

	val coilImageLoader: ImageLoader by lazy { getImageLoader() }
	val staticCoilImageLoader: ImageLoader by lazy { getStaticImageLoader() }

	fun clearMemoryCache() {
		sharedMemoryCache?.clear()
	}

	private fun getDiskCache(): DiskCache {
		return sharedDiskCache ?: DiskCache.Builder()
			.directory(context.cacheDir.resolve("image_cache"))
			.maxSizeBytes(2L shl 30)
			.build().also { sharedDiskCache = it }
	}

	private fun getMemoryCache(): MemoryCache {
		return sharedMemoryCache ?: MemoryCache.Builder()
			.maxSizePercent(context, 0.15)
			.build().also { sharedMemoryCache = it }
	}

	private fun getImageLoader(): ImageLoader {
		return ImageLoader.Builder(context)
			.components {
				add(networkFetcher)
				add(localCoverInterceptor)
				add(sizeInterceptor)
				add(offlineNetworkInterceptor)
			}
			.diskCache { getDiskCache() }
			.memoryCache { getMemoryCache() }
			.crossfade(true)
			.build()
	}

	/**
	 * image loader which doesn't animate GIFs
	 *
	 * only used in `BlendBackground.kt` right now
	 */
	private fun getStaticImageLoader(): ImageLoader {
		return ImageLoader.Builder(context)
			.serviceLoaderEnabled(false)
			.components {
				add(networkFetcher)
				add(localCoverInterceptor)
				add(sizeInterceptor)
				add(offlineNetworkInterceptor)
			}
			.diskCache { getDiskCache() }
			.memoryCache { getMemoryCache() }
			.crossfade(true)
			.build()
	}
}
