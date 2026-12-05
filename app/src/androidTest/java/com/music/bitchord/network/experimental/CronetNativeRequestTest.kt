package com.music.bitchord.network.experimental

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.music.bitchord.data.proxy.ProxyStorage
import com.music.bitchord.network.cronet.CronetEngineManager
import org.chromium.net.CronetException
import org.chromium.net.UrlRequest
import org.chromium.net.UrlResponseInfo
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class CronetNativeRequestTest {

    @Test
    fun nativeRequestCancellation() {
        val context = InstrumentationRegistry
            .getInstrumentation().targetContext

        val config = ProxyStorage.load(context)
        assertTrue(config.enabled)

        val manager = CronetEngineManager(context)
        val executor = Executors.newSingleThreadExecutor()

        val done = CountDownLatch(1)
        var canceled = false
        var headersReceived = false
        var failure: Throwable? = null

        try {
            manager.acquire(config).use { lease ->

                val callback = object : UrlRequest.Callback() {

                    override fun onRedirectReceived(
                        request: UrlRequest,
                        info: UrlResponseInfo,
                        newLocationUrl: String
                    ) {
                        failure = IllegalStateException(
                            "Unexpected redirect"
                        )
                        request.cancel()
                    }

                    override fun onResponseStarted(
                        request: UrlRequest,
                        info: UrlResponseInfo
                    ) {
                        headersReceived = true
                        request.cancel()
                    }

                    override fun onReadCompleted(
                        request: UrlRequest,
                        info: UrlResponseInfo,
                        buffer: ByteBuffer
                    ) {
                        failure = IllegalStateException(
                            "Unexpected body read"
                        )
                        request.cancel()
                    }

                    override fun onSucceeded(
                        request: UrlRequest,
                        info: UrlResponseInfo
                    ) {
                        failure = IllegalStateException(
                            "Request completed instead of canceling"
                        )
                        done.countDown()
                    }

                    override fun onFailed(
                        request: UrlRequest,
                        info: UrlResponseInfo?,
                        error: CronetException
                    ) {
                        failure = error
                        done.countDown()
                    }

                    override fun onCanceled(
                        request: UrlRequest,
                        info: UrlResponseInfo?
                    ) {
                        canceled = true
                        done.countDown()
                    }
                }

                val request = lease.engine
                    .newUrlRequestBuilder(
                        "https://example.com/",
                        callback,
                        executor
                    )
                    .disableCache()
                    .build()

                request.start()

                if (!done.await(30, TimeUnit.SECONDS)) {
                    request.cancel()
                    assertTrue(
                        done.await(15, TimeUnit.SECONDS)
                    )
                    fail("Cancellation test timed out")
                }

                failure?.let { throw AssertionError(it) }

                assertTrue(headersReceived)
                assertTrue(canceled)
                assertTrue(request.isDone)

                android.util.Log.d(
                    "CronetNative",
                    "Native cancellation successful"
                )
            }
        } finally {
            manager.close()
            executor.shutdown()
        }
    }

    @Test
    fun nativeGetRequest() {
        val context = InstrumentationRegistry
            .getInstrumentation().targetContext

        val config = ProxyStorage.load(context)
        assertTrue(config.enabled)

        val manager = CronetEngineManager(context)
        val executor = Executors.newSingleThreadExecutor()

        val done = CountDownLatch(1)
        val output = ByteArrayOutputStream()

        var status = 0
        var protocol = ""
        var failure: Throwable? = null

        try {
            manager.acquire(config).use { lease ->

                val callback = object : UrlRequest.Callback() {

                    override fun onRedirectReceived(
                        request: UrlRequest,
                        info: UrlResponseInfo,
                        newLocationUrl: String
                    ) {
                        failure = IllegalStateException(
                            "Unexpected redirect"
                        )
                        request.cancel()
                    }

                    override fun onResponseStarted(
                        request: UrlRequest,
                        info: UrlResponseInfo
                    ) {
                        status = info.httpStatusCode
                        protocol = info.negotiatedProtocol

                        request.read(
                            ByteBuffer.allocateDirect(32768)
                        )
                    }

                    override fun onReadCompleted(
                        request: UrlRequest,
                        info: UrlResponseInfo,
                        buffer: ByteBuffer
                    ) {
                        buffer.flip()

                        if (output.size() + buffer.remaining()
                            > 1048576
                        ) {
                            failure = IllegalStateException(
                                "Response exceeds test limit"
                            )
                            request.cancel()
                            return
                        }

                        val bytes = ByteArray(buffer.remaining())
                        buffer.get(bytes)
                        output.write(bytes)

                        buffer.clear()
                        request.read(buffer)
                    }

                    override fun onSucceeded(
                        request: UrlRequest,
                        info: UrlResponseInfo
                    ) {
                        done.countDown()
                    }

                    override fun onFailed(
                        request: UrlRequest,
                        info: UrlResponseInfo?,
                        error: CronetException
                    ) {
                        failure = error
                        done.countDown()
                    }

                    override fun onCanceled(
                        request: UrlRequest,
                        info: UrlResponseInfo?
                    ) {
                        if (failure == null) {
                            failure = IllegalStateException(
                                "Request canceled"
                            )
                        }
                        done.countDown()
                    }
                }

                val request = lease.engine
                    .newUrlRequestBuilder(
                        "https://example.com/",
                        callback,
                        executor
                    )
                    .setHttpMethod("GET")
                    .disableCache()
                    .build()

                request.start()

                if (!done.await(30, TimeUnit.SECONDS)) {
                    request.cancel()
                    assertTrue(
                        "Cancellation did not complete",
                        done.await(15, TimeUnit.SECONDS)
                    )
                    fail("Native request timed out")
                }

                failure?.let { throw AssertionError(it) }

                assertEquals(200, status)
                assertTrue(protocol.isNotBlank())
                assertTrue(
                    output.toString("UTF-8")
                        .contains("Example Domain")
                )

                android.util.Log.d(
                    "CronetNative",
                    "status=$status protocol=$protocol"
                )
            }
        } finally {
            manager.close()
            executor.shutdown()
        }
    }
}
