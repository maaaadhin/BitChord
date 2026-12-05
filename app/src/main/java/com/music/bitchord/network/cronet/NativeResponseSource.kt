package com.music.bitchord.network.cronet

import okhttp3.Call
import okio.Buffer
import okio.Source
import okio.Timeout
import org.chromium.net.UrlRequest
import java.io.IOException
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean

internal class NativeResponseSource(
    private val request: UrlRequest,
    private val state: NativeRequestState,
    private val call: Call
) : Source {

    private val closed = AtomicBoolean(false)
    private val pending = Buffer()
    private val readBuffer = ByteBuffer.allocateDirect(32768)

    private var exhausted = false

    override fun read(
        sink: Buffer,
        byteCount: Long
    ): Long {
        require(byteCount >= 0)
        check(!closed.get()) { "Source closed" }

        if (byteCount == 0L) return 0L

        try {
            if (call.isCanceled()) {
                throw IOException("Request canceled")
            }

            while (pending.size == 0L && !exhausted) {
                readBuffer.clear()

                if (!request.isDone) {
                    request.read(readBuffer)
                }

                when (val event = state.next()) {
                    is NativeRequestState.Event.Data -> {
                        pending.write(event.bytes)
                    }

                    is NativeRequestState.Event.Failed -> {
                        throw event.error
                    }

                    NativeRequestState.Event.End -> {
                        exhausted = true
                    }
                }
            }

            if (pending.size == 0L && exhausted) {
                return -1L
            }

            return pending.read(
                sink,
                minOf(byteCount, pending.size)
            )

        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            close()
            throw IOException("Read interrupted", e)

        } catch (e: Exception) {
            close()
            if (e is IOException) throw e
            throw IOException("Cronet read failed", e)
        }
    }

    override fun timeout(): Timeout = Timeout.NONE

    override fun close() {
        if (!closed.compareAndSet(false, true)) return

        if (!request.isDone) {
            request.cancel()
        }
    }
}
