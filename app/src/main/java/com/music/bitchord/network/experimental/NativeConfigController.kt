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
        ACTIVE,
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

    @Volatile
    private var persistentOwner = false

    fun hasSession(): Boolean = persistentOwner

    fun startSession(context: Context): Int {
        if (!busy.compareAndSet(false, true)) return -102

        var config: ByteArray? = null

        try {
            if (persistentOwner || NativeTunnel.status() != 0) {
                return -101
            }

            currentState = State.LOADING
            val loaded = SecureConfigStorage.load(context)
                ?: return -100

            config = loaded
            currentState = State.STARTING

            val result = NativeTunnel.start(
                loaded.toString(Charsets.UTF_8)
            )

            if (result == 0) {
                persistentOwner = true
                currentState = State.ACTIVE
            }

            return result
        } finally {
            config?.fill(0)
            if (!persistentOwner) currentState = State.IDLE
            busy.set(false)
        }
    }

    fun testSession(): Int {
        if (!busy.compareAndSet(false, true)) return -102

        try {
            if (!persistentOwner) return -103

            if (NativeTunnel.status() != 1) {
                persistentOwner = false
                currentState = State.FAILED
                return -104
            }

            currentState = State.TESTING

            try {
                return NativeTunnel.test()
            } finally {
                currentState = State.ACTIVE
            }
        } finally {
            busy.set(false)
        }
    }

    fun stopSession(): Int {
        if (!busy.compareAndSet(false, true)) return -102

        try {
            if (!persistentOwner) return 0

            currentState = State.STOPPING

            val result = NativeTunnel.stop()

            if (result == 0) {
                persistentOwner = false
                currentState = State.IDLE
            } else {
                currentState = State.FAILED
            }

            return result
        } catch (e: Exception) {
            currentState = State.FAILED
            throw e
        } finally {
            busy.set(false)
        }
    }

    private fun executeDiagnostic(context: Context): Int {
        if (persistentOwner || NativeTunnel.status() != 0) {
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
