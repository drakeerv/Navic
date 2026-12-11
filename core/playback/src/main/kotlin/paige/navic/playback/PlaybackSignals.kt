/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.playback

import android.os.SystemClock

class PlaybackSignals {
	private val lock = Any()
	private val autoFilled = LinkedHashSet<String>()

	@Volatile
	private var ignoreUntil = 0L

	fun markAutoFilled(id: String) = synchronized(lock) {
		autoFilled.add(id)
		if (autoFilled.size > 300) {
			val it = autoFilled.iterator()
			if (it.hasNext()) {
				it.next()
				it.remove()
			}
		}
	}

	fun isAutoFilled(id: String): Boolean = synchronized(lock) { id in autoFilled }

	fun markManualNavigation() {
		ignoreUntil = SystemClock.elapsedRealtime() + 2_000L
	}

	fun consumeManualNavigation(): Boolean {
		val hit = SystemClock.elapsedRealtime() < ignoreUntil
		ignoreUntil = 0L
		return hit
	}
}
