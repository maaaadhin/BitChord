package com.music.bitchord.network.experimental

object NativeTunnel {
    init {
        System.loadLibrary("bitchord_nativetunnel")
    }

    external fun start(config: String): Int
    external fun stop(): Int
    external fun status(): Int
    external fun test(): Int
    external fun bridgeTest(): Int
}
