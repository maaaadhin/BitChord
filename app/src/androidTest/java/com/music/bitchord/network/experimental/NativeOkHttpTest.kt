package com.music.bitchord.network.experimental

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.net.InetAddress
import java.net.Proxy
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class NativeOkHttpTest {

    @Test
    fun okhttpThroughNativeBridge() {
        val context = InstrumentationRegistry
            .getInstrumentation().targetContext

        val config = File(
            context.filesDir,
            "proton-test.conf"
        )

        try {
            assertTrue(config.exists())

            NativeTunnel.stop()

            assertEquals(
                0,
                NativeTunnel.start(config.readText())
            )

            val port = NativeTunnel.bridgeTest()

            assertTrue(
                "Bridge returned $port",
                port in 1..65535
            )

            val client = OkHttpClient.Builder()
                .proxy(Proxy.NO_PROXY)
                .socketFactory(TestBridgeSocketFactory(port))
                .dns(object : Dns {
                    override fun lookup(
                        hostname: String
                    ): List<InetAddress> {
                        if (hostname != "example.com") {
                            throw UnknownHostException(hostname)
                        }

                        return listOf(
                            InetAddress.getByAddress(
                                byteArrayOf(127, 0, 0, 1)
                            )
                        )
                    }
                })
                .protocols(listOf(Protocol.HTTP_1_1))
                .retryOnConnectionFailure(false)
                .followRedirects(false)
                .followSslRedirects(false)
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .callTimeout(40, TimeUnit.SECONDS)
                .build()

            try {
                val request = Request.Builder()
                    .url("https://example.com/")
                    .header("Connection", "close")
                    .build()

                client.newCall(request).execute().use {
                    assertEquals(200, it.code)
                    assertNotNull(it.handshake)

                    assertTrue(
                        it.body!!.string()
                            .contains("Example Domain")
                    )

                    println("Native OkHttp: SUCCESS")
                    println("Protocol: ${it.protocol}")
                    println("TLS: ${it.handshake?.tlsVersion}")
                }
            } finally {
                client.connectionPool.evictAll()
                client.dispatcher.executorService.shutdown()
            }
        } finally {
            NativeTunnel.stop()
            config.delete()
        }

        assertEquals(0, NativeTunnel.status())
    }
}
