package com.music.bitchord.network.experimental

import android.content.Context
import java.util.concurrent.atomic.AtomicBoolean

object NativeConfigController {

    private val busy = AtomicBoolean(false)

    fun isBusy(): Boolean = busy.get()


    enum class State {
        IDLE,
        LOADING,
        STARTING,
        TESTING,
        STOPPING,
        FAILED
    }

    @Volatile
    private var currentState = State.IDLE

    fun state(): State = currentState

    fun runDiagnostic(context: Context): Int {
        if (!busy.compareAndSet(false, true)) {
            return -102
        }

        try {
            return executeDiagnostic(context)
        } finally {
            busy.set(false)
        }
    }

    private fun executeDiagnostic(context: Context): Int {
        if (NativeTunnel.status() != 0) {
            return -101
        }

        var config: ByteArray? = null
        var ownsTunnel = false

        try {
            currentState = State.LOADING

            val loaded = SecureConfigStorage.load(context)
                ?: return -100

            config = loaded

            currentState = State.STARTING

            val result = NativeTunnel.start(
                loaded.toString(Charsets.UTF_8)
            )

            if (result != 0) {
                return result
            }

            ownsTunnel = true
            currentState = State.TESTING

            return NativeTunnel.test()
        } finally {
            try {
                if (ownsTunnel) {
                    currentState = State.STOPPING

                    val result = NativeTunnel.stop()

                    if (result != 0) {
                        currentState = State.FAILED
                        error("Native shutdown failed")
                    }
                }

                currentState = State.IDLE
            } finally {
                config?.fill(0)
            }
        }
    }
}
