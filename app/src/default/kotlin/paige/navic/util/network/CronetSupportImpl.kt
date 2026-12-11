/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.util.network

import android.content.Context
import com.google.android.gms.net.CronetProviderInstaller
import com.google.net.cronet.okhttptransport.CronetInterceptor
import okhttp3.Interceptor
import org.chromium.net.CronetEngine

class CronetSupportImpl : CronetSupport {
	private var interceptor: Interceptor? = null

	override fun install(context: Context) {
		CronetProviderInstaller.installProvider(context)
	}

	@Synchronized
	override fun createInterceptor(context: Context): Interceptor? {
		interceptor?.let { return it }
		return runCatching {
			CronetInterceptor
				.newBuilder(
					CronetEngine
						.Builder(context)
						.enableQuic(true)
						.build()
				)
				.build()
		}.getOrNull()?.also { interceptor = it }
	}
}
