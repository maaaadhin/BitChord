package com.music.bitchord.network.cronet

import android.content.Context
import com.music.bitchord.data.proxy.ProxyConfig
import org.chromium.net.CronetEngine
import java.io.Closeable
import java.util.concurrent.atomic.AtomicBoolean

class CronetEngineManager(
    context: Context
) : Closeable {

    private val appContext = context.applicationContext
    private val lock = Any()

    private class Entry(
        val config: ProxyConfig.Settings,
        val engine: CronetEngine,
        var leases: Int = 0,
        var retired: Boolean = false
    )

    private var current: Entry? = null
    private var closed = false

    class Lease internal constructor(
        val engine: CronetEngine,
        private val release: () -> Unit
    ) : Closeable {

        private val released = AtomicBoolean(false)

        override fun close() {
            if (released.compareAndSet(false, true)) {
                release()
            }
        }
    }

    fun acquire(config: ProxyConfig.Settings): Lease {
        require(config.enabled)

        var shutdown: CronetEngine? = null

        val lease = synchronized(lock) {
            check(!closed) { "Engine manager is closed" }

            val previous = current

            val entry = if (
                previous != null &&
                previous.config == config
            ) {
                previous
            } else {
                val replacement = Entry(
                    config,
                    CronetEngineFactory.create(
                        appContext,
                        config
                    )
                )

                current = replacement

                if (previous != null) {
                    previous.retired = true

                    if (previous.leases == 0) {
                        shutdown = previous.engine
                    }
                }

                replacement
            }

            entry.leases++

            Lease(entry.engine) {
                release(entry)
            }
        }

        shutdown?.shutdown()

        return lease
    }

    private fun release(entry: Entry) {
        val shutdown = synchronized(lock) {
            check(entry.leases > 0)
            entry.leases--

            if (entry.retired && entry.leases == 0) {
                entry.engine
            } else {
                null
            }
        }

        shutdown?.shutdown()
    }

    override fun close() {
        val shutdown = synchronized(lock) {
            if (closed) return

            closed = true

            val entry = current
            current = null

            entry?.retired = true

            if (entry != null && entry.leases == 0) {
                entry.engine
            } else {
                null
            }
        }

        shutdown?.shutdown()
    }
}
