package com.music.bitchord.network.cronet

import org.chromium.net.UrlResponseInfo
import java.io.IOException
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

internal class NativeRequestState {

    sealed interface Event {
        data class Data(val bytes: ByteArray) : Event
        data class Failed(val error: IOException) : Event
        object End : Event
    }

    private val headersReady = CountDownLatch(1)
    private val completed = CountDownLatch(1)

    private val events = ArrayBlockingQueue<Event>(2)

    @Volatile
    private var responseInfo: UrlResponseInfo? = null

    @Volatile
    private var failure: IOException? = null

    fun headers(info: UrlResponseInfo) {
        responseInfo = info
        headersReady.countDown()
    }

    fun awaitHeaders(): UrlResponseInfo {
        if (!headersReady.await(20, TimeUnit.SECONDS)) {
            throw IOException("Cronet response timeout")
        }

        failure?.let { throw it }

        return responseInfo
            ?: throw IOException("Missing response headers")
    }

    fun data(bytes: ByteArray) {
        check(events.offer(Event.Data(bytes))) {
            "Unexpected Cronet buffer overflow"
        }
    }

    fun next(): Event {
        return events.poll(20, TimeUnit.SECONDS)
            ?: throw IOException("Cronet read timeout")
    }

    fun finish(error: IOException? = null) {
        failure = error

        if (error != null) {
            events.clear()
            events.offer(Event.Failed(error))
        } else {
            events.offer(Event.End)
        }

        headersReady.countDown()
        completed.countDown()
    }

    fun awaitCompletion(): Boolean {
        return completed.await(15, TimeUnit.SECONDS)
    }
}
