package com.music.bitchord.network.experimental

object NativeCheck {
    init {
        System.loadLibrary("bitchord_nativecheck")
    }

    external fun run(): Int
}
