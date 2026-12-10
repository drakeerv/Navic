/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.domain.model.queue

fun isValidShuffleOrder(order: List<Int>, size: Int): Boolean {
	if (size <= 0 || order.size != size) return false
	val seen = BooleanArray(size)
	for (index in order) {
		if (index !in 0 until size || seen[index]) return false
		seen[index] = true
	}
	return true
}

fun List<Int>.isValidOrder(size: Int): Boolean = isValidShuffleOrder(this, size)

fun createShuffleOrder(size: Int, startIndex: Int): List<Int> {
	if (size <= 0) return emptyList()

	val shuffled = IntArray(size) { it }
	for (i in 0 until size) {
		val swapIndex = (0..i).random()
		shuffled[i] = shuffled[swapIndex].also { shuffled[swapIndex] = shuffled[i] }
	}
	if (startIndex in 0 until size) {
		val startIndexInShuffled = shuffled.indexOf(startIndex)
		shuffled[0] = shuffled[startIndexInShuffled].also {
			shuffled[startIndexInShuffled] = shuffled[0]
		}
	}
	return shuffled.toList()
}

fun moveInShuffleOrder(order: List<Int>, from: Int, to: Int): List<Int> {
	if (from == to || from !in order.indices || to !in order.indices) return order
	return order.toMutableList().apply { add(to, removeAt(from)) }
}
