package com.music.bitchord.network.experimental

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket
import java.io.IOException

@RunWith(AndroidJUnit4::class)
class NativeLifecycleTest {

    @Test
    fun repeatedInactiveShutdown() {
        repeat(100) {
            assertEquals(0, NativeTunnel.stop())
            assertEquals(0, NativeTunnel.status())
            assertEquals(-30, NativeTunnel.bridgeTest())
        }
    }

    @Test
    fun repeatedActiveShutdown() {
        val context = InstrumentationRegistry
            .getInstrumentation().targetContext

        val config = File(
            context.filesDir,
            "proton-test.conf"
        )

        assertTrue("Test configuration missing", config.exists())

        try {
            NativeTunnel.stop()

            repeat(10) {
                assertEquals(0, NativeTunnel.start(config.readText()))
                assertEquals(1, NativeTunnel.status())

                val port = NativeTunnel.bridgeTest()
                assertTrue(port > 0)

                assertEquals(0, NativeTunnel.stop())
                assertEquals(0, NativeTunnel.status())

                Socket().use { socket ->
                    try {
                        socket.connect(
                            InetSocketAddress("127.0.0.1", port),
                            1000
                        )
                        fail("Listener survived shutdown")
                    } catch (expected: IOException) {
                        // Listener is unavailable.
                    }
                }

                assertEquals(-30, NativeTunnel.bridgeTest())
            }
        } finally {
            NativeTunnel.stop()
            config.delete()
        }
    }
}
