/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.core.jsontape

import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.SerializationStrategy
import kotlinx.serialization.StringFormat
import kotlinx.serialization.modules.EmptySerializersModule
import kotlinx.serialization.modules.SerializersModule

/**
 * a [kotlinx.serialization.StringFormat] backed by simdjson
 *
 * the body is parsed natively into a flat tape and everything after that is plain kotlin, so a
 * model with n fields costs one jni call instead of n
 */
class TapeJson private constructor(private val tape: SimdjsonTape) : StringFormat {
	companion object {
		/**
		 * null when the native library is unavailable for this abi (armeabi-v7a, x86)
		 */
		fun open(): TapeJson? = SimdjsonTape.load()?.let(::TapeJson)
	}

	override val serializersModule: SerializersModule = EmptySerializersModule()

	override fun <T> decodeFromString(deserializer: DeserializationStrategy<T>, string: String): T =
		decodeFromBytes(deserializer, string.encodeToByteArray())

	override fun <T> encodeToString(serializer: SerializationStrategy<T>, value: T): String =
		throw UnsupportedOperationException("json-tape is decode only")

	fun <T> decodeFromBytes(deserializer: DeserializationStrategy<T>, bytes: ByteArray): T =
		TapeValueDecoder(document(bytes), 0).decodeSerializableValue(deserializer)

	/** decodes the value at a dot separated [path], e.g. "subsonic-response.album" */
	fun <T> decodeAtPath(
		deserializer: DeserializationStrategy<T>,
		bytes: ByteArray,
		path: String
	): T {
		val document = document(bytes)
		return TapeValueDecoder(document, document.resolve(path)).decodeSerializableValue(
			deserializer
		)
	}

	private fun document(bytes: ByteArray): TapeDocument {
		val result = tape.nativeParse(bytes)
		val error = result[2] as String?
		if (error != null) throw TapeDecodingException(error)
		return TapeDocument(result[0] as IntArray, result[1] as ByteArray)
	}
}
