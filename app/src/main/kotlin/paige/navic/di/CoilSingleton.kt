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
import kotlinx.coroutines.Dispatchers
import okhttp3.OkHttpClient
import paige.navic.domain.manager.session.connectivity.ReachabilityFlow
import paige.navic.domain.media.CoverArtCache
import paige.navic.util.network.buildKtorClient
import kotlin.math.abs

class CoilSingleton(
	private val context: Context,
	private val coverArtCache: CoverArtCache,
	private val reachability: ReachabilityFlow,
	okHttpClient: OkHttpClient
) {
	private val sharedDiskCache: DiskCache by lazy {
		DiskCache.Builder()
			.directory(context.cacheDir.resolve("image_cache"))
			.maxSizeBytes(2L shl 30)
			.build()
	}

	private val sharedMemoryCache: MemoryCache by lazy {
		MemoryCache.Builder()
			.maxSizePercent(context, 0.10)
			.build()
	}

	@OptIn(ExperimentalCoilApi::class)
	private val networkFetcher = KtorNetworkFetcherFactory(
		httpClient = buildKtorClient(okHttpClient)
	)

	// https://slack-chats.kotlinlang.org/t/8294624/hi-i-m-using-coil-to-load-images-in-compose-and-i-need-to-se
	private class SizeInterceptor : Interceptor {
		private val sizes = listOf(50, 100, 200, 512, 1024, 4096)

		override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
			val request = chain.request
			val width = chain.size.width
			val dataStr = request.data as? String
			val newRequest = if (width is Dimension.Pixels && dataStr != null) {
				val url = dataStr.replace(
					Regex("[?&]size=[0-9]+"), ""
				)

				val targetSize = sizes.minBy { abs(it - width.px) }.toString()

				val uri = url.toUri()
				val newUri = uri
					.buildUpon()
					.appendQueryParameter("size", targetSize)
					.build()

				val builder = request.newBuilder().data(newUri)
				request.memoryCacheKey?.let {
					builder.memoryCacheKey("$it#size=$targetSize")
				}
				request.diskCacheKey?.let {
					builder.diskCacheKey("$it#size=$targetSize")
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
			val coverId = (request.data as? String)
				?.toUri()
				?.getQueryParameter("id")
				?: request.diskCacheKey?.substringBefore("#size=")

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
			val request = chain.request
			val data = request.data
			val remote = data is String &&
				(data.startsWith("http://") || data.startsWith("https://"))
			if (!remote || reachability.isReachable.value) return chain.proceed()
			return chain.withRequest(
				request.newBuilder()
					.networkCachePolicy(CachePolicy.DISABLED)
					.build()
			).proceed()
		}
	}

	private val offlineNetworkInterceptor = OfflineNetworkInterceptor()

	val coilImageLoader: ImageLoader by lazy { getImageLoader() }
	val staticCoilImageLoader: ImageLoader by lazy { getStaticImageLoader() }

	fun clearMemoryCache() {
		sharedMemoryCache.clear()
	}

	private fun getImageLoader(): ImageLoader {
		return ImageLoader.Builder(context)
			.components {
				add(networkFetcher)
				add(sizeInterceptor)
				add(localCoverInterceptor)
				add(offlineNetworkInterceptor)
			}
			.diskCache { sharedDiskCache }
			.memoryCache { sharedMemoryCache }
			.decoderCoroutineContext(Dispatchers.Default.limitedParallelism(3))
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
				add(sizeInterceptor)
				add(localCoverInterceptor)
				add(offlineNetworkInterceptor)
			}
			.diskCache { sharedDiskCache }
			.memoryCache { sharedMemoryCache }
			.decoderCoroutineContext(Dispatchers.Default.limitedParallelism(3))
			.crossfade(true)
			.build()
	}
}
