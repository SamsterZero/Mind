package com.mysteriouszero.mind.database.drivers.postgresql

import java.io.ByteArrayInputStream
import java.net.InetAddress
import java.net.Socket
import java.security.KeyStore
import java.security.cert.CertificateFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManagerFactory

/**
 * SSLSocketFactory for PostgreSQL `VERIFY_CA` and `VERIFY_FULL` modes.
 * Uses the system default TrustManager when no custom PEM certificate is supplied
 * (avoiding pgjdbc's desktop-only `~/.postgresql/root.crt` lookup on Android),
 * or trusts the supplied PEM CA certificate(s) when [caPem] is provided.
 */
class SystemOrCustomCaSslSocketFactory(
    private val caPem: String? = null,
) : SSLSocketFactory() {

    private val delegate: SSLSocketFactory by lazy {
        if (caPem.isNullOrBlank()) {
            getDefault() as SSLSocketFactory
        } else {
            val certFactory = CertificateFactory.getInstance("X.509")
            val certs = ByteArrayInputStream(caPem.toByteArray(Charsets.UTF_8)).use { stream ->
                certFactory.generateCertificates(stream)
            }
            require(certs.isNotEmpty()) { "Provided CA certificate PEM contains no X.509 certificates." }
            val keyStore = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
                load(null, null)
                certs.forEachIndexed { index, cert ->
                    setCertificateEntry("ca_$index", cert)
                }
            }
            val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply {
                init(keyStore)
            }
            SSLContext.getInstance("TLS").apply {
                init(null, tmf.trustManagers, null)
            }.socketFactory
        }
    }

    override fun getDefaultCipherSuites(): Array<String> = delegate.defaultCipherSuites
    override fun getSupportedCipherSuites(): Array<String> = delegate.supportedCipherSuites
    override fun createSocket(s: Socket?, host: String?, port: Int, autoClose: Boolean): Socket =
        delegate.createSocket(s, host, port, autoClose)
    override fun createSocket(host: String?, port: Int): Socket = delegate.createSocket(host, port)
    override fun createSocket(host: String?, port: Int, localHost: InetAddress?, localPort: Int): Socket =
        delegate.createSocket(host, port, localHost, localPort)
    override fun createSocket(host: InetAddress?, port: Int): Socket = delegate.createSocket(host, port)
    override fun createSocket(address: InetAddress?, port: Int, localAddress: InetAddress?, localPort: Int): Socket =
        delegate.createSocket(address, port, localAddress, localPort)
}
