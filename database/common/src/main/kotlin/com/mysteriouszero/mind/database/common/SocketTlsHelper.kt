package com.mysteriouszero.mind.database.common

import com.mysteriouszero.mind.database.api.TlsMode
import java.io.EOFException
import java.net.ConnectException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketException
import java.net.SocketTimeoutException
import java.security.SecureRandom
import java.security.cert.X509Certificate
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLException
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/**
 * Shared TCP / TLS socket helper for wire-protocol database drivers (Redis, Valkey,
 * Cassandra, ScyllaDB, MongoDB), supporting [TlsMode] and custom CA PEMs.
 */
object SocketTlsHelper {

    private val trustAllSslFactory: SSLSocketFactory by lazy {
        val trustAll = arrayOf<TrustManager>(
            object : X509TrustManager {
                override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
                override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
                override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
            },
        )
        SSLContext.getInstance("TLS").apply {
            init(null, trustAll, SecureRandom())
        }.socketFactory
    }

    fun connect(
        host: String,
        port: Int,
        tlsMode: TlsMode,
        caCertificatePem: String?,
        connectTimeoutMs: Int = 10_000,
        readTimeoutMs: Int = 30_000,
    ): Socket {
        val trimmedHost = host.trim()
        if (tlsMode == TlsMode.DISABLE) {
            return openPlainSocket(trimmedHost, port, connectTimeoutMs, readTimeoutMs)
        }
        val raw = openPlainSocket(trimmedHost, port, connectTimeoutMs, readTimeoutMs)
        return try {
            upgradeToTlsSocket(raw, trimmedHost, port, tlsMode, caCertificatePem, connectTimeoutMs, readTimeoutMs)
        } catch (e: Exception) {
            runCatching { raw.close() }
            if (tlsMode == TlsMode.PREFER && isPlaintextFallbackTlsFailure(e)) {
                openPlainSocket(trimmedHost, port, connectTimeoutMs, readTimeoutMs)
            } else {
                throw e
            }
        }
    }

    private fun openPlainSocket(
        host: String,
        port: Int,
        connectTimeoutMs: Int,
        readTimeoutMs: Int,
    ): Socket = Socket().apply {
        connect(InetSocketAddress(host, port), connectTimeoutMs)
        soTimeout = readTimeoutMs
    }

    private fun upgradeToTlsSocket(
        raw: Socket,
        host: String,
        port: Int,
        tlsMode: TlsMode,
        caCertificatePem: String?,
        connectTimeoutMs: Int,
        readTimeoutMs: Int,
    ): SSLSocket {
        val factory: SSLSocketFactory = when (tlsMode) {
            TlsMode.PREFER, TlsMode.REQUIRE -> trustAllSslFactory
            TlsMode.VERIFY_CA, TlsMode.VERIFY_FULL -> SystemOrCustomCaSslSocketFactory(caCertificatePem)
            TlsMode.DISABLE -> error("Unreachable")
        }
        val sslSocket = factory.createSocket(raw, host, port, true) as SSLSocket
        return try {
            sslSocket.soTimeout = if (tlsMode == TlsMode.PREFER) {
                connectTimeoutMs.coerceAtMost(3_000)
            } else {
                connectTimeoutMs
            }
            sslSocket.startHandshake()
            if (tlsMode == TlsMode.VERIFY_FULL) {
                val verifier = HttpsURLConnection.getDefaultHostnameVerifier()
                if (!verifier.verify(host, sslSocket.session)) {
                    throw SSLException("TLS hostname verification failed for '$host'.")
                }
            }
            sslSocket.soTimeout = readTimeoutMs
            sslSocket
        } catch (e: Exception) {
            runCatching { sslSocket.close() }
            throw e
        }
    }

    /**
     * Only fall back to plaintext in [TlsMode.PREFER] when the server clearly rejected TLS or
     * closed the TLS handshake, never on ambiguous timeouts or TCP connect failures.
     */
    private fun isPlaintextFallbackTlsFailure(error: Throwable): Boolean {
        val causes = generateSequence(error) { it.cause }.toList()
        if (causes.any { it is SocketTimeoutException || it is ConnectException }) {
            return false
        }
        return causes.any { it is SSLException || it is EOFException || it is SocketException }
    }

    fun isTlsFailure(error: Throwable): Boolean =
        generateSequence(error) { it.cause }.any {
            it is SSLException || it is EOFException || it is SocketException || it is SocketTimeoutException
        }
}
