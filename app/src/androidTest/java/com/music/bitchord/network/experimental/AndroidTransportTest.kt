package com.music.bitchord.network.experimental

import androidx.test.ext.junit.runners.AndroidJUnit4
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.net.Proxy
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class AndroidTransportTest {

    @Test
    fun independentHttpsBaseline() {
        val client = OkHttpClient.Builder()
            .proxy(Proxy.NO_PROXY)
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()

        try {
            val request = Request.Builder()
                .url("https://example.com/")
                .build()

            client.newCall(request).execute().use {
                assertEquals(200, it.code)
                assertNotNull(it.handshake)
                assertTrue(
                    it.body!!.string().contains("Example Domain")
                )
            }
        } finally {
            client.connectionPool.evictAll()
            client.dispatcher.executorService.shutdown()
        }
    }
}
