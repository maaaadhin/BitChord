package com.music.bitchord.network.experimental

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.File
import java.io.FileNotFoundException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

object SecureConfigStorage {

    private const val ALIAS = "experimental_config_key_v1"
    private const val FILE_NAME = "experimental_config.enc"
    private const val MAX_SIZE = 65536
    private const val IV_SIZE = 12

    private fun store(): KeyStore =
        KeyStore.getInstance("AndroidKeyStore").apply {
            load(null)
        }

    private fun key(create: Boolean): SecretKey {
        val ks = store()

        val existing = ks.getKey(ALIAS, null) as? SecretKey
        if (existing != null) return existing

        check(create) { "Encryption key unavailable" }

        val generator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            "AndroidKeyStore"
        )

        generator.init(
            KeyGenParameterSpec.Builder(
                ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or
                    KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(
                    KeyProperties.ENCRYPTION_PADDING_NONE
                )
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build()
        )

        return generator.generateKey()
    }

    private fun file(context: Context): AtomicFile =
        AtomicFile(
            File(context.noBackupFilesDir, FILE_NAME)
        )

    private fun available(target: AtomicFile): Boolean {
        return try {
            target.openRead().use { }
            true
        } catch (expected: FileNotFoundException) {
            false
        }
    }

    @Synchronized
    fun save(context: Context, data: ByteArray) {
        require(data.isNotEmpty())
        require(data.size <= MAX_SIZE)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(true))

        val iv = cipher.iv
        check(iv.size == IV_SIZE)

        val encrypted = cipher.doFinal(data)
        val target = file(context)
        val output = target.startWrite()

        try {
            output.write(1)
            output.write(iv)
            output.write(encrypted)
            target.finishWrite(output)
        } catch (error: Exception) {
            target.failWrite(output)
            throw error
        }
    }

    @Synchronized
    fun load(context: Context): ByteArray? {
        val target = file(context)
        if (!available(target)) return null

        val data = target.openRead().use {
            it.readBytes()
        }

        require(data.size in 30..(MAX_SIZE + 29))
        require(data[0].toInt() == 1)

        val iv = data.copyOfRange(1, 13)
        val encrypted = data.copyOfRange(13, data.size)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")

        cipher.init(
            Cipher.DECRYPT_MODE,
            key(false),
            GCMParameterSpec(128, iv)
        )

        return cipher.doFinal(encrypted)
    }

    @Synchronized
    fun exists(context: Context): Boolean =
        available(file(context))

    @Synchronized
    fun delete(context: Context) {
        file(context).delete()
        check(!available(file(context)))
        store().deleteEntry(ALIAS)
    }
}
