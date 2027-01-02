package com.mysteriouszero.mind.database.runtime

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.Closeable
import java.io.EOFException
import java.net.Socket

sealed interface RespValue {
    data class SimpleString(val value: String) : RespValue
    data class BulkString(val value: String?) : RespValue
    data class Integer(val value: Long) : RespValue
    data class DoubleValue(val value: Double) : RespValue
    data class BooleanValue(val value: Boolean) : RespValue
    data object Null : RespValue
    data class ArrayValue(val items: List<RespValue>?) : RespValue
    data class MapValue(val entries: Map<RespValue, RespValue>) : RespValue
}

class RespServerException(message: String) : RuntimeException(message)

/**
 * Lightweight pure-Kotlin RESP2/RESP3 wire-protocol client over [Socket].
 */
class RespClient(
    private val socket: Socket,
) : Closeable {

    private val input = BufferedInputStream(socket.getInputStream())
    private val output = BufferedOutputStream(socket.getOutputStream())

    @Synchronized
    fun execute(args: List<String>): RespValue {
        require(args.isNotEmpty()) { "RESP command requires at least one argument." }
        writeArray(args)
        output.flush()
        return readValue()
    }

    fun execute(vararg args: String): RespValue = execute(args.toList())

    private fun writeArray(args: List<String>) {
        val header = "*${args.size}\r\n".toByteArray(Charsets.UTF_8)
        output.write(header)
        for (arg in args) {
            val bytes = arg.toByteArray(Charsets.UTF_8)
            output.write("$${bytes.size}\r\n".toByteArray(Charsets.UTF_8))
            output.write(bytes)
            output.write(CRLF)
        }
    }

    private fun readValue(): RespValue {
        val prefix = input.read()
        if (prefix == -1) throw EOFException("Unexpected end of RESP stream.")
        return when (prefix.toChar()) {
            '+' -> RespValue.SimpleString(readLine())
            '-' -> throw RespServerException(readLine())
            ':' -> RespValue.Integer(readLine().toLong())
            '$' -> {
                val len = readLine().toInt()
                if (len < 0) RespValue.BulkString(null)
                else RespValue.BulkString(readExactBytes(len).toString(Charsets.UTF_8))
            }
            '*' -> {
                val count = readLine().toInt()
                if (count < 0) RespValue.ArrayValue(null)
                else RespValue.ArrayValue(List(count) { readValue() })
            }
            '_' -> {
                readLine()
                RespValue.Null
            }
            '#' -> {
                val flag = readLine()
                RespValue.BooleanValue(flag == "t")
            }
            ',' -> RespValue.DoubleValue(readLine().toDouble())
            '(' -> RespValue.SimpleString(readLine())
            '!' -> {
                val len = readLine().toInt()
                val msg = if (len < 0) "RESP error" else readExactBytes(len).toString(Charsets.UTF_8)
                throw RespServerException(msg)
            }
            '=' -> {
                val len = readLine().toInt()
                if (len < 0) RespValue.BulkString(null)
                else {
                    val raw = readExactBytes(len).toString(Charsets.UTF_8)
                    val idx = raw.indexOf(':')
                    RespValue.BulkString(if (idx >= 0) raw.substring(idx + 1) else raw)
                }
            }
            '~', '>' -> {
                val count = readLine().toInt()
                if (count < 0) RespValue.ArrayValue(null)
                else RespValue.ArrayValue(List(count) { readValue() })
            }
            '%' -> {
                val pairs = readLine().toInt()
                if (pairs < 0) RespValue.Null
                else {
                    val map = LinkedHashMap<RespValue, RespValue>(pairs)
                    repeat(pairs) {
                        val k = readValue()
                        val v = readValue()
                        map[k] = v
                    }
                    RespValue.MapValue(map)
                }
            }
            else -> throw IllegalStateException("Unsupported RESP type prefix '${prefix.toChar()}'.")
        }
    }

    private fun readLine(): String {
        val sb = StringBuilder()
        while (true) {
            val b = input.read()
            if (b == -1) throw EOFException("Unexpected end of RESP line.")
            if (b == '\r'.code) {
                val next = input.read()
                if (next == '\n'.code) break
                if (next == -1) throw EOFException("Unexpected end of RESP line after CR.")
                sb.append('\r').append(next.toChar())
            } else {
                sb.append(b.toChar())
            }
        }
        return sb.toString()
    }

    private fun readExactBytes(len: Int): ByteArray {
        val buf = ByteArray(len)
        var offset = 0
        while (offset < len) {
            val n = input.read(buf, offset, len - offset)
            if (n == -1) throw EOFException("Unexpected end of RESP bulk payload.")
            offset += n
        }
        val cr = input.read()
        val lf = input.read()
        if (cr != '\r'.code || lf != '\n'.code) {
            throw IllegalStateException("Malformed RESP bulk string terminator.")
        }
        return buf
    }

    override fun close() {
        runCatching { socket.close() }
    }

    companion object {
        private val CRLF = byteArrayOf('\r'.code.toByte(), '\n'.code.toByte())
    }
}
