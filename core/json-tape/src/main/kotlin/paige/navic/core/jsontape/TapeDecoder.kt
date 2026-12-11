/*
 * Navic - https://codeberg.org/paige/Navic
 * Copyright (c) 2026 paige & contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */

package paige.navic.core.jsontape

import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.StructureKind
import kotlinx.serialization.encoding.AbstractDecoder
import kotlinx.serialization.encoding.CompositeDecoder
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.modules.EmptySerializersModule
import kotlinx.serialization.modules.SerializersModule

@OptIn(ExperimentalSerializationApi::class)
internal abstract class TapeDecoderBase(protected val doc: TapeDocument) : AbstractDecoder() {
	override val serializersModule: SerializersModule = EmptySerializersModule()

	protected abstract val node: Int

	override fun decodeString(): String = doc.stringAt(node)

	override fun decodeInt(): Int = doc.intAt(node)

	override fun decodeLong(): Long = doc.longAt(node)

	override fun decodeFloat(): Float = doc.doubleAt(node).toFloat()

	override fun decodeDouble(): Double = doc.doubleAt(node)

	override fun decodeBoolean(): Boolean = doc.booleanAt(node)

	override fun decodeNotNullMark(): Boolean = !doc.isNullAt(node)

	override fun decodeNull(): Nothing? = null

	override fun decodeEnum(enumDescriptor: SerialDescriptor): Int {
		val name = decodeString()
		val index = enumDescriptor.getElementIndex(name)
		if (index == CompositeDecoder.UNKNOWN_NAME) {
			throw TapeDecodingException("unknown value '$name' for enum ${enumDescriptor.serialName}")
		}
		return index
	}

	override fun beginStructure(descriptor: SerialDescriptor): CompositeDecoder =
		TapeCompositeDecoder(doc, doc.structureNode(node, descriptor), descriptor)

	override fun decodeElementIndex(descriptor: SerialDescriptor): Int =
		throw TapeDecodingException("${descriptor.serialName} was not opened as a structure")
}

internal class TapeValueDecoder(
	doc: TapeDocument,
	override val node: Int
) : TapeDecoderBase(doc)

internal class TapeCompositeDecoder(
	doc: TapeDocument,
	private val structure: Int,
	descriptor: SerialDescriptor
) : TapeDecoderBase(doc) {
	private val isList = descriptor.kind == StructureKind.LIST
	private val names = if (isList) null else descriptor.elementNames()
	private var cursor = structure + 2
	private var remaining = doc.countAt(structure)
	private var position = 0
	private var current = -1

	override val node: Int get() = current

	@ExperimentalSerializationApi
	override fun decodeSequentially(): Boolean = false

	override fun decodeElementIndex(descriptor: SerialDescriptor): Int {
		if (isList) {
			if (remaining <= 0) return CompositeDecoder.DECODE_DONE
			remaining--
			current = cursor
			cursor = doc.skip(current)
			return position++
		}
		val names = names ?: return CompositeDecoder.DECODE_DONE
		while (remaining > 0) {
			remaining--
			val value = cursor + 2
			val key = doc.keyAt(cursor)
			cursor = doc.skip(value)
			val index = names[key] ?: CompositeDecoder.UNKNOWN_NAME
			if (index != CompositeDecoder.UNKNOWN_NAME) {
				current = value
				return index
			}
		}
		return CompositeDecoder.DECODE_DONE
	}

	override fun decodeCollectionSize(descriptor: SerialDescriptor): Int =
		if (isList) doc.countAt(structure) else -1

	override fun endStructure(descriptor: SerialDescriptor) = Unit

	override fun <T> decodeSerializableElement(
		descriptor: SerialDescriptor,
		index: Int,
		deserializer: DeserializationStrategy<T>,
		previousValue: T?
	): T = deserializer.deserialize(TapeValueDecoder(doc, current))

	override fun decodeInlineElement(descriptor: SerialDescriptor, index: Int): Decoder =
		TapeValueDecoder(doc, current)
}

private val nameCache = HashMap<SerialDescriptor, Map<String, Int>>()

private fun SerialDescriptor.elementNames(): Map<String, Int> = synchronized(nameCache) {
	nameCache.getOrPut(this) {
		buildMap(elementsCount) {
			for (index in 0 until elementsCount) put(getElementName(index), index)
		}
	}
}
