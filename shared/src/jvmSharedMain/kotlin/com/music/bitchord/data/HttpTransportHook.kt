package com.music.bitchord.data

import okhttp3.Interceptor
import okhttp3.Call
import okhttp3.EventListener

object HttpTransportHook {

    @Volatile
    var transport: Interceptor? = null

    @Volatile
    var cancellationListener: EventListener? = null

    val eventListener = object : EventListener() {
        override fun canceled(call: Call) {
            cancellationListener?.canceled(call)
        }
    }

    val interceptor = Interceptor { chain ->
        val installed = transport

        if (installed == null) {
            chain.proceed(chain.request())
        } else {
            installed.intercept(chain)
        }
    }
}
