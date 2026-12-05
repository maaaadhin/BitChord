package com.music.bitchord.network.experimental

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.music.bitchord.network.cronet.CronetCancellation
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicInteger

@RunWith(AndroidJUnit4::class)
class CronetCancellationTest {

    @Test
    fun okhttpCancellationNotification() {
        val client = okhttp3.OkHttpClient.Builder()
            .eventListener(CronetCancellation.listener)
            .build()

        val call = client.newCall(
            okhttp3.Request.Builder()
                .url("https://example.com/")
                .build()
        )

        val count = AtomicInteger(0)

        CronetCancellation.state(call).register {
            count.incrementAndGet()
        }

        call.cancel()

        assertTrue(call.isCanceled())
        assertEquals(1, count.get())
    }

    @Test
    fun okhttpCancellationBeforeRegistration() {
        val client = okhttp3.OkHttpClient.Builder()
            .eventListener(CronetCancellation.listener)
            .build()

        val call = client.newCall(
            okhttp3.Request.Builder()
                .url("https://example.com/")
                .build()
        )

        call.cancel()

        val count = AtomicInteger(0)

        CronetCancellation.state(call).register {
            count.incrementAndGet()
        }

        assertEquals(1, count.get())
    }

    @Test
    fun cancellationAfterRegistration() {
        val state = CronetCancellation()
        val count = AtomicInteger(0)

        state.register { count.incrementAndGet() }
        state.cancel()

        assertEquals(1, count.get())
    }

    @Test
    fun cancellationBeforeRegistration() {
        val state = CronetCancellation()
        val count = AtomicInteger(0)

        state.cancel()
        state.register { count.incrementAndGet() }

        assertEquals(1, count.get())
    }

    @Test
    fun repeatedCancellation() {
        val state = CronetCancellation()
        val count = AtomicInteger(0)

        state.register { count.incrementAndGet() }
        state.cancel()
        state.cancel()

        assertEquals(1, count.get())
    }

    @Test
    fun clearedCallbackIsNotInvoked() {
        val state = CronetCancellation()
        val count = AtomicInteger(0)

        state.register { count.incrementAndGet() }
        state.clear()
        state.cancel()

        assertEquals(0, count.get())
    }
}
