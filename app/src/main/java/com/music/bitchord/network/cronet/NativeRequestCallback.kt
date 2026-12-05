package com.music.bitchord.network.cronet

import org.chromium.net.CronetException
import org.chromium.net.UrlRequest
import org.chromium.net.UrlResponseInfo
import java.io.IOException
import java.nio.ByteBuffer

internal class NativeRequestCallback(
    private val state: NativeRequestState,
    private val onTerminal: () -> Unit
) : UrlRequest.Callback() {

    override fun onRedirectReceived(
        request: UrlRequest,
        info: UrlResponseInfo,
        newLocationUrl: String
    ) {
        request.cancel()
    }

    override fun onResponseStarted(
        request: UrlRequest,
        info: UrlResponseInfo
    ) {
        state.headers(info)
    }

    override fun onReadCompleted(
        request: UrlRequest,
        info: UrlResponseInfo,
        buffer: ByteBuffer
    ) {
        buffer.flip()

        val bytes = ByteArray(buffer.remaining())
        buffer.get(bytes)

        state.data(bytes)
    }

    override fun onSucceeded(
        request: UrlRequest,
        info: UrlResponseInfo
    ) {
        try {
            state.finish()
        } finally {
            onTerminal()
        }
    }

    override fun onFailed(
        request: UrlRequest,
        info: UrlResponseInfo?,
        error: CronetException
    ) {
        try {
            state.finish(IOException("Native Cronet request failed", error))
        } finally {
            onTerminal()
        }
    }

    override fun onCanceled(
        request: UrlRequest,
        info: UrlResponseInfo?
    ) {
        try {
            state.finish(IOException("Native Cronet request canceled"))
        } finally {
            onTerminal()
        }
    }
}
