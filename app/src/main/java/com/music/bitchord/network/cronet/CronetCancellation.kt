package com.music.bitchord.network.cronet

import okhttp3.Call
import okhttp3.EventListener

internal class CronetCancellation {

    private val lock = Any()
    private var canceled = false
    private var action: (() -> Unit)? = null

    fun register(callback: () -> Unit) {
        val cancelNow = synchronized(lock) {
            if (canceled) {
                true
            } else {
                action = callback
                false
            }
        }

        if (cancelNow) callback()
    }

    fun clear() {
        synchronized(lock) {
            action = null
        }
    }

    fun cancel() {
        val callback = synchronized(lock) {
            canceled = true

            val current = action
            action = null
            current
        }

        callback?.invoke()
    }

    companion object {
        fun state(call: Call): CronetCancellation {
            return call.tag(CronetCancellation::class) {
                CronetCancellation()
            }
        }

        val listener = object : EventListener() {
            override fun canceled(call: Call) {
                state(call).cancel()
            }
        }
    }
}
