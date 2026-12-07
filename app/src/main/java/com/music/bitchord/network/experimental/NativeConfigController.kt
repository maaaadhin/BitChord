package com.music.bitchord.network.experimental

import android.content.Context

object NativeConfigController {

    @Synchronized
    fun runDiagnostic(context: Context): Int {
        val config = SecureConfigStorage.load(context)
            ?: return -100

        try {
            if (NativeTunnel.status() != 0) {
                return -101
            }

            try {
                val result = NativeTunnel.start(
                    config.toString(Charsets.UTF_8)
                )

                if (result != 0) {
                    return result
                }

                return NativeTunnel.test()
            } finally {
                NativeTunnel.stop()
            }
        } finally {
            config.fill(0)
        }
    }
}
