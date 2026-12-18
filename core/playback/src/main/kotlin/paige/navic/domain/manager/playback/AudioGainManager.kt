/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.domain.manager.playback

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import paige.navic.domain.model.DomainReplayGain
import paige.navic.domain.model.DomainSong
import paige.navic.domain.model.settings.ReplayGainMode
import paige.navic.playback.exoplayer.ExoStateHolder
import paige.navic.playback.exoplayer.impl.playback.ExoAudioGainProcessor

@OptIn(UnstableApi::class)
class AudioGainManager : KoinComponent {
	private val stateHolder: ExoStateHolder by inject()

	fun applyAudioGainForSong(
		song: DomainSong,
		rgAmpGain: Float,
		ampGain: Float,
		preventClipping: Boolean,
		replayGainMode: ReplayGainMode,
		isAlbumQueue: Boolean,
		targetProcessorIndices: List<Int>? = null
	) {
		val processors = targetProcessorIndices?.mapNotNull { stateHolder.gainProcessors.getOrNull(it) }
			?: stateHolder.gainProcessors

		processors.forEach { processor ->
			processor.rgAmpValue = rgAmpGain
			processor.ampValue = ampGain
			processor.preventClipping = preventClipping

			if (replayGainMode != ReplayGainMode.Off) {
				val replayGain = song.replayGain
				if (replayGain != null) {
					processor.setReplayGainMetadata(replayGain)
					val effectiveMode = if (replayGainMode != ReplayGainMode.Dynamic) {
						replayGainMode
					} else if (isAlbumQueue) {
						ReplayGainMode.Album
					} else {
						ReplayGainMode.Track
					}
					processor.applyGainMode(effectiveMode)
				} else {
					processor.setReplayGainMetadata(null)
				}
			} else {
				processor.resetGain()
			}
		}
	}

	fun applyGainMode(
		mode: ReplayGainMode
	) {
		onGainProcessors { it.applyGainMode(mode) }
	}

	fun setAmplifierValues(withReplayGain: Float, withoutReplayGain: Float) {
		onGainProcessors {
			it.rgAmpValue = withReplayGain
			it.ampValue = withoutReplayGain
		}
	}

	fun setPreventClipping(value: Boolean) {
		onGainProcessors { it.preventClipping = value }
	}

	private inline fun onGainProcessors(block: (ExoAudioGainProcessor) -> Unit) {
		stateHolder.gainProcessors.forEach(block)
	}
}

