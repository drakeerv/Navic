/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.widgets.turntable

import paige.navic.widgets.nowplaying.NowPlayingReceiver

class TurnTableReceiver : NowPlayingReceiver() {
	override val widgetClass = TurnTableWidget::class.java
}
