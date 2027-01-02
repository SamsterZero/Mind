package com.mysteriouszero.mind.database.drivers.mongodb

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Date

internal data class BsonObjectId(val hex: String)

/**
 * Pure-Kotlin BSON encoder/decoder for MongoDB `OP_MSG` documents.
 */
internal object BsonCodec {

    private const val TYPE_DOUBLE: Byte = 0x01
    private const val TYPE_STRING: Byte = 0x02
    private const val TYPE_DOCUMENT: Byte = 0x03
    private const val TYPE_ARRAY: Byte = 0x04
    private const val TYPE_BINARY: Byte = 0x05
    private const val TYPE_OBJECT_ID: Byte = 0x07
    private const val TYPE_BOOLEAN: Byte = 0x08
    private const val TYPE_DATETIME: Byte = 0x09
    private const val TYPE_NULL: Byte = 0x0A
    private const val TYPE_INT32: Byte = 0x10
    private const val TYPE_TIMESTAMP: Byte = 0x11
    private const val TYPE_INT64: Byte = 0x12
    private const val TYPE_DECIMAL128: Byte = 0x13

    fun encodeDocument(doc: Map<String, Any?>): ByteArray {
        val body = ByteArrayOutputStream()
        for ((key, value) in doc) {
            encodeElement(body, key, value)
        }
        body.write(0x00) // EOD
        val bodyBytes = body.toByteArray()
        val totalLen = 4 + bodyBytes.size
        return ByteBuffer.allocate(totalLen)
            .order(ByteOrder.LITTLE_ENDIAN)
            .putInt(totalLen)
            .put(bodyBytes)
            .array()
    }

    fun decodeDocument(bytes: ByteArray, offset: Int = 0): LinkedHashMap<String, Any?> {
        val bb = ByteBuffer.wrap(bytes, offset, bytes.size - offset).order(ByteOrder.LITTLE_ENDIAN)
        return readDocument(bb)
    }

    fun readDocument(bb: ByteBuffer): LinkedHashMap<String, Any?> {
        val startPos = bb.position()
        val docLen = bb.int
        val endPos = startPos + docLen
        val result = LinkedHashMap<String, Any?>()
        while (bb.position() < endPos - 1) {
            val type = bb.get()
            if (type == 0.toByte()) break
            val key = readCString(bb)
            result[key] = readValue(bb, type)
        }
        bb.position(endPos)
        return result
    }

    private fun encodeElement(out: ByteArrayOutputStream, key: String, value: Any?) {
        val keyBytes = key.toByteArray(Charsets.UTF_8)
        when (value) {
            null -> {
                out.write(TYPE_NULL.toInt())
                out.write(keyBytes)
                out.write(0)
            }
            is Boolean -> {
                out.write(TYPE_BOOLEAN.toInt())
                out.write(keyBytes)
                out.write(0)
                out.write(if (value) 1 else 0)
            }
            is Int -> {
                out.write(TYPE_INT32.toInt())
                out.write(keyBytes)
                out.write(0)
                out.write(int32Le(value))
            }
            is Long -> {
                out.write(TYPE_INT64.toInt())
                out.write(keyBytes)
                out.write(0)
                out.write(int64Le(value))
            }
            is Double -> {
                out.write(TYPE_DOUBLE.toInt())
                out.write(keyBytes)
                out.write(0)
                out.write(doubleLe(value))
            }
            is Float -> {
                out.write(TYPE_DOUBLE.toInt())
                out.write(keyBytes)
                out.write(0)
                out.write(doubleLe(value.toDouble()))
            }
            is String -> {
                out.write(TYPE_STRING.toInt())
                out.write(keyBytes)
                out.write(0)
                val strBytes = value.toByteArray(Charsets.UTF_8)
                out.write(int32Le(strBytes.size + 1))
                out.write(strBytes)
                out.write(0)
            }
            is ByteArray -> {
                out.write(TYPE_BINARY.toInt())
                out.write(keyBytes)
                out.write(0)
                out.write(int32Le(value.size))
                out.write(0x00) // generic binary subtype
                out.write(value)
            }
            is Date -> {
                out.write(TYPE_DATETIME.toInt())
                out.write(keyBytes)
                out.write(0)
                out.write(int64Le(value.time))
            }
            is BsonObjectId -> {
                out.write(TYPE_OBJECT_ID.toInt())
                out.write(keyBytes)
                out.write(0)
                val raw = ByteArray(12) { i ->
                    value.hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
                }
                out.write(raw)
            }
            is Map<*, *> -> {
                out.write(TYPE_DOCUMENT.toInt())
                out.write(keyBytes)
                out.write(0)
                val nested = LinkedHashMap<String, Any?>(value.size)
                for ((nk, nv) in value) nested[nk.toString()] = nv
                out.write(encodeDocument(nested))
            }
            is List<*> -> {
                out.write(TYPE_ARRAY.toInt())
                out.write(keyBytes)
                out.write(0)
                val arrDoc = LinkedHashMap<String, Any?>(value.size)
                value.forEachIndexed { idx, item -> arrDoc[idx.toString()] = item }
                out.write(encodeDocument(arrDoc))
            }
            else -> {
                val strBytes = value.toString().toByteArray(Charsets.UTF_8)
                out.write(TYPE_STRING.toInt())
                out.write(keyBytes)
                out.write(0)
                out.write(int32Le(strBytes.size + 1))
                out.write(strBytes)
                out.write(0)
            }
        }
    }

    private fun readValue(bb: ByteBuffer, type: Byte): Any? = when (type) {
        TYPE_DOUBLE -> bb.double
        TYPE_STRING -> {
            val len = bb.int
            val buf = ByteArray((len - 1).coerceAtLeast(0))
            bb.get(buf)
            if (len > 0) bb.get() // trailing null
            buf.toString(Charsets.UTF_8)
        }
        TYPE_DOCUMENT -> readDocument(bb)
        TYPE_ARRAY -> readDocument(bb).values.toList()
        TYPE_BINARY -> {
            val len = bb.int
            bb.get() // subtype
            val buf = ByteArray(len)
            bb.get(buf)
            buf
        }
        TYPE_OBJECT_ID -> {
            val buf = ByteArray(12)
            bb.get(buf)
            buf.joinToString("") { "%02x".format(it) }
        }
        TYPE_BOOLEAN -> bb.get().toInt() != 0
        TYPE_DATETIME -> bb.long
        TYPE_NULL -> null
        TYPE_INT32 -> bb.int
        TYPE_TIMESTAMP, TYPE_INT64 -> bb.long
        TYPE_DECIMAL128 -> {
            val buf = ByteArray(16)
            bb.get(buf)
            "<Decimal128>"
        }
        else -> throw IllegalStateException("Unsupported BSON element type: 0x${type.toInt().and(0xFF).toString(16)}")
    }

    private fun readCString(bb: ByteBuffer): String {
        val out = ByteArrayOutputStream()
        while (bb.hasRemaining()) {
            val b = bb.get()
            if (b == 0.toByte()) break
            out.write(b.toInt())
        }
        return out.toByteArray().toString(Charsets.UTF_8)
    }

    private fun int32Le(v: Int): ByteArray =
        ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(v).array()

    private fun int64Le(v: Long): ByteArray =
        ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(v).array()

    private fun doubleLe(v: Double): ByteArray =
        ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putDouble(v).array()
}
