package com.music.bitchord.network.experimental

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.music.bitchord.data.proxy.ProxyConfig
import com.music.bitchord.network.cronet.CronetCancellation
import com.music.bitchord.network.cronet.CronetEngineManager
import com.music.bitchord.network.cronet.NativeCronetInterceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Protocol
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NativeCronetInterceptorTest {

    private fun withClient(
        block: (OkHttpClient) -> Unit
    ) {
        val context = InstrumentationRegistry
            .getInstrumentation().targetContext

        assertTrue(ProxyConfig.settings.enabled)

        val manager = CronetEngineManager(context)

        val client = OkHttpClient.Builder()
            .eventListener(CronetCancellation.listener)
            .addInterceptor(
                NativeCronetInterceptor(manager)
            )
            .build()

        try {
            block(client)
        } finally {
            manager.close()
            client.dispatcher.executorService.shutdown()
            client.connectionPool.evictAll()
        }
    }

    @Test
    fun nativePost() = withClient { client ->
        val payload = """{"test":"native-cronet"}"""

        val request = Request.Builder()
            .url("https://httpbin.org/post")
            .header("X-Bridge-Test", "native-cronet")
            .post(
                payload.toRequestBody(
                    "application/json".toMediaType()
                )
            )
            .build()

        client.newCall(request).execute().use { response ->
            assertEquals(200, response.code)

            val json = JSONObject(response.body.string())

            assertEquals(
                "native-cronet",
                json.getJSONObject("json").getString("test")
            )

            assertEquals(
                "native-cronet",
                json.getJSONObject("headers")
                    .getString("X-Bridge-Test")
            )
        }
    }

    @Test
    fun nativeHeaderForwarding() = withClient { client ->
        val request = Request.Builder()
            .url("https://httpbin.org/get")
            .header("X-Bridge-Test", "header-check")
            .build()

        client.newCall(request).execute().use { response ->
            assertEquals(200, response.code)

            val json = JSONObject(response.body.string())

            assertEquals(
                "header-check",
                json.getJSONObject("headers")
                    .getString("X-Bridge-Test")
            )
        }
    }

    @Test
    fun nativeGet() = withClient { client ->
        val request = Request.Builder()
            .url("https://example.com/")
            .build()

        client.newCall(request).execute().use { response ->
            assertEquals(200, response.code)
            assertEquals(Protocol.HTTP_2, response.protocol)

            assertTrue(
                response.body.string()
                    .contains("Example Domain")
            )
        }
    }

    @Test
    fun nativeStreaming() = withClient { client ->
        val request = Request.Builder()
            .url("https://httpbin.org/stream-bytes/102400")
            .build()

        client.newCall(request).execute().use { response ->
            assertEquals(200, response.code)

            val source = response.body.source()
            val buffer = okio.Buffer()

            var total = 0L

            while (true) {
                val count = source.read(buffer, 4096)

                if (count == -1L) break

                total += count
                buffer.clear()
            }

            assertEquals(102400L, total)
            assertEquals(-1L, source.read(buffer, 4096))
        }
    }

    @Test
    fun nativeEarlyClose() = withClient { client ->
        val request = Request.Builder()
            .url("https://httpbin.org/stream-bytes/102400")
            .build()

        client.newCall(request).execute().use { response ->
            assertEquals(200, response.code)

            val buffer = okio.Buffer()

            assertTrue(
                response.body.source()
                    .read(buffer, 4096) > 0
            )
        }

        val followUp = Request.Builder()
            .url("https://example.com/")
            .build()

        client.newCall(followUp).execute().use {
            assertEquals(200, it.code)
        }
    }

    @Test
    fun nativeCallCancellation() = withClient { client ->
        val request = Request.Builder()
            .url("https://httpbin.org/stream-bytes/102400")
            .build()

        val call = client.newCall(request)

        call.execute().use { response ->
            assertEquals(200, response.code)

            call.cancel()

            assertTrue(call.isCanceled())

            try {
                response.body.source()
                    .read(okio.Buffer(), 4096)

                fail("Canceled request remained readable")
            } catch (expected: java.io.IOException) {
                // Expected.
            }
        }
    }
}
