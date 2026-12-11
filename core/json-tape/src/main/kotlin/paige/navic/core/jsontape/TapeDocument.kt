/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.core.jsontape

import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.StructureKind

internal const val T_NULL = 0
internal const val T_FALSE = 1
internal const val T_TRUE = 2
internal const val T_INT = 3
internal const val T_LONG = 4
internal const val T_DOUBLE = 5
internal const val T_STRING = 6
internal const val T_ARRAY = 7
internal const val T_OBJECT = 8

/**
 * a parsed document, flattened by the native parser into two arrays
 *
 * tape layout, all words int32:
 * - null/false/true: `[type]`
 * - int: `[type, value]`
 * - long/double: `[type, highBits, lowBits]`
 * - string: `[type, poolOffset, length]`
 * - array: `[type, count, value...]`
 * - object: `[type, count, (poolOffset, length, value)...]`
 *
 * no jni happens after construction, so walking this costs nothing extra per field
 */
internal class TapeDocument(
	private val tape: IntArray,
	private val pool: ByteArray
) {
	val root: Int = 0

	fun countAt(index: Int): Int = tape[index + 1]

	fun keyAt(fieldIndex: Int): String = poolString(tape[fieldIndex], tape[fieldIndex + 1])

	fun skip(index: Int): Int = when (tape[index]) {
		T_INT -> index + 2
		T_LONG, T_DOUBLE, T_STRING -> index + 3
		T_ARRAY -> {
			var cursor = index + 2
			var remaining = tape[index + 1]
			while (remaining-- > 0) cursor = skip(cursor)
			cursor
		}

		T_OBJECT -> {
			var cursor = index + 2
			var remaining = tape[index + 1]
			while (remaining-- > 0) cursor = skip(cursor + 2)
			cursor
		}

		else -> index + 1
	}

	/** index of the value of [name], or -1 when absent */
	fun objectField(index: Int, name: String): Int {
		if (tape[index] != T_OBJECT) return -1
		var field = index + 2
		var remaining = tape[index + 1]
		while (remaining-- > 0) {
			val value = field + 2
			if (keyAt(field) == name) return value
			field = skip(value)
		}
		return -1
	}

	/** walks a dot separated path from the root */
	fun resolve(path: String): Int {
		var node = root
		for (key in path.split('.')) {
			node = objectField(node, key)
			if (node < 0) throw MissingPathException(path)
		}
		return node
	}

	/**
	 * subsonic wraps every list response in a single-key object ({"album":[...]}); formats that
	 * cannot peek the value kind would need a tree to unwrap it, so do it here instead
	 */
	fun unwrapArray(index: Int): Int {
		if (tape[index] == T_OBJECT && tape[index + 1] == 1) {
			val value = index + 4
			if (tape[value] == T_ARRAY) return value
		}
		return index
	}

	fun structureNode(index: Int, descriptor: SerialDescriptor): Int = when (descriptor.kind) {
		StructureKind.LIST -> unwrapArray(index)
		StructureKind.MAP -> throw TapeDecodingException("maps are not supported")
		else -> index
	}

	fun intAt(index: Int): Int = when (tape[index]) {
		T_INT -> tape[index + 1]
		T_LONG -> longAt(index).toInt()
		T_DOUBLE -> doubleAt(index).toInt()
		else -> throw TapeDecodingException("expected int, got ${typeName(index)}")
	}

	fun longAt(index: Int): Long = when (tape[index]) {
		T_INT -> tape[index + 1].toLong()
		T_LONG -> (tape[index + 1].toLong() shl 32) or (tape[index + 2].toLong() and 0xFFFFFFFFL)
		T_DOUBLE -> doubleAt(index).toLong()
		else -> throw TapeDecodingException("expected long, got ${typeName(index)}")
	}

	fun doubleAt(index: Int): Double = when (tape[index]) {
		T_INT -> tape[index + 1].toDouble()
		T_LONG -> longAt(index).toDouble()
		T_DOUBLE -> Double.fromBits((tape[index + 1].toLong() shl 32) or (tape[index + 2].toLong() and 0xFFFFFFFFL))
		else -> throw TapeDecodingException("expected double, got ${typeName(index)}")
	}

	fun booleanAt(index: Int): Boolean = when (tape[index]) {
		T_TRUE -> true
		T_FALSE -> false
		else -> throw TapeDecodingException("expected boolean, got ${typeName(index)}")
	}

	fun stringAt(index: Int): String = when (tape[index]) {
		T_STRING -> poolString(tape[index + 1], tape[index + 2])
		// some servers send [{"name":"Hip-Hop"}] where the spec says ["Hip-Hop"]
		T_OBJECT -> {
			val name = objectField(index, "name")
			if (name < 0) throw TapeDecodingException("expected string, got object")
			stringAt(name)
		}

		else -> throw TapeDecodingException("expected string, got ${typeName(index)}")
	}

	fun isNullAt(index: Int): Boolean = tape[index] == T_NULL

	private fun poolString(offset: Int, length: Int): String =
		String(pool, offset, length, Charsets.UTF_8)

	private fun typeName(index: Int): String = when (tape[index]) {
		T_NULL -> "null"
		T_FALSE, T_TRUE -> "boolean"
		T_INT, T_LONG -> "integer"
		T_DOUBLE -> "double"
		T_STRING -> "string"
		T_ARRAY -> "array"
		T_OBJECT -> "object"
		else -> "unknown(${tape[index]})"
	}
}
