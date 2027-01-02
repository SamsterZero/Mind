package com.mysteriouszero.mind.database.common

import com.mysteriouszero.mind.database.api.TlsMode
import org.junit.Assert.assertEquals
import org.junit.Test

class HttpTlsHelperTest {

    @Test
    fun `openConnection brackets IPv6 literals and reserves short timeout for PREFER probes`() {
        val ipv6Conn = HttpTlsHelper.openConnection(
            host = "::1",
            port = 8443,
            pathAndQuery = "/status",
            useHttps = true,
            tlsMode = TlsMode.PREFER,
            caCertificatePem = null,
            readTimeoutMs = 25_000,
            isProbe = false,
        )
        assertEquals("https://[::1]:8443/status", ipv6Conn.url.toString())
        assertEquals(25_000, ipv6Conn.readTimeout)

        val probeConn = HttpTlsHelper.openConnection(
            host = "[::1]",
            port = 8443,
            pathAndQuery = "status",
            useHttps = true,
            tlsMode = TlsMode.PREFER,
            caCertificatePem = null,
            readTimeoutMs = 25_000,
            isProbe = true,
        )
        assertEquals("https://[::1]:8443/status", probeConn.url.toString())
        assertEquals(3_000, probeConn.readTimeout)
    }
}
