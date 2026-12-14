/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 *
 * ALAC (Apple Lossless Audio Codec) - https://github.com/macosforge/alac
 * Copyright (c) 2011 Apple Inc., licensed under the Apache-2.0 license
 */

package paige.navic.domain.airplay

internal class AirPlayAlacEncoder {
	private val samples = Array(CHANNELS) { IntArray(MAX_FRAMES) }
	private val mixed = Array(CHANNELS) { IntArray(MAX_FRAMES) }
	private val residual = Array(CHANNELS) { IntArray(MAX_FRAMES) }
	private val coefficients = Array(CHANNELS) { Array(BANKS) { initialCoefficients() } }
	private val scratch = AlacBitWriter(ByteArray(AirPlayAlac.size(MAX_FRAMES)))
	private var lastMixRes = 0

	fun reset() {
		for (channel in 0 until CHANNELS) {
			for (bank in 0 until BANKS) initialCoefficients().copyInto(coefficients[channel][bank])
		}
		lastMixRes = 0
	}

	// returns null when the frame does not beat a verbatim one
	fun frame(pcm: ByteArray, offset: Int, frames: Int): ByteArray? {
		if (frames > MAX_FRAMES || frames / DILATE_MIX <= MAX_ORDER) return null
		load(pcm, offset, frames)
		lastMixRes = searchMixRes(frames)
		mix(frames, lastMixRes)
		val orderLeft = searchOrder(0, frames)
		val orderRight = searchOrder(1, frames)

		val bound = AirPlayAlac.size(frames)
		val out = AlacBitWriter(ByteArray(bound))
		writeElementHeader(out, lastMixRes, orderLeft, orderRight)
		pcBlock(mixed[0], residual[0], frames, coefficients[0][orderLeft - 1], orderLeft)
		entropy(out, residual[0], frames)
		pcBlock(mixed[1], residual[1], frames, coefficients[1][orderRight - 1], orderRight)
		entropy(out, residual[1], frames)
		out.write(END, 3)
		val frame = out.finish() ?: return null
		return frame.takeIf { it.size < bound }
	}

	private fun load(pcm: ByteArray, offset: Int, frames: Int) {
		val left = samples[0]
		val right = samples[1]
		for (index in 0 until frames) {
			val at = offset + index * 4
			left[index] =
				signExtend(((pcm[at + 1].toInt() and 0xff) shl 8) or (pcm[at].toInt() and 0xff), 16)
			right[index] = signExtend(
				((pcm[at + 3].toInt() and 0xff) shl 8) or (pcm[at + 2].toInt() and 0xff),
				16
			)
		}
	}

	private fun searchMixRes(frames: Int): Int {
		val short = frames / DILATE_MIX
		var best = 0
		var bestBits = Int.MAX_VALUE
		for (res in 0..MAX_MIX_RES) {
			mix(short, res)
			scratch.rewind()
			pcBlock(mixed[0], residual[0], short, coefficients[0][DEFAULT_ORDER - 1], DEFAULT_ORDER)
			val bitsLeft = entropy(scratch, residual[0], short)
			pcBlock(mixed[1], residual[1], short, coefficients[1][DEFAULT_ORDER - 1], DEFAULT_ORDER)
			val bitsRight = entropy(scratch, residual[1], short)
			if (bitsLeft + bitsRight < bestBits) {
				bestBits = bitsLeft + bitsRight
				best = res
			}
		}
		return best
	}

	private fun searchOrder(channel: Int, frames: Int): Int {
		val window = frames / DILATE_MIX
		var best = MIN_ORDER
		var bestBits = Int.MAX_VALUE
		var order = MIN_ORDER
		while (order <= MAX_ORDER) {
			repeat(CONVERGE_PASSES) {
				pcBlock(
					mixed[channel],
					residual[channel],
					window,
					coefficients[channel][order - 1],
					order
				)
			}
			scratch.rewind()
			val bits = entropy(scratch, residual[channel], window)
			val cost = bits * DILATE_MIX + 16 * order
			if (cost < bestBits) {
				bestBits = cost
				best = order
			}
			order += ORDER_STEP
		}
		return best
	}

	private fun mix(count: Int, mixRes: Int) {
		val left = samples[0]
		val right = samples[1]
		val u = mixed[0]
		val v = mixed[1]
		if (mixRes == 0) {
			left.copyInto(u, 0, 0, count)
			right.copyInto(v, 0, 0, count)
			return
		}
		val modulus = 1 shl MIX_BITS
		val other = modulus - mixRes
		for (index in 0 until count) {
			u[index] = (mixRes * left[index] + other * right[index]) shr MIX_BITS
			v[index] = left[index] - right[index]
		}
	}

	private fun writeElementHeader(
		out: AlacBitWriter,
		mixRes: Int,
		orderLeft: Int,
		orderRight: Int
	) {
		out.write(CHANNEL_PAIR, 3)
		out.write(0, 4)
		out.write(0, 12)
		out.write(0, 1)
		out.write(0, 2)
		out.write(0, 1)
		out.write(MIX_BITS, 8)
		out.write(mixRes, 8)
		val orders = intArrayOf(orderLeft, orderRight)
		for (channel in 0 until CHANNELS) {
			val order = orders[channel]
			out.write(PREDICTION_TYPE, 4)
			out.write(DENSHIFT, 4)
			out.write(RICE_MODIFIER, 3)
			out.write(order, 5)
			val coefs = coefficients[channel][order - 1]
			for (index in 0 until order) out.write(coefs[index], 16)
		}
	}

	// dp_enc.c pc_block
	private fun pcBlock(
		input: IntArray,
		output: IntArray,
		num: Int,
		coefs: IntArray,
		order: Int
	) {
		val chanShift = 32 - CHANNEL_BITS
		val denHalf = 1 shl (DENSHIFT - 1)
		output[0] = input[0]
		for (index in 1..order) {
			val delta = input[index] - input[index - 1]
			output[index] = (delta shl chanShift) shr chanShift
		}
		val limit = order + 1
		for (index in limit until num) {
			val top = input[index - limit]
			var sum = 0
			for (tap in 0 until order) sum -= coefs[tap] * (top - input[index - 1 - tap])
			var delta = input[index] - top - ((sum + denHalf) shr DENSHIFT)
			delta = (delta shl chanShift) shr chanShift
			output[index] = delta
			var remaining = delta
			val sign = if (delta > 0) 1 else if (delta < 0) -1 else 0
			if (sign == 0) continue
			var tap = order - 1
			while (tap >= 0) {
				val difference = top - input[index - 1 - tap]
				val differenceSign =
					(if (difference > 0) 1 else if (difference < 0) -1 else 0) * sign
				coefs[tap] -= differenceSign
				remaining -= (order - tap) * ((differenceSign * difference) shr DENSHIFT)
				if (remaining * sign <= 0) break
				tap--
			}
		}
	}

	// ag_enc.c dyn_comp
	private fun entropy(out: AlacBitWriter, samples: IntArray, count: Int): Int {
		val start = out.bitPosition()
		var history = RICE_INITIAL_HISTORY
		var signModifier = 0
		var index = 0
		while (index < count) {
			val k = log2((history shr 9) + 3)
			val value = samples[index]
			val zigzag = if (value >= 0) value shl 1 else (-value shl 1) - 1
			index++
			scalar(out, zigzag - signModifier, k, CHANNEL_BITS)
			history += zigzag * RICE_HISTORY_MULTIPLIER -
				((history * RICE_HISTORY_MULTIPLIER) shr 9)
			signModifier = 0
			if (zigzag > 0xFFFF) history = 0xFFFF
			if (history < 128 && index < count) {
				var run = 0
				val runK = 7 - log2(history) + ((history + 16) shr 6)
				while (index < count && samples[index] == 0) {
					index++
					run++
				}
				scalar(out, run, runK, 16)
				signModifier = if (run <= 0xFFFF) 1 else 0
				history = 0
			}
		}
		return out.bitPosition() - start
	}

	private fun scalar(out: AlacBitWriter, value: Int, kIn: Int, bits: Int) {
		val k = minOf(kIn, RICE_LIMIT)
		val divisor = (1 shl k) - 1
		val quotient = value / divisor
		val remainder = value % divisor
		if (quotient > 8) {
			out.write(ESCAPE, 9)
			out.write(value, bits)
			return
		}
		if (quotient > 0) out.write((1 shl quotient) - 1, quotient)
		out.write(0, 1)
		if (k == 1) return
		if (remainder > 0) out.write(remainder + 1, k) else out.write(0, k - 1)
	}

	private fun signExtend(value: Int, bits: Int): Int =
		(value shl (32 - bits)) shr (32 - bits)

	private fun log2(value: Int): Int =
		if (value <= 0) 0 else 31 - Integer.numberOfLeadingZeros(value)

	private companion object {
		const val CHANNELS = 2
		const val MAX_FRAMES = 4096
		const val BANKS = 8
		const val CHANNEL_PAIR = 1
		const val END = 7
		const val CHANNEL_BITS = 16 + CHANNELS - 1
		const val MIN_ORDER = 4
		const val MAX_ORDER = 8
		const val DEFAULT_ORDER = 8
		const val ORDER_STEP = 4
		const val CONVERGE_PASSES = 8
		const val DILATE_MIX = 8
		const val MAX_MIX_RES = 4
		const val MIX_BITS = 2
		const val DENSHIFT = 9
		const val PREDICTION_TYPE = 0
		const val RICE_HISTORY_MULTIPLIER = 40
		const val RICE_INITIAL_HISTORY = 10
		const val RICE_LIMIT = 14
		const val RICE_MODIFIER = 4
		const val ESCAPE = 0x1FF
		const val AINIT = 38
		const val BINIT = -29
		const val CINIT = -2

		// init_coefs from dp_enc.c
		fun initialCoefficients(): IntArray {
			val coefs = IntArray(BANKS)
			val denominator = 1 shl DENSHIFT
			coefs[0] = (AINIT * denominator) shr 4
			coefs[1] = (BINIT * denominator) shr 4
			coefs[2] = (CINIT * denominator) shr 4
			return coefs
		}
	}
}

internal class AlacBitWriter(private val bytes: ByteArray) {
	private var index = 0
	private var pending = 0L
	private var pendingBits = 0
	private var overflow = false

	fun bitPosition(): Int = index * 8 + pendingBits

	fun write(value: Int, bits: Int) {
		pending = (pending shl bits) or (value.toLong() and ((1L shl bits) - 1))
		pendingBits += bits
		while (pendingBits >= 8) {
			if (index >= bytes.size) {
				overflow = true
				return
			}
			pendingBits -= 8
			bytes[index++] = (pending ushr pendingBits).toByte()
		}
	}

	fun finish(): ByteArray? {
		if (pendingBits > 0) {
			if (index >= bytes.size) return null
			bytes[index++] = (pending shl (8 - pendingBits)).toByte()
		}
		if (overflow) return null
		return bytes.copyOf(index)
	}

	fun rewind() {
		index = 0
		pending = 0L
		pendingBits = 0
		overflow = false
	}
}
