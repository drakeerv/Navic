/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.widgets.miniplayer

import paige.navic.widgets.nowplaying.NowPlayingReceiver

class MiniPlayerReceiver : NowPlayingReceiver() {
	override val widgetClass = MiniPlayerWidget::class.java
}
