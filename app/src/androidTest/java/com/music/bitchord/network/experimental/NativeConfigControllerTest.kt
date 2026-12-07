package com.music.bitchord.network.experimental

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Before
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class NativeConfigControllerTest {

    private val context
        get() = InstrumentationRegistry
            .getInstrumentation().targetContext

    @Before
    fun setup() {
        NativeTunnel.stop()
        SecureConfigStorage.delete(context)
    }

    @After
    fun cleanup() {
        NativeTunnel.stop()
        SecureConfigStorage.delete(context)
    }

    @Test
    fun missingConfiguration() {
        assertEquals(
            -100,
            NativeConfigController.runDiagnostic(context)
        )
        assertEquals(0, NativeTunnel.status())
    }

    @Test
    fun invalidConfiguration() {
        SecureConfigStorage.save(
            context,
            "invalid-test-config".toByteArray()
        )

        assertTrue(
            NativeConfigController.runDiagnostic(context) < 0
        )
        assertEquals(0, NativeTunnel.status())
    }

    @Test
    fun encryptedConfigurationDiagnostic() {
        val file = File(
            context.filesDir,
            "proton-test.conf"
        )

        assertTrue(file.isFile)

        val config = file.readBytes()

        try {
            SecureConfigStorage.save(context, config)

            assertEquals(
                200,
                NativeConfigController.runDiagnostic(context)
            )

            assertEquals(0, NativeTunnel.status())
            assertTrue(SecureConfigStorage.exists(context))
        } finally {
            config.fill(0)
        }
    }

    @Test
    fun repeatedDiagnostic() {
        val file = File(
            context.filesDir,
            "proton-test.conf"
        )

        assertTrue(file.isFile)

        val config = file.readBytes()

        try {
            SecureConfigStorage.save(context, config)

            repeat(3) {
                assertEquals(
                    200,
                    NativeConfigController.runDiagnostic(context)
                )
                assertEquals(0, NativeTunnel.status())
            }
        } finally {
            config.fill(0)
        }
    }

    @Test
    fun preservesActiveTunnel() {
        val file = File(context.filesDir, "proton-test.conf")
        assertTrue(file.isFile)

        val config = file.readBytes()

        try {
            SecureConfigStorage.save(context, config)

            assertEquals(
                0,
                NativeTunnel.start(config.toString(Charsets.UTF_8))
            )

            assertEquals(
                -101,
                NativeConfigController.runDiagnostic(context)
            )

            assertEquals(1, NativeTunnel.status())
        } finally {
            NativeTunnel.stop()
            config.fill(0)
        }
    }

    @Test
    fun recoversAfterInvalidConfiguration() {
        SecureConfigStorage.save(
            context,
            "invalid-config".toByteArray()
        )

        assertTrue(
            NativeConfigController.runDiagnostic(context) < 0
        )

        assertEquals(
            NativeConfigController.State.IDLE,
            NativeConfigController.state()
        )

        assertEquals(0, NativeTunnel.status())

        SecureConfigStorage.delete(context)

        assertEquals(
            -100,
            NativeConfigController.runDiagnostic(context)
        )

        assertEquals(
            NativeConfigController.State.IDLE,
            NativeConfigController.state()
        )
    }

    @Test
    fun releasesOwnershipAfterMissingConfiguration() {
        assertFalse(NativeConfigController.isBusy())

        assertEquals(
            -100,
            NativeConfigController.runDiagnostic(context)
        )

        assertFalse(NativeConfigController.isBusy())
        assertEquals(0, NativeTunnel.status())
    }

    @Test
    fun releasesOwnershipAfterInvalidConfiguration() {
        SecureConfigStorage.save(
            context,
            "invalid-config".toByteArray()
        )

        assertTrue(
            NativeConfigController.runDiagnostic(context) < 0
        )

        assertFalse(NativeConfigController.isBusy())
        assertEquals(0, NativeTunnel.status())
    }

}
