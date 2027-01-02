package com.mysteriouszero.mind.database.runtime

import com.mysteriouszero.mind.database.api.CellValue
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.math.BigInteger
import java.net.InetAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.util.UUID

sealed interface CqlResult {
    data object Void : CqlResult
    data class SetKeyspace(val keyspace: String) : CqlResult
    data class SchemaChange(val summary: String) : CqlResult
    data class Rows(
        val columns: List<CqlColumnSpec>,
        val rows: List<List<CellValue>>,
        val pagingState: ByteArray? = null,
    ) : CqlResult
}

data class CqlColumnSpec(
    val name: String,
    val typeId: Int,
)

class CqlServerException(val code: Int, message: String) : RuntimeException(message)

/**
 * Lightweight pure-Kotlin CQL Binary Protocol v4 client over [Socket],
 * supporting `STARTUP`, PlainText SASL authentication, `QUERY`, and `ROWS`/`VOID`/`ERROR` responses.
 */
class CqlClient(
    private val socket: Socket,
) : Closeable {

    private val input = DataInputStream(BufferedInputStream(socket.getInputStream()))
    private val output = DataOutputStream(BufferedOutputStream(socket.getOutputStream()))
    private var nextStreamId: Int = 1

    @Synchronized
    fun connectAndAuthenticate(username: String, password: String) {
        val startupBody = encodeStringMap(mapOf("CQL_VERSION" to "3.0.0"))
        val resp = sendFrame(OP_STARTUP, startupBody)
        when (resp.opcode) {
            OP_READY -> Unit
            OP_AUTHENTICATE -> {
                val token = buildPlainSaslToken(username, password)
                val authBody = ByteArrayOutputStream().also { baos ->
                    DataOutputStream(baos).apply {
                        writeInt(token.size)
                        write(token)
                    }
                }.toByteArray()
                val authResp = sendFrame(OP_AUTH_RESPONSE, authBody)
                if (authResp.opcode == OP_ERROR) throw decodeError(authResp.body)
                if (authResp.opcode != OP_AUTH_SUCCESS && authResp.opcode != OP_READY) {
                    throw IllegalStateException("Unexpected CQL auth response opcode: 0x${authResp.opcode.toString(16)}")
                }
            }
            OP_ERROR -> throw decodeError(resp.body)
            else -> throw IllegalStateException("Unexpected CQL startup opcode: 0x${resp.opcode.toString(16)}")
        }
    }

    @Synchronized
    fun query(
        cql: String,
        consistency: Int = CONSISTENCY_ONE,
        pageSize: Int? = null,
        pagingState: ByteArray? = null,
    ): CqlResult {
        val baos = ByteArrayOutputStream()
        val dos = DataOutputStream(baos)
        val sqlBytes = cql.toByteArray(Charsets.UTF_8)
        dos.writeInt(sqlBytes.size)
        dos.write(sqlBytes)
        dos.writeShort(consistency)
        var flags = 0
        if (pageSize != null && pageSize > 0) flags = flags or QUERY_FLAG_PAGE_SIZE
        if (pagingState != null) flags = flags or QUERY_FLAG_PAGING_STATE
        dos.writeByte(flags)
        if (pageSize != null && pageSize > 0) dos.writeInt(pageSize)
        if (pagingState != null) {
            dos.writeInt(pagingState.size)
            dos.write(pagingState)
        }
        dos.flush()

        val resp = sendFrame(OP_QUERY, baos.toByteArray())
        return when (resp.opcode) {
            OP_ERROR -> throw decodeError(resp.body)
            OP_RESULT -> decodeResult(resp.body)
            else -> throw IllegalStateException("Unexpected CQL query response opcode: 0x${resp.opcode.toString(16)}")
        }
    }

    private data class Frame(val opcode: Int, val body: ByteArray)

    private fun sendFrame(opcode: Int, body: ByteArray): Frame {
        val stream = nextStreamId++
        if (nextStreamId > 32_000) nextStreamId = 1
        output.writeByte(VERSION_REQUEST)
        output.writeByte(0) // flags
        output.writeShort(stream)
        output.writeByte(opcode)
        output.writeInt(body.size)
        output.write(body)
        output.flush()

        val version = input.readUnsignedByte()
        if ((version and 0x80) == 0) {
            throw IllegalStateException("Expected CQL response frame, got version=0x${version.toString(16)}")
        }
        val respFlags = input.readUnsignedByte()
        /* val respStream = */ input.readShort()
        val respOpcode = input.readUnsignedByte()
        val length = input.readInt()
        if (length < 0 || length > 64 * 1024 * 1024) {
            throw IllegalStateException("Invalid CQL frame length: $length")
        }
        val rawBody = ByteArray(length)
        input.readFully(rawBody)
        val respBody = stripResponseHeaderExtras(respFlags, rawBody)
        return Frame(respOpcode, respBody)
    }

    private fun stripResponseHeaderExtras(flags: Int, rawBody: ByteArray): ByteArray {
        if ((flags and (RESP_FLAG_TRACING or RESP_FLAG_CUSTOM_PAYLOAD or RESP_FLAG_WARNING)) == 0) {
            return rawBody
        }
        val dis = DataInputStream(rawBody.inputStream())
        if ((flags and RESP_FLAG_TRACING) != 0) {
            dis.skipBytes(16) // tracing UUID
        }
        if ((flags and RESP_FLAG_CUSTOM_PAYLOAD) != 0) {
            val mapCount = dis.readUnsignedShort()
            repeat(mapCount) {
                readShortString(dis)
                val valLen = dis.readInt()
                if (valLen > 0) dis.skipBytes(valLen)
            }
        }
        if ((flags and RESP_FLAG_WARNING) != 0) {
            val warnCount = dis.readUnsignedShort()
            repeat(warnCount) { readShortString(dis) }
        }
        return dis.readAllBytes()
    }

    private fun decodeError(body: ByteArray): CqlServerException {
        val dis = DataInputStream(body.inputStream())
        val code = dis.readInt()
        val msg = readShortString(dis)
        return CqlServerException(code, msg)
    }

    private fun decodeResult(body: ByteArray): CqlResult {
        val dis = DataInputStream(body.inputStream())
        return when (val kind = dis.readInt()) {
            RESULT_VOID -> CqlResult.Void
            RESULT_SET_KEYSPACE -> CqlResult.SetKeyspace(readShortString(dis))
            RESULT_SCHEMA_CHANGE -> {
                val change = readShortString(dis)
                val target = readShortString(dis)
                CqlResult.SchemaChange("$change $target")
            }
            RESULT_ROWS -> {
                val flags = dis.readInt()
                val colCount = dis.readInt()
                val nextPagingState: ByteArray? = if ((flags and FLAG_HAS_MORE_PAGES) != 0) {
                    val pageLen = dis.readInt()
                    if (pageLen > 0) ByteArray(pageLen).also { dis.readFully(it) } else null
                } else {
                    null
                }
                val hasGlobalSpec = (flags and FLAG_GLOBAL_TABLES_SPEC) != 0
                if (hasGlobalSpec) {
                    readShortString(dis) // keyspace
                    readShortString(dis) // table
                }
                val columns = ArrayList<CqlColumnSpec>(colCount)
                repeat(colCount) {
                    if (!hasGlobalSpec) {
                        readShortString(dis) // keyspace
                        readShortString(dis) // table
                    }
                    val colName = readShortString(dis)
                    val typeId = readCqlOptionType(dis)
                    columns.add(CqlColumnSpec(colName, typeId))
                }
                val rowCount = dis.readInt()
                val rows = ArrayList<List<CellValue>>(rowCount)
                repeat(rowCount) {
                    val row = ArrayList<CellValue>(colCount)
                    for (c in 0 until colCount) {
                        val len = dis.readInt()
                        if (len < 0) {
                            row.add(CellValue.Null)
                        } else {
                            val bytes = ByteArray(len)
                            dis.readFully(bytes)
                            row.add(decodeCell(columns[c].typeId, bytes))
                        }
                    }
                    rows.add(row)
                }
                CqlResult.Rows(columns, rows, nextPagingState)
            }
            else -> throw IllegalStateException("Unsupported CQL result kind: $kind")
        }
    }

    private fun readCqlOptionType(dis: DataInputStream): Int {
        val typeId = dis.readUnsignedShort()
        when (typeId) {
            TYPE_CUSTOM -> readShortString(dis)
            TYPE_LIST, TYPE_SET -> readCqlOptionType(dis)
            TYPE_MAP -> {
                readCqlOptionType(dis)
                readCqlOptionType(dis)
            }
            TYPE_UDT -> {
                readShortString(dis)
                readShortString(dis)
                val n = dis.readUnsignedShort()
                repeat(n) {
                    readShortString(dis)
                    readCqlOptionType(dis)
                }
            }
            TYPE_TUPLE -> {
                val n = dis.readUnsignedShort()
                repeat(n) { readCqlOptionType(dis) }
            }
        }
        return typeId
    }

    private fun decodeCell(typeId: Int, bytes: ByteArray): CellValue = when (typeId) {
        TYPE_ASCII, TYPE_VARCHAR -> CellValue.Text(bytes.toString(Charsets.UTF_8))
        TYPE_INT -> if (bytes.size == 4) CellValue.Integer(ByteBuffer.wrap(bytes).int.toLong()) else CellValue.Blob(bytes.size, bytes)
        TYPE_BIGINT, TYPE_COUNTER, TYPE_TIME, TYPE_TIMESTAMP ->
            if (bytes.size == 8) CellValue.Integer(ByteBuffer.wrap(bytes).long) else CellValue.Blob(bytes.size, bytes)
        TYPE_SMALLINT -> if (bytes.size == 2) CellValue.Integer(ByteBuffer.wrap(bytes).short.toLong()) else CellValue.Blob(bytes.size, bytes)
        TYPE_TINYINT -> if (bytes.size == 1) CellValue.Integer(bytes[0].toLong()) else CellValue.Blob(bytes.size, bytes)
        TYPE_VARINT -> CellValue.Text(BigInteger(bytes).toString())
        TYPE_FLOAT -> if (bytes.size == 4) CellValue.Real(ByteBuffer.wrap(bytes).float.toDouble()) else CellValue.Blob(bytes.size, bytes)
        TYPE_DOUBLE -> if (bytes.size == 8) CellValue.Real(ByteBuffer.wrap(bytes).double) else CellValue.Blob(bytes.size, bytes)
        TYPE_BOOLEAN -> CellValue.Text((bytes.isNotEmpty() && bytes[0].toInt() != 0).toString())
        TYPE_UUID, TYPE_TIMEUUID -> if (bytes.size == 16) {
            val bb = ByteBuffer.wrap(bytes)
            CellValue.Text(UUID(bb.long, bb.long).toString())
        } else {
            CellValue.Blob(bytes.size, bytes)
        }
        TYPE_INET -> runCatching { CellValue.Text(InetAddress.getByAddress(bytes).hostAddress ?: "") }
            .getOrElse { CellValue.Blob(bytes.size, bytes) }
        TYPE_BLOB -> CellValue.Blob(bytes.size, bytes)
        else -> CellValue.Blob(bytes.size, bytes)
    }

    private fun readShortString(dis: DataInputStream): String {
        val len = dis.readUnsignedShort()
        val buf = ByteArray(len)
        dis.readFully(buf)
        return buf.toString(Charsets.UTF_8)
    }

    private fun encodeStringMap(map: Map<String, String>): ByteArray {
        val baos = ByteArrayOutputStream()
        val dos = DataOutputStream(baos)
        dos.writeShort(map.size)
        for ((k, v) in map) {
            val kb = k.toByteArray(Charsets.UTF_8)
            val vb = v.toByteArray(Charsets.UTF_8)
            dos.writeShort(kb.size)
            dos.write(kb)
            dos.writeShort(vb.size)
            dos.write(vb)
        }
        dos.flush()
        return baos.toByteArray()
    }

    private fun buildPlainSaslToken(username: String, password: String): ByteArray {
        val u = username.toByteArray(Charsets.UTF_8)
        val p = password.toByteArray(Charsets.UTF_8)
        return ByteArray(1 + u.size + 1 + p.size).apply {
            this[0] = 0
            u.copyInto(this, 1)
            this[1 + u.size] = 0
            p.copyInto(this, 2 + u.size)
        }
    }

    override fun close() {
        runCatching { socket.close() }
    }

    companion object {
        const val VERSION_REQUEST = 0x04
        const val OP_ERROR = 0x00
        const val OP_STARTUP = 0x01
        const val OP_READY = 0x02
        const val OP_AUTHENTICATE = 0x03
        const val OP_QUERY = 0x07
        const val OP_RESULT = 0x08
        const val OP_AUTH_RESPONSE = 0x0F
        const val OP_AUTH_SUCCESS = 0x10

        const val RESULT_VOID = 0x0001
        const val RESULT_ROWS = 0x0002
        const val RESULT_SET_KEYSPACE = 0x0003
        const val RESULT_SCHEMA_CHANGE = 0x0005

        const val FLAG_GLOBAL_TABLES_SPEC = 0x0001
        const val FLAG_HAS_MORE_PAGES = 0x0002
        const val RESP_FLAG_TRACING = 0x02
        const val RESP_FLAG_CUSTOM_PAYLOAD = 0x04
        const val RESP_FLAG_WARNING = 0x08
        const val QUERY_FLAG_PAGE_SIZE = 0x04
        const val QUERY_FLAG_PAGING_STATE = 0x08

        const val CONSISTENCY_ONE = 0x0001

        const val TYPE_CUSTOM = 0x0000
        const val TYPE_ASCII = 0x0001
        const val TYPE_BIGINT = 0x0002
        const val TYPE_BLOB = 0x0003
        const val TYPE_BOOLEAN = 0x0004
        const val TYPE_COUNTER = 0x0005
        const val TYPE_DOUBLE = 0x0007
        const val TYPE_FLOAT = 0x0008
        const val TYPE_INT = 0x0009
        const val TYPE_TIMESTAMP = 0x000B
        const val TYPE_UUID = 0x000C
        const val TYPE_VARCHAR = 0x000D
        const val TYPE_VARINT = 0x000E
        const val TYPE_TIMEUUID = 0x000F
        const val TYPE_INET = 0x0010
        const val TYPE_TIME = 0x0012
        const val TYPE_SMALLINT = 0x0013
        const val TYPE_TINYINT = 0x0014
        const val TYPE_LIST = 0x0020
        const val TYPE_MAP = 0x0021
        const val TYPE_SET = 0x0022
        const val TYPE_UDT = 0x0030
        const val TYPE_TUPLE = 0x0031
    }
}
