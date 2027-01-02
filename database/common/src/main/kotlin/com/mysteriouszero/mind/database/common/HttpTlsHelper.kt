package com.mysteriouszero.mind.database.common

import com.mysteriouszero.mind.database.api.TlsMode
import java.io.EOFException
import java.net.HttpURLConnection
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.URL
import java.security.SecureRandom
import java.security.cert.X509Certificate
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLException
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/**
 * Shared HTTP(S) connection and TLS configuration helper for HTTP-backed database drivers
 * (e.g. CouchDB, ClickHouse), supporting [TlsMode.PREFER] fallback and custom CA PEMs.
 */
object HttpTlsHelper {

    private val trustAllSslContext: SSLContext by lazy {
        val trustAll = arrayOf<TrustManager>(
            object : X509TrustManager {
                override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
                override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
                override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
            },
        )
        SSLContext.getInstance("TLS").apply {
            init(null, trustAll, SecureRandom())
        }
    }

    private val permissiveHostnameVerifier = HostnameVerifier { _, _ -> true }

    fun openConnection(
        host: String,
        port: Int,
        pathAndQuery: String,
        useHttps: Boolean,
        tlsMode: TlsMode,
        caCertificatePem: String?,
        connectTimeoutMs: Int = 10_000,
        readTimeoutMs: Int = 30_000,
        isProbe: Boolean = false,
    ): HttpURLConnection {
        val scheme = if (useHttps) "https" else "http"
        val trimmedHost = host.trim()
        val authorityHost = if (trimmedHost.contains(':') && !trimmedHost.startsWith("[")) {
            "[$trimmedHost]"
        } else {
            trimmedHost
        }
        val normalizedPath = if (pathAndQuery.startsWith("/")) pathAndQuery else "/$pathAndQuery"
        val url = URL("$scheme://$authorityHost:$port$normalizedPath")
        val conn = url.openConnection() as HttpURLConnection
        val useShortProbeTimeout = isProbe && useHttps && tlsMode == TlsMode.PREFER
        conn.connectTimeout = if (useShortProbeTimeout) minOf(connectTimeoutMs, 3_000) else connectTimeoutMs
        conn.readTimeout = if (useShortProbeTimeout) minOf(readTimeoutMs, 3_000) else readTimeoutMs
        if (conn is HttpsURLConnection) {
            when (tlsMode) {
                TlsMode.DISABLE -> Unit
                TlsMode.PREFER, TlsMode.REQUIRE -> {
                    conn.sslSocketFactory = trustAllSslContext.socketFactory
                    conn.hostnameVerifier = permissiveHostnameVerifier
                }
                TlsMode.VERIFY_CA -> {
                    conn.sslSocketFactory = SystemOrCustomCaSslSocketFactory(caCertificatePem)
                    conn.hostnameVerifier = permissiveHostnameVerifier
                }
                TlsMode.VERIFY_FULL -> {
                    conn.sslSocketFactory = SystemOrCustomCaSslSocketFactory(caCertificatePem)
                }
            }
        }
        return conn
    }

    fun isTlsHandshakeFailure(error: Throwable): Boolean =
        generateSequence(error) { it.cause }.any {
            it is SSLException || it is EOFException || it is SocketException || it is SocketTimeoutException
        }
}
