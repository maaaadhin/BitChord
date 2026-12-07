package com.music.bitchord.network.experimental

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.net.Socket
import java.net.InetSocketAddress
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

@RunWith(AndroidJUnit4::class)
class NativeTlsBridgeTest {

    @Test
    fun androidTlsThroughNativeBridge() {
        val context = InstrumentationRegistry
            .getInstrumentation().targetContext

        val configFile = File(
            context.filesDir,
            "proton-test.conf"
        )

        try {
            assertTrue(configFile.exists())

            NativeTunnel.stop()

            assertEquals(
                0,
                NativeTunnel.start(configFile.readText())
            )

            assertEquals(1, NativeTunnel.status())

            val port = NativeTunnel.bridgeTest()
            assertTrue("Bridge returned $port", port in 1..65535)

            Socket().use { raw ->
                raw.connect(
                    InetSocketAddress("127.0.0.1", port),
                    10000
                )

                raw.soTimeout = 30000

                val factory = SSLSocketFactory.getDefault()
                    as SSLSocketFactory

                val tls = factory.createSocket(
                    raw,
                    "example.com",
                    443,
                    true
                ) as SSLSocket

                tls.use {
                    val params = it.sslParameters
                    params.endpointIdentificationAlgorithm = "HTTPS"
                    it.sslParameters = params

                    it.startHandshake()

                    assertNotNull(it.session.peerCertificates)

                    val request =
                        "GET / HTTP/1.1\r\n" +
                        "Host: example.com\r\n" +
                        "Connection: close\r\n\r\n"

                    it.outputStream.write(
                        request.toByteArray(Charsets.US_ASCII)
                    )
                    it.outputStream.flush()

                    val response = it.inputStream
                        .bufferedReader().readText()

                    assertTrue(
                        response.startsWith("HTTP/1.1 200")
                    )

                    assertTrue(
                        response.contains("Example Domain")
                    )

                    println("TLS protocol: ${it.session.protocol}")
                    println("Cipher suite: ${it.session.cipherSuite}")
                    println("Native TLS bridge: SUCCESS")
                }
            }
        } finally {
            NativeTunnel.stop()
            configFile.delete()
        }

        assertEquals(0, NativeTunnel.status())
    }
}
