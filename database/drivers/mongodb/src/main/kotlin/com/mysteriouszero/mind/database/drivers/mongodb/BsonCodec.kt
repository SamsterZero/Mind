package com.mysteriouszero.mind.database.drivers.mongodb

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64
import java.util.Date

internal data class BsonObjectId(val hex: String)
internal data class BsonDateTime(val millis: Long)
internal data class BsonTimestamp(val raw: Long)
internal data class BsonBinary(val subtype: Byte, val data: ByteArray)
internal data class BsonRegex(val pattern: String, val options: String)
internal data class BsonDecimal128(val low: Long, val high: Long)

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
    private const val TYPE_REGEX: Byte = 0x0B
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
            is BsonBinary -> {
                out.write(TYPE_BINARY.toInt())
                out.write(keyBytes)
                out.write(0)
                out.write(int32Le(value.data.size))
                out.write(value.subtype.toInt() and 0xFF)
                out.write(value.data)
            }
            is Date -> {
                out.write(TYPE_DATETIME.toInt())
                out.write(keyBytes)
                out.write(0)
                out.write(int64Le(value.time))
            }
            is BsonDateTime -> {
                out.write(TYPE_DATETIME.toInt())
                out.write(keyBytes)
                out.write(0)
                out.write(int64Le(value.millis))
            }
            is BsonTimestamp -> {
                out.write(TYPE_TIMESTAMP.toInt())
                out.write(keyBytes)
                out.write(0)
                out.write(int64Le(value.raw))
            }
            is BsonDecimal128 -> {
                out.write(TYPE_DECIMAL128.toInt())
                out.write(keyBytes)
                out.write(0)
                out.write(int64Le(value.low))
                out.write(int64Le(value.high))
            }
            is BsonRegex -> {
                out.write(TYPE_REGEX.toInt())
                out.write(keyBytes)
                out.write(0)
                out.write(value.pattern.toByteArray(Charsets.UTF_8))
                out.write(0)
                out.write(value.options.toByteArray(Charsets.UTF_8))
                out.write(0)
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
            val subtype = bb.get()
            val buf = ByteArray(len)
            bb.get(buf)
            if (subtype == 0.toByte()) buf else BsonBinary(subtype, buf)
        }
        TYPE_OBJECT_ID -> {
            val buf = ByteArray(12)
            bb.get(buf)
            BsonObjectId(buf.joinToString("") { "%02x".format(it) })
        }
        TYPE_BOOLEAN -> bb.get().toInt() != 0
        TYPE_DATETIME -> BsonDateTime(bb.long)
        TYPE_NULL -> null
        TYPE_REGEX -> BsonRegex(readCString(bb), readCString(bb))
        TYPE_INT32 -> bb.int
        TYPE_TIMESTAMP -> BsonTimestamp(bb.long)
        TYPE_INT64 -> bb.long
        TYPE_DECIMAL128 -> {
            val low = bb.long
            val high = bb.long
            BsonDecimal128(low, high)
        }
        else -> throw IllegalStateException("Unsupported BSON element type: 0x${type.toInt().and(0xFF).toString(16)}")
    }

    fun toExtendedJsonValue(value: Any?): Any? = when (value) {
        is BsonObjectId -> linkedMapOf("\$oid" to value.hex)
        is BsonDateTime -> linkedMapOf("\$date" to linkedMapOf("\$numberLong" to value.millis.toString()))
        is BsonTimestamp -> {
            val inc = value.raw.toInt().toLong() and 0xFFFF_FFFFL
            val sec = (value.raw ushr 32) and 0xFFFF_FFFFL
            linkedMapOf("\$timestamp" to linkedMapOf("t" to sec, "i" to inc))
        }
        is BsonBinary -> linkedMapOf(
            "\$binary" to linkedMapOf(
                "base64" to Base64.getEncoder().encodeToString(value.data),
                "subType" to "%02x".format(value.subtype.toInt() and 0xFF),
            ),
        )
        is ByteArray -> linkedMapOf(
            "\$binary" to linkedMapOf(
                "base64" to Base64.getEncoder().encodeToString(value),
                "subType" to "00",
            ),
        )
        is BsonRegex -> linkedMapOf(
            "\$regularExpression" to linkedMapOf(
                "pattern" to value.pattern,
                "options" to value.options,
            ),
        )
        is BsonDecimal128 -> linkedMapOf(
            "\$mindDecimal128" to "%016x%016x".format(value.high, value.low),
        )
        is Map<*, *> -> LinkedHashMap<String, Any?>(value.size).apply {
            for ((k, v) in value) put(k.toString(), toExtendedJsonValue(v))
        }
        is List<*> -> value.map(::toExtendedJsonValue)
        else -> value
    }

    fun fromExtendedJsonValue(value: Any?): Any? = when (value) {
        is Map<*, *> -> {
            when {
                value.size == 1 && value["\$oid"] is String ->
                    BsonObjectId(value["\$oid"] as String)
                value.size == 1 && value["\$date"] != null -> {
                    val d = value["\$date"]
                    val millis = when (d) {
                        is Number -> d.toLong()
                        is Map<*, *> -> (d["\$numberLong"]?.toString())?.toLongOrNull()
                        is String -> d.toLongOrNull()
                        else -> null
                    }
                    if (millis != null) BsonDateTime(millis) else value
                }
                value.size == 1 && value["\$timestamp"] is Map<*, *> -> {
                    val ts = value["\$timestamp"] as Map<*, *>
                    val t = (ts["t"] as? Number)?.toLong() ?: 0L
                    val i = (ts["i"] as? Number)?.toLong() ?: 0L
                    BsonTimestamp((t shl 32) or (i and 0xFFFF_FFFFL))
                }
                value.size == 1 && value["\$binary"] is Map<*, *> -> {
                    val b = value["\$binary"] as Map<*, *>
                    val b64 = b["base64"]?.toString().orEmpty()
                    val sub = b["subType"]?.toString()?.toIntOrNull(16)?.toByte() ?: 0
                    val bytes = Base64.getDecoder().decode(b64)
                    if (sub == 0.toByte()) bytes else BsonBinary(sub, bytes)
                }
                value.size == 1 && value["\$regularExpression"] is Map<*, *> -> {
                    val rx = value["\$regularExpression"] as Map<*, *>
                    BsonRegex(rx["pattern"]?.toString().orEmpty(), rx["options"]?.toString().orEmpty())
                }
                value.size == 1 && value["\$mindDecimal128"] is String -> {
                    val hex = (value["\$mindDecimal128"] as String).padStart(32, '0')
                    val high = java.lang.Long.parseUnsignedLong(hex.substring(0, 16), 16)
                    val low = java.lang.Long.parseUnsignedLong(hex.substring(16, 32), 16)
                    BsonDecimal128(low, high)
                }
                else -> LinkedHashMap<String, Any?>(value.size).apply {
                    for ((k, v) in value) put(k.toString(), fromExtendedJsonValue(v))
                }
            }
        }
        is List<*> -> value.map(::fromExtendedJsonValue)
        else -> value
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
