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
        NativeConfigController.stopSession()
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


    @Test
    fun persistentSessionLifecycle() {
        val file = File(context.filesDir, "proton-test.conf")
        assertTrue(file.isFile)
        val config = file.readBytes()

        try {
            SecureConfigStorage.save(context, config)

            assertEquals(
                0,
                NativeConfigController.startSession(context)
            )

            assertTrue(NativeConfigController.hasSession())
            assertEquals(1, NativeTunnel.status())
            assertEquals(
                NativeConfigController.State.ACTIVE,
                NativeConfigController.state()
            )

            repeat(3) {
                assertEquals(
                    200,
                    NativeConfigController.testSession()
                )
                assertEquals(1, NativeTunnel.status())
                assertTrue(NativeConfigController.hasSession())
            }

            assertEquals(
                -101,
                NativeConfigController.startSession(context)
            )

            assertEquals(
                -101,
                NativeConfigController.runDiagnostic(context)
            )

            assertEquals(
                0,
                NativeConfigController.stopSession()
            )

            assertFalse(NativeConfigController.hasSession())
            assertEquals(0, NativeTunnel.status())
            assertEquals(
                NativeConfigController.State.IDLE,
                NativeConfigController.state()
            )
        } finally {
            NativeConfigController.stopSession()
            config.fill(0)
        }
    }

    @Test
    fun persistentSessionWithoutConfiguration() {
        assertEquals(
            -100,
            NativeConfigController.startSession(context)
        )
        assertFalse(NativeConfigController.hasSession())
        assertFalse(NativeConfigController.isBusy())
        assertEquals(0, NativeTunnel.status())
    }

    @Test
    fun persistentSessionInvalidConfiguration() {
        SecureConfigStorage.save(
            context,
            "invalid-config".toByteArray()
        )

        assertTrue(
            NativeConfigController.startSession(context) < 0
        )
        assertFalse(NativeConfigController.hasSession())
        assertFalse(NativeConfigController.isBusy())
        assertEquals(0, NativeTunnel.status())
    }

    @Test
    fun inactivePersistentSession() {
        assertEquals(
            -103,
            NativeConfigController.testSession()
        )
        repeat(3) {
            assertEquals(
                0,
                NativeConfigController.stopSession()
            )
        }
        assertFalse(NativeConfigController.hasSession())
        assertEquals(0, NativeTunnel.status())
    }


    @Test
    fun persistentSessionStaleOwnershipRecovery() {
        val context = InstrumentationRegistry
            .getInstrumentation().targetContext

        val file = java.io.File(
            context.filesDir,
            "proton-test.conf"
        )

        assertTrue(file.isFile)

        val config = file.readBytes()

        try {
            NativeConfigController.stopSession()
            NativeTunnel.stop()

            SecureConfigStorage.save(context, config)

            assertEquals(
                0,
                NativeConfigController.startSession(context)
            )

            assertTrue(NativeConfigController.hasSession())
            assertEquals(1, NativeTunnel.status())

            // Simulate unexpected native shutdown.
            assertEquals(0, NativeTunnel.stop())

            assertEquals(
                -104,
                NativeConfigController.testSession()
            )

            assertFalse(NativeConfigController.hasSession())
            assertFalse(NativeConfigController.isBusy())

            assertEquals(
                NativeConfigController.State.FAILED,
                NativeConfigController.state()
            )

            // Recovery must not require a process restart.
            assertEquals(
                0,
                NativeConfigController.startSession(context)
            )

            assertTrue(NativeConfigController.hasSession())
            assertEquals(200, NativeConfigController.testSession())

            assertEquals(0, NativeConfigController.stopSession())
            assertFalse(NativeConfigController.hasSession())
            assertEquals(0, NativeTunnel.status())

        } finally {
            NativeConfigController.stopSession()
            NativeTunnel.stop()
            SecureConfigStorage.delete(context)
            config.fill(0)
        }
    }

}
