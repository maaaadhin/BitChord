package com.music.bitchord.network.experimental

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NativeCheckTest {

    @Test
    fun goLibraryExecutesInsideAndroid() {
        assertEquals(42, NativeCheck.run())
    }
}
