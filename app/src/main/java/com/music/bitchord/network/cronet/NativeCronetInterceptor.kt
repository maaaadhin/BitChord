package com.music.bitchord.network.cronet

import com.music.bitchord.data.proxy.ProxyConfig
import okhttp3.Interceptor
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okio.BufferedSource
import okio.buffer
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class NativeCronetInterceptor(
    private val manager: CronetEngineManager
) : Interceptor {

    companion object {
        private val callbacks =
            Executors.newCachedThreadPool()

        private val cleanup =
            Executors.newSingleThreadExecutor()
    }

    override fun intercept(
        chain: Interceptor.Chain
    ): Response {

        val request = chain.request()

        val allowed =
            request.url.host == "example.com" ||
            (request.url.host == "httpbin.org" &&
                request.url.encodedPath ==
                    "/stream-bytes/102400")

        if (!allowed ||
            !request.url.isHttps ||
            request.method != "GET" ||
            request.body != null ||
            request.header("Authorization") != null ||
            request.header("Cookie") != null
        ) {
            return chain.proceed(request)
        }

        val call = chain.call()

        if (call.isCanceled()) {
            throw IOException("Request canceled")
        }

        val lease = manager.acquire(ProxyConfig.settings)
        val state = NativeRequestState()
        val cancellation = CronetCancellation.state(call)
        val released = AtomicBoolean(false)

        fun release() {
            if (released.compareAndSet(false, true)) {
                cancellation.clear()

                cleanup.execute {
                    lease.close()
                }
            }
        }

        val callback = NativeRequestCallback(state) {
            release()
        }

        val nativeRequest = try {
            lease.engine.newUrlRequestBuilder(
                request.url.toString(),
                callback,
                callbacks
            )
                .setHttpMethod("GET")
                .disableCache()
                .build()
        } catch (e: Throwable) {
            release()
            throw e
        }

        val started = System.currentTimeMillis()

        try {
            nativeRequest.start()
        } catch (e: Throwable) {
            release()
            throw e
        }

        try {
            cancellation.register {
                nativeRequest.cancel()
            }

            if (call.isCanceled()) {
                nativeRequest.cancel()
                throw IOException("Request canceled")
            }

            val info = state.awaitHeaders()

            val protocol = when (info.negotiatedProtocol) {
                "h2" -> Protocol.HTTP_2
                "http/1.1" -> Protocol.HTTP_1_1
                "http/1.0" -> Protocol.HTTP_1_0
                else -> throw IOException(
                    "Unsupported negotiated protocol"
                )
            }

            val source = NativeResponseSource(
                nativeRequest,
                state,
                call
            ).buffer()

            val builder = Response.Builder()
                .request(request)
                .protocol(protocol)
                .code(info.httpStatusCode)
                .message(info.httpStatusText)
                .sentRequestAtMillis(started)
                .receivedResponseAtMillis(
                    System.currentTimeMillis()
                )

            for (header in info.allHeadersAsList) {
                val name = header.key

                if (name.equals("Content-Length", true) ||
                    name.equals("Content-Encoding", true) ||
                    name.equals("Transfer-Encoding", true)
                ) continue

                builder.addHeader(name, header.value)
            }

            val mediaType = info.allHeadersAsList
                .firstOrNull {
                    it.key.equals("Content-Type", true)
                }
                ?.value
                ?.toMediaTypeOrNull()

            builder.body(object : ResponseBody() {
                override fun contentType(): MediaType? =
                    mediaType

                override fun contentLength(): Long = -1L

                override fun source(): BufferedSource =
                    source
            })

            android.util.Log.d(
                "CronetNative",
                "status=${info.httpStatusCode} " +
                    "protocol=${info.negotiatedProtocol}"
            )

            return builder.build()

        } catch (e: Throwable) {
            nativeRequest.cancel()

            if (e is InterruptedException) {
                Thread.currentThread().interrupt()
                throw IOException("Request interrupted", e)
            }

            throw e
        }
    }
}
