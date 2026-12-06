package com.music.bitchord.network.experimental

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class NativeTunnelTest {

    @Test
    fun tunnelLifecycleAndConnectivity() {
        val context = InstrumentationRegistry
            .getInstrumentation().targetContext

        val file = File(context.filesDir, "proton-test.conf")

        assertTrue("Test configuration missing", file.exists())

        val config = file.readText()

        try {
            assertEquals(0, NativeTunnel.stop())
            assertEquals(0, NativeTunnel.status())

            repeat(2) {
                try {
                    assertEquals("Start failed", 0,
                        NativeTunnel.start(config))

                    assertEquals(1, NativeTunnel.status())

                    assertEquals("HTTPS test failed", 200,
                        NativeTunnel.test())
                } finally {
                    NativeTunnel.stop()
                }

                assertEquals(0, NativeTunnel.status())
            }
        } finally {
            NativeTunnel.stop()
            file.delete()
        }
    }
}
