/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import kotlinx.coroutines.flow.MutableStateFlow
import org.koin.android.ext.android.inject
import paige.navic.performance.PerformanceMonitor
import paige.navic.util.withAppLocale

class MainActivity : ComponentActivity() {
	private val performanceMonitor: PerformanceMonitor by inject()

	val intentFlow = MutableStateFlow<Intent?>(null)

	override fun attachBaseContext(newBase: Context) {
		super.attachBaseContext(newBase.withAppLocale())
	}

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		enableEdgeToEdge()
		intentFlow.value = intent
		setContent { App(intentFlow = intentFlow) }
		performanceMonitor.track(window)
	}

	override fun onDestroy() {
		if (!isChangingConfigurations) {
			performanceMonitor.stop()
		}
		super.onDestroy()
	}

	override fun onNewIntent(intent: Intent) {
		super.onNewIntent(intent)
		setIntent(intent)
		intentFlow.value = intent
	}
}
