package com.music.bitchord.network.cronet

import com.music.bitchord.data.proxy.ProxyConfig
import okhttp3.Interceptor
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okio.Buffer
import okio.BufferedSource
import org.chromium.net.UploadDataProviders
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

        val allowedGet =
            request.method == "GET" &&
            request.body == null &&
            (request.url.host == "example.com" ||
                (request.url.host == "httpbin.org" &&
                    request.url.encodedPath in setOf(
                        "/stream-bytes/102400",
                        "/get"
                    )))

        val allowedPost =
            request.method == "POST" &&
            request.body != null &&
            request.url.host == "httpbin.org" &&
            request.url.encodedPath == "/post"

        if ((!allowedGet && !allowedPost) ||
            !request.url.isHttps ||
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
            val nativeBuilder =
                lease.engine.newUrlRequestBuilder(
                    request.url.toString(),
                    callback,
                    callbacks
                )
                    .setHttpMethod(request.method)
                    .disableCache()

            val excludedHeaders = setOf(
                "host",
                "connection",
                "content-length",
                "transfer-encoding",
                "accept-encoding",
                "proxy-authorization",
                "authorization",
                "cookie",
                "upgrade",
                "keep-alive",
                "te",
                "trailer"
            )

            for ((name, value) in request.headers) {
                if (name.lowercase(java.util.Locale.ROOT)
                    in excludedHeaders
                ) continue

                nativeBuilder.addHeader(name, value)
            }

            request.body?.let { body ->
                val length = body.contentLength()

                if (length < 0 || length > 65536 ||
                    body.isDuplex() || body.isOneShot()
                ) {
                    throw IOException(
                        "Unsupported native request body"
                    )
                }

                val buffer = Buffer()
                body.writeTo(buffer)

                if (buffer.size != length) {
                    throw IOException(
                        "Request body length mismatch"
                    )
                }

                if (request.header("Content-Type") == null) {
                    nativeBuilder.addHeader(
                        "Content-Type",
                        body.contentType()?.toString()
                            ?: "application/octet-stream"
                    )
                }

                nativeBuilder.setUploadDataProvider(
                    UploadDataProviders.create(
                        buffer.readByteArray()
                    ),
                    callbacks
                )
            }

            nativeBuilder.build()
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
