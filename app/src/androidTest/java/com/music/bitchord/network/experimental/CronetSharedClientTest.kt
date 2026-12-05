package com.music.bitchord.network.experimental

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.music.bitchord.data.Http
import com.music.bitchord.data.HttpTransportHook
import com.music.bitchord.data.proxy.ProxyConfig
import okhttp3.Request
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CronetSharedClientTest {

    @Test
    fun applicationTransportInstalled() {
        assertNotNull(HttpTransportHook.transport)
        assertTrue(ProxyConfig.settings.enabled)
        assertTrue(
            "Select Cronet in HTTP Proxy settings and restart BitChord",
            ProxyConfig.settings.useCronet
        )
    }

    @Test
    fun sharedClientRequest() {
        val request = Request.Builder()
            .url("https://example.com/")
            .build()

        Http.client.newCall(request).execute().use {
            assertEquals(200, it.code)
            assertTrue(
                it.body!!.string().contains("Example Domain")
            )
        }
    }

    @Test
    fun sharedClientRedirectFollowing() {
        val request = Request.Builder()
            .url("https://httpbin.org/redirect/1")
            .build()

        Http.client.newCall(request).execute().use {
            assertEquals(200, it.code)
            assertEquals("httpbin.org", it.request.url.host)
            assertEquals("/get", it.request.url.encodedPath)

            val body = it.body.string()
            assertEquals(true, body.contains("httpbin.org/get"))
        }
    }

    @Test
    fun sharedClientStreaming() {
        val request = Request.Builder()
            .url("https://httpbin.org/stream-bytes/102400")
            .build()

        Http.client.newCall(request).execute().use {
            assertEquals(200, it.code)
            assertEquals(-1L, it.body!!.contentLength())

            val source = it.body!!.source()
            val buffer = okio.Buffer()
            var total = 0L

            while (true) {
                val count = source.read(buffer, 4096)
                if (count == -1L) break
                total += count
                buffer.clear()
            }

            assertEquals(102400L, total)
        }
    }
}
