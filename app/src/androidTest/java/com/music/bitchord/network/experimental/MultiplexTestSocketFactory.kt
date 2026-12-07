package com.music.bitchord.network.experimental

import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketAddress
import javax.net.SocketFactory

class MultiplexTestSocketFactory(
    
) : SocketFactory() {

    override fun createSocket(): Socket {
        return object : Socket() {

            override fun connect(
                endpoint: SocketAddress?,
                timeout: Int
            ) {
                val address = endpoint as? InetSocketAddress
                    ?: throw IOException("Invalid endpoint")

                if (address.port != 443) {
                    throw IOException("Unexpected destination port")
                }

                val bridgePort = NativeTunnel.bridgeTest()
                if (bridgePort !in 1..65535) {
                    throw IOException("Diagnostic bridge unavailable")
                }

                super.connect(
                    InetSocketAddress(
                        "127.0.0.1",
                        bridgePort
                    ),
                    timeout
                )
            }

            override fun connect(endpoint: SocketAddress?) {
                connect(endpoint, 10000)
            }
        }
    }

    override fun createSocket(
        host: String,
        port: Int
    ): Socket = throw IOException("Unsupported overload")

    override fun createSocket(
        host: String,
        port: Int,
        localHost: InetAddress,
        localPort: Int
    ): Socket = throw IOException("Unsupported overload")

    override fun createSocket(
        host: InetAddress,
        port: Int
    ): Socket = throw IOException("Unsupported overload")

    override fun createSocket(
        address: InetAddress,
        port: Int,
        localAddress: InetAddress,
        localPort: Int
    ): Socket = throw IOException("Unsupported overload")
}
