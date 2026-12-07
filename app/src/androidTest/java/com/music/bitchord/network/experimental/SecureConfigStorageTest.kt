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
class SecureConfigStorageTest {

    private val context
        get() = InstrumentationRegistry
            .getInstrumentation().targetContext

    private val encryptedFile
        get() = File(
            context.noBackupFilesDir,
            "experimental_config.enc"
        )

    @Before
    fun setup() {
        SecureConfigStorage.delete(context)
    }

    @After
    fun cleanup() {
        SecureConfigStorage.delete(context)
    }

    @Test
    fun saveAndLoad() {
        val data = "dummy-secret-123".toByteArray()

        SecureConfigStorage.save(context, data)

        assertTrue(SecureConfigStorage.exists(context))
        assertArrayEquals(
            data,
            SecureConfigStorage.load(context)
        )
    }

    @Test
    fun encryptedOnDisk() {
        val data = "dummy-secret-456".toByteArray()

        SecureConfigStorage.save(context, data)

        val stored = encryptedFile.readBytes()

        assertFalse(
            stored.toString(Charsets.UTF_8)
                .contains("dummy-secret-456")
        )

        assertEquals(data.size + 29, stored.size)
    }

    @Test
    fun randomizedEncryption() {
        val data = "same-dummy-secret".toByteArray()

        SecureConfigStorage.save(context, data)
        val first = encryptedFile.readBytes()

        SecureConfigStorage.save(context, data)
        val second = encryptedFile.readBytes()

        assertFalse(first.contentEquals(second))
        assertArrayEquals(
            data,
            SecureConfigStorage.load(context)
        )
    }

    @Test
    fun replaceConfiguration() {
        SecureConfigStorage.save(
            context,
            "first".toByteArray()
        )

        val replacement = "second".toByteArray()

        SecureConfigStorage.save(context, replacement)

        assertArrayEquals(
            replacement,
            SecureConfigStorage.load(context)
        )
    }

    @Test
    fun rejectCorruptedData() {
        SecureConfigStorage.save(
            context,
            "dummy-secret".toByteArray()
        )

        val bytes = encryptedFile.readBytes()

        bytes[bytes.lastIndex] =
            (bytes.last().toInt() xor 1).toByte()

        encryptedFile.writeBytes(bytes)

        try {
            SecureConfigStorage.load(context)
            fail("Corrupted data was accepted")
        } catch (expected: java.security.GeneralSecurityException) {
            // Authentication failure expected.
        }
    }

    @Test
    fun deleteConfiguration() {
        SecureConfigStorage.save(
            context,
            "temporary".toByteArray()
        )

        SecureConfigStorage.delete(context)

        assertFalse(SecureConfigStorage.exists(context))
        assertNull(SecureConfigStorage.load(context))
    }
}
