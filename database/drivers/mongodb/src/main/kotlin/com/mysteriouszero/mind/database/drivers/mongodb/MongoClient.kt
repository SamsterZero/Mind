package com.mysteriouszero.mind.database.drivers.mongodb

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Lightweight pure-Kotlin MongoDB `OP_MSG` (opcode 2013) + SCRAM-SHA-256 client over [Socket].
 */
internal class MongoClient(
    private val socket: Socket,
) : Closeable {

    private val input = DataInputStream(BufferedInputStream(socket.getInputStream()))
    private val output = DataOutputStream(BufferedOutputStream(socket.getOutputStream()))
    private var nextRequestId: Int = 1

    @Synchronized
    fun runCommand(db: String, command: Map<String, Any?>): LinkedHashMap<String, Any?> {
        val doc = LinkedHashMap<String, Any?>(command.size + 1)
        doc.putAll(command)
        doc["\$db"] = db
        val docBytes = BsonCodec.encodeDocument(doc)

        val msgLen = 16 + 4 + 1 + docBytes.size
        val reqId = nextRequestId++
        val packet = ByteBuffer.allocate(msgLen).order(ByteOrder.LITTLE_ENDIAN).apply {
            putInt(msgLen)
            putInt(reqId)
            putInt(0) // responseTo
            putInt(OP_MSG)
            putInt(0) // flagBits
            put(0x00) // payload type 0 (body)
            put(docBytes)
        }.array()

        try {
            output.write(packet)
            output.flush()

            val headerBytes = ByteArray(16)
            input.readFully(headerBytes)
            val header = ByteBuffer.wrap(headerBytes).order(ByteOrder.LITTLE_ENDIAN)
            val respLen = header.int
            /* val respReqId = */ header.int
            val respTo = header.int
            val respOp = header.int
            if (respTo != 0 && respTo != reqId) {
                throw IllegalStateException("MongoDB responseTo mismatch (expected $reqId, got $respTo)")
            }
            if (respOp != OP_MSG) {
                throw IllegalStateException("Expected MongoDB OP_MSG response, got opcode $respOp")
            }
            val payload = ByteArray((respLen - 16).coerceAtLeast(0))
            input.readFully(payload)
            val bb = ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN)
            /* val respFlags = */ bb.int
            val sectionKind = bb.get()
            if (sectionKind != 0.toByte()) {
                throw IllegalStateException("Unsupported MongoDB OP_MSG response section kind $sectionKind")
            }
            return BsonCodec.readDocument(bb)
        } catch (e: Exception) {
            runCatching { socket.close() }
            throw e
        }
    }

    fun authenticateScramSha256(authDb: String, username: String, password: String) {
        val nonceBytes = ByteArray(18).also { SecureRandom().nextBytes(it) }
        val clientNonce = Base64.getEncoder().encodeToString(nonceBytes)
        val escapedUser = username.replace("=", "=3D").replace(",", "=2C")
        val clientFirstBare = "n=$escapedUser,r=$clientNonce"
        val clientFirst = "n,,$clientFirstBare"

        val startResp = runCommand(
            authDb,
            linkedMapOf(
                "saslStart" to 1,
                "mechanism" to "SCRAM-SHA-256",
                "payload" to clientFirst.toByteArray(Charsets.UTF_8),
                "autoAuthorize" to 1,
            ),
        )
        requireOk(startResp, "SCRAM-SHA-256 saslStart")

        val convId = startResp["conversationId"]
        val serverFirst = (startResp["payload"] as? ByteArray)?.toString(Charsets.UTF_8)
            ?: throw IllegalStateException("Missing serverFirst payload in saslStart.")
        val parts = parseScramAttributes(serverFirst)
        val serverNonce = parts["r"] ?: throw IllegalStateException("Missing server nonce.")
        val salt = Base64.getDecoder().decode(parts["s"] ?: throw IllegalStateException("Missing salt."))
        val iterations = (parts["i"] ?: throw IllegalStateException("Missing iteration count.")).toInt()

        val saltedPassword = pbkdf2Sha256(password.toCharArray(), salt, iterations)
        val clientKey = hmacSha256(saltedPassword, "Client Key".toByteArray(Charsets.UTF_8))
        val storedKey = sha256(clientKey)
        val serverKey = hmacSha256(saltedPassword, "Server Key".toByteArray(Charsets.UTF_8))

        val clientFinalWithoutProof = "c=biws,r=$serverNonce"
        val authMessage = "$clientFirstBare,$serverFirst,$clientFinalWithoutProof"
        val clientSignature = hmacSha256(storedKey, authMessage.toByteArray(Charsets.UTF_8))
        val clientProof = xor(clientKey, clientSignature)
        val clientFinal = "$clientFinalWithoutProof,p=${Base64.getEncoder().encodeToString(clientProof)}"

        val cont1Resp = runCommand(
            authDb,
            linkedMapOf(
                "saslContinue" to 1,
                "conversationId" to convId,
                "payload" to clientFinal.toByteArray(Charsets.UTF_8),
            ),
        )
        requireOk(cont1Resp, "SCRAM-SHA-256 saslContinue")

        val serverFinal = (cont1Resp["payload"] as? ByteArray)?.toString(Charsets.UTF_8).orEmpty()
        val finalParts = parseScramAttributes(serverFinal)
        val expectedServerSig = Base64.getEncoder().encodeToString(
            hmacSha256(serverKey, authMessage.toByteArray(Charsets.UTF_8)),
        )
        if (finalParts["v"] != expectedServerSig) {
            throw SecurityException("MongoDB SCRAM-SHA-256 server signature verification failed.")
        }

        if (cont1Resp["done"] != true) {
            val cont2Resp = runCommand(
                authDb,
                linkedMapOf(
                    "saslContinue" to 1,
                    "conversationId" to convId,
                    "payload" to ByteArray(0),
                ),
            )
            requireOk(cont2Resp, "SCRAM-SHA-256 finalization")
        }
    }

    private fun requireOk(resp: Map<String, Any?>, context: String) {
        val ok = (resp["ok"] as? Number)?.toDouble() ?: 0.0
        if (ok != 1.0) {
            val errmsg = resp["errmsg"]?.toString() ?: "Unknown error"
            throw IllegalStateException("$context failed: $errmsg")
        }
    }

    private fun parseScramAttributes(payload: String): Map<String, String> =
        payload.split(',').associate { token ->
            val idx = token.indexOf('=')
            if (idx > 0) token.substring(0, idx) to token.substring(idx + 1) else token to ""
        }

    private fun pbkdf2Sha256(password: CharArray, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(password, salt, iterations, 256)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    }

    private fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray =
        Mac.getInstance("HmacSHA256").apply {
            init(SecretKeySpec(key, "HmacSHA256"))
        }.doFinal(data)

    private fun sha256(data: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(data)

    private fun xor(a: ByteArray, b: ByteArray): ByteArray =
        ByteArray(a.size) { i -> (a[i].toInt() xor b[i].toInt()).toByte() }

    override fun close() {
        runCatching { socket.close() }
    }

    companion object {
        const val OP_MSG = 2013
    }
}
