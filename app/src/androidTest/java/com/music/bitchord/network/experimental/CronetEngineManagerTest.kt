package com.music.bitchord.network.experimental

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.music.bitchord.data.proxy.ProxyStorage
import com.music.bitchord.network.cronet.CronetEngineManager
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CronetEngineManagerTest {

    @Test
    fun engineLifecycle() {
        val context = InstrumentationRegistry
            .getInstrumentation().targetContext

        val config = ProxyStorage.load(context)
        assertTrue(config.enabled)

        val manager = CronetEngineManager(context)

        try {
            manager.acquire(config).use { first ->

                manager.acquire(config.copy()).use { second ->
                    assertSame(first.engine, second.engine)
                }

                val changed = config.copy(
                    port = if (config.port == 65535)
                        65534 else config.port + 1
                )

                manager.acquire(changed).use { replacement ->
                    assertNotSame(
                        first.engine,
                        replacement.engine
                    )

                    manager.acquire(changed).use { reused ->
                        assertSame(
                            replacement.engine,
                            reused.engine
                        )
                    }
                }

                first.close()
                first.close()
            }
        } finally {
            manager.close()
            manager.close()
        }

        try {
            manager.acquire(config).close()
            fail("Closed manager accepted a new lease")
        } catch (expected: IllegalStateException) {
            // Expected.
        }
    }
}
