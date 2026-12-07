package com.music.bitchord.network.experimental

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Connection
import okhttp3.EventListener
import okhttp3.Call
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.net.InetAddress
import java.net.Proxy
import java.net.UnknownHostException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.Callable
import java.util.concurrent.atomic.AtomicInteger

@RunWith(AndroidJUnit4::class)
class NativeMultiplexTest {

    @Test
    fun concurrentAndReusableHttps() {
        val context = InstrumentationRegistry
            .getInstrumentation().targetContext

        val config = File(
            context.filesDir,
            "proton-test.conf"
        )

        val workers = Executors.newFixedThreadPool(4)
        val acquired = AtomicInteger(0)
        val connected = AtomicInteger(0)

        try {
            assertTrue(config.isFile)
            NativeTunnel.stop()
            assertEquals(0, NativeTunnel.start(config.readText()))

            val client = OkHttpClient.Builder()
                .proxy(Proxy.NO_PROXY)
                .socketFactory(MultiplexTestSocketFactory())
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
                .eventListener(object : EventListener() {
                    override fun connectionAcquired(
                        call: Call,
                        connection: Connection
                    ) {
                        acquired.incrementAndGet()
                    }

                    override fun connectStart(
                        call: Call,
                        inetSocketAddress: java.net.InetSocketAddress,
                        proxy: Proxy
                    ) {
                        connected.incrementAndGet()
                    }
                })
                .build()

            try {
                val request = Request.Builder()
                    .url("https://example.com/")
                    .build()

                fun executeRequest(): Int {
                    client.newCall(request).execute().use {
                        assertEquals(200, it.code)
                        assertNotNull(it.handshake)

                        val body = it.body!!.string()
                        assertTrue(body.contains("Example Domain"))

                        return body.length
                    }
                }

                val futures = (1..4).map {
                    workers.submit(Callable {
                        executeRequest()
                    })
                }

                futures.forEachIndexed { index, future ->
                    val size = future.get(45, TimeUnit.SECONDS)
                    println("Parallel request ${index + 1}: $size characters")
                }

                repeat(3) {
                    val size = executeRequest()
                    println("Sequential request ${it + 1}: $size characters")
                }

                println("Connections acquired: ${acquired.get()}")
                println("Connection attempts: ${connected.get()}")

                assertEquals(7, acquired.get())
                assertTrue(
                    "No connection reuse observed",
                    connected.get() < acquired.get()
                )

                println("Native multiplex HTTPS: SUCCESS")

            } finally {
                client.connectionPool.evictAll()
                client.dispatcher.executorService.shutdown()
            }

        } finally {
            workers.shutdownNow()
            NativeTunnel.stop()
            config.delete()
        }

        assertEquals(0, NativeTunnel.status())
    }
}
