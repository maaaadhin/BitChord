package com.music.bitchord.network.cronet

import com.music.bitchord.data.proxy.ProxyConfig
import okhttp3.Interceptor
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody
import okhttp3.MediaType
import okio.Buffer
import okio.BufferedSource
import okio.ForwardingSource
import okio.source
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import org.chromium.net.CronetEngine
import okio.buffer
import okio.sink
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean

class CronetInterceptor private constructor(
    private val engine: CronetEngine?,
    private val manager: CronetEngineManager?
) : Interceptor {

    constructor(engine: CronetEngine) :
        this(engine, null)

    constructor(manager: CronetEngineManager) :
        this(null, manager)

    override fun intercept(
        chain: Interceptor.Chain
    ): Response {
        var request = chain.request()

        repeat(6) { attempt ->
            val response = executeRequest(chain, request)

            if (request.method != "GET" ||
                request.url.host != "httpbin.org" ||
                request.url.encodedPath != "/redirect/1" ||
                response.code !in setOf(301, 302, 303, 307, 308)
            ) {
                return response
            }

            val target = response.header("Location")
                ?.let { request.url.resolve(it) }

            if (target == null ||
                !target.isHttps ||
                target.host != request.url.host ||
                target.port != request.url.port ||
                target.encodedPath !in setOf("/redirect/1", "/get")
            ) {
                return response
            }

            response.close()

            if (attempt == 5) {
                throw IOException("Too many redirects")
            }

            request = request.newBuilder()
                .url(target)
                .build()
        }

        throw IOException("Redirect limit exceeded")
    }

    private fun executeRequest(
        chain: Interceptor.Chain,
        request: okhttp3.Request
    ): Response {

        // Restrict the experimental transport to a test endpoint.
        val allowedGet =
            (request.url.host == "example.com" ||
                (request.url.host == "httpbin.org" &&
                 request.url.encodedPath in setOf(
                     "/stream-bytes/102400",
                     "/redirect/1",
                     "/get"
                 ))) &&
            request.method == "GET" &&
            request.body == null

        val allowedPost =
            request.url.host == "httpbin.org" &&
            request.url.encodedPath == "/post" &&
            request.method == "POST" &&
            request.body != null

        if ((!allowedGet && !allowedPost) ||
            !request.url.isHttps ||
            request.header("Authorization") != null ||
            request.header("Cookie") != null
        ) {
            return chain.proceed(request)
        }

        if (chain.call().isCanceled()) {
            throw IOException("Request canceled")
        }

        val lease = manager?.acquire(ProxyConfig.settings)

        val connection = try {
            val activeEngine = lease?.engine
                ?: checkNotNull(engine)

            activeEngine.openConnection(
                URL(request.url.toString())
            ) as HttpURLConnection
        } catch (e: Throwable) {
            try {
                lease?.close()
            } catch (cleanup: Throwable) {
                if (cleanup !== e) e.addSuppressed(cleanup)
            }
            throw e
        }

        try {
            connection.requestMethod = request.method
            connection.connectTimeout = 20000
            connection.readTimeout = 20000
            connection.instanceFollowRedirects = false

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

                connection.addRequestProperty(name, value)
            }


            val started = System.currentTimeMillis()

            request.body?.let { body ->
                val length = body.contentLength()

                if (length < 0 || length > 65536 ||
                    body.isDuplex() || body.isOneShot()
                ) {
                    throw IOException("Unsupported test request body")
                }

                connection.doOutput = true

                body.contentType()?.let {
                    connection.setRequestProperty(
                        "Content-Type", it.toString()
                    )
                }

                connection.setFixedLengthStreamingMode(length)

                connection.outputStream.use { output ->
                    val sink = output.sink().buffer()
                    body.writeTo(sink)
                    sink.flush()
                }
            }
            if (chain.call().isCanceled()) {
                throw IOException("Request canceled")
            }

            val code = connection.responseCode

            android.util.Log.d(
                "CronetTransport",
                "host=${request.url.host} method=${request.method} status=$code"
            )

            if (chain.call().isCanceled()) {
                throw IOException("Request canceled")
            }

            val input = when {
                code in setOf(301, 302, 303, 307, 308) -> null
                code >= 400 -> connection.errorStream
                else -> connection.inputStream
            }

            val stream = input
                ?: java.io.ByteArrayInputStream(ByteArray(0))

            val mediaType =
                connection.contentType?.toMediaTypeOrNull()

            val source = object : ForwardingSource(
                stream.source()
            ) {
                private val closed = AtomicBoolean(false)
                private var exhausted = false

                override fun read(
                    sink: Buffer,
                    byteCount: Long
                ): Long {
                    if (chain.call().isCanceled()) {
                        close()
                        throw IOException("Request canceled")
                    }

                    return try {
                        if (byteCount == 0L) return 0L
                        if (exhausted) return -1L

                        val count = super.read(sink, byteCount)

                        if (count == -1L) {
                            exhausted = true
                            close()
                        }

                        count
                    } catch (e: IOException) {
                        try {
                            close()
                        } catch (cleanup: Throwable) {
                            if (cleanup !== e) e.addSuppressed(cleanup)
                        }
                        throw e
                    }
                }

                override fun close() {
                    if (!closed.compareAndSet(false, true)) return

                    try {
                        super.close()
                    } finally {
                        try {
                            connection.disconnect()
                        } finally {
                            lease?.close()
                        }
                    }
                }
            }.buffer()

            val responseBody = object : ResponseBody() {
                override fun contentType(): MediaType? =
                    mediaType

                override fun contentLength(): Long = -1L

                override fun source(): BufferedSource =
                    source
            }

            val builder = Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message(connection.responseMessage ?: "")
                .sentRequestAtMillis(started)
                .receivedResponseAtMillis(System.currentTimeMillis())
                .body(responseBody)

            for ((name, values) in connection.headerFields) {
                if (name == null) continue

                if (name.equals("Content-Encoding", true) ||
                    name.equals("Content-Length", true) ||
                    name.equals("Transfer-Encoding", true)
                ) continue

                for (value in values) {
                    builder.addHeader(name, value)
                }
            }



            return builder.build()
        } catch (e: Throwable) {
            try {
                connection.disconnect()
            } catch (cleanup: Throwable) {
                if (cleanup !== e) e.addSuppressed(cleanup)
            }

            try {
                lease?.close()
            } catch (cleanup: Throwable) {
                if (cleanup !== e) e.addSuppressed(cleanup)
            }

            throw e
        }
    }
}
