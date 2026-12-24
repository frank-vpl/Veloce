/**
 * LAN/Wi-Fi sharing: an app-owned TCP forwarder in front of the
 * core's mixed (SOCKS5 + HTTP) inbound, so sharing can offer a
 * protocol choice (mixed/socks/http), a bind address (LAN only or
 * all interfaces), a custom port and optional username/password
 * authentication. With auth on, SOCKS5 clients must pass the
 * username/password handshake and HTTP clients must send
 * Proxy-Authorization; both are checked here and the connection is
 * then relayed to the core without credentials.
 */
package com.pira.veloce

import android.util.Base64
import java.io.BufferedInputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLEncoder
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/** The LAN/Wi-Fi sharing forwarder (see the file header). */
object LanShare {
    @Volatile private var server: ServerSocket? = null
    @Volatile private var thread: Thread? = null
    private val running = AtomicBoolean(false)
    private val pool = Executors.newCachedThreadPool { r ->
        Thread(r, "veloce-lan").apply { isDaemon = true }
    }

    val active: Boolean get() = running.get()

    /**
     * Throws when the port cannot be bound, so the caller can
     * surface a clear error instead of claiming sharing is on.
     */
    @Synchronized
    fun start(policy: Policy, upstreamPort: Int, lanAddress: String?) {
        stop()
        val bind =
            if (policy.lanBind == "lan" && !lanAddress.isNullOrBlank())
                InetAddress.getByName(lanAddress)
            else InetAddress.getByName("0.0.0.0")
        val socket = ServerSocket(policy.lanPort, 64, bind)
        server = socket
        running.set(true)
        thread =
            Thread(
                    {
                        while (running.get()) {
                            val client =
                                try {
                                    socket.accept()
                                } catch (_: Exception) {
                                    break
                                }
                            pool.execute { handle(client, policy, upstreamPort) }
                        }
                    },
                    "veloce-lan-accept",
                )
                .apply {
                    isDaemon = true
                    start()
                }
    }

    @Synchronized
    fun stop() {
        running.set(false)
        runCatching { server?.close() }
        server = null
        thread = null
    }

    // socks5:// or http:// link for the QR code and copy button.
    fun link(policy: Policy, lanAddress: String, scheme: String): String {
        val auth =
            if (policy.lanAuth && policy.lanUsername.isNotBlank())
                encode(policy.lanUsername) + ":" + encode(policy.lanPassword) + "@"
            else ""
        return "$scheme://$auth$lanAddress:${policy.lanPort}"
    }

    private fun encode(value: String): String =
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    private fun handle(client: Socket, policy: Policy, upstreamPort: Int) {
        try {
            client.soTimeout = 30_000
            val input = BufferedInputStream(client.getInputStream())
            val output = client.getOutputStream()
            input.mark(8192)
            val first = input.read()
            if (first < 0) return
            input.reset()
            val socks = first == 0x05
            when (policy.lanProtocol) {
                "socks" -> if (!socks) return
                "http" -> if (socks) return
            }
            if (policy.lanAuth && socks) {
                if (!socksAuth(input, output, policy)) return
                /*
                 * The greeting was consumed, so the upstream needs
                 * its own no-auth greeting before the request.
                 */
                relay(client, input, output, upstreamPort, socks = true)
            } else if (policy.lanAuth) {
                val head = httpAuth(input, output, policy) ?: return
                relay(client, input, output, upstreamPort, socks = false, head)
            } else {
                relay(client, input, output, upstreamPort, socks = false)
            }
        } catch (_: Exception) {
            // One bad client must not take sharing down.
        } finally {
            runCatching { client.close() }
        }
    }

    /**
     * SOCKS5 username/password (RFC 1929). Consumes the greeting
     * and auth sub-negotiation; the request itself is relayed.
     */
    private fun socksAuth(
        input: InputStream,
        output: OutputStream,
        policy: Policy,
    ): Boolean {
        val version = input.read()
        if (version != 0x05) return false
        val methods = input.read()
        if (methods < 0) return false
        val offered = ByteArray(methods)
        if (!readFully(input, offered)) return false
        if (0x02.toByte() !in offered) {
            output.write(byteArrayOf(0x05, 0xFF.toByte()))
            output.flush()
            return false
        }
        output.write(byteArrayOf(0x05, 0x02))
        output.flush()
        if (input.read() != 0x01) return false
        val userLen = input.read()
        if (userLen < 0) return false
        val user = ByteArray(userLen)
        if (!readFully(input, user)) return false
        val passLen = input.read()
        if (passLen < 0) return false
        val pass = ByteArray(passLen)
        if (!readFully(input, pass)) return false
        val ok =
            String(user, Charsets.UTF_8) == policy.lanUsername &&
                String(pass, Charsets.UTF_8) == policy.lanPassword
        output.write(byteArrayOf(0x01, if (ok) 0x00 else 0x01))
        output.flush()
        return ok
    }

    /**
     * HTTP proxy auth: reads the request head and checks
     * Proxy-Authorization; returns the head to replay upstream,
     * or null after answering 407.
     */
    private fun httpAuth(
        input: InputStream,
        output: OutputStream,
        policy: Policy,
    ): ByteArray? {
        val head = readHead(input) ?: return null
        val expected =
            "Basic " +
                Base64.encodeToString(
                    (policy.lanUsername + ":" + policy.lanPassword)
                        .toByteArray(Charsets.UTF_8),
                    Base64.NO_WRAP,
                )
        val authorized =
            head.lineSequence().any { line ->
                line.startsWith("Proxy-Authorization:", ignoreCase = true) &&
                    line.substringAfter(':').trim() == expected
            }
        if (!authorized) {
            output.write(
                (
                    "HTTP/1.1 407 Proxy Authentication Required\r\n" +
                        "Proxy-Authenticate: Basic realm=\"veloce\"\r\n" +
                        "Content-Length: 0\r\nConnection: close\r\n\r\n"
                    )
                    .toByteArray(Charsets.US_ASCII)
            )
            output.flush()
            return null
        }
        return head.toByteArray(Charsets.ISO_8859_1)
    }

    private fun readHead(input: InputStream): String? {
        val buffer = StringBuilder()
        var matched = 0
        while (buffer.length < 65_536) {
            val b = input.read()
            if (b < 0) return null
            buffer.append(b.toChar())
            matched =
                when {
                    b == '\r'.code && (matched == 0 || matched == 2) -> matched + 1
                    b == '\n'.code && (matched == 1 || matched == 3) -> matched + 1
                    else -> 0
                }
            if (matched == 4) return buffer.toString()
        }
        return null
    }

    private fun readFully(input: InputStream, target: ByteArray): Boolean {
        var offset = 0
        while (offset < target.size) {
            val read = input.read(target, offset, target.size - offset)
            if (read < 0) return false
            offset += read
        }
        return true
    }

    private fun relay(
        client: Socket,
        input: InputStream,
        output: OutputStream,
        upstreamPort: Int,
        socks: Boolean,
        head: ByteArray? = null,
    ) {
        Socket("127.0.0.1", upstreamPort).use { upstream ->
            val upIn = upstream.getInputStream()
            val upOut = upstream.getOutputStream()
            if (socks) {
                /*
                 * Greet the core's mixed inbound without auth; the
                 * client's own request follows from its stream.
                 */
                upOut.write(byteArrayOf(0x05, 0x01, 0x00))
                upOut.flush()
                val reply = ByteArray(2)
                if (!readFully(upIn, reply)) return
            }
            head?.let {
                upOut.write(it)
                upOut.flush()
            }
            client.soTimeout = 0
            val pump =
                Thread(
                    {
                        runCatching { input.copyTo(upOut); upOut.flush() }
                        runCatching { upstream.shutdownOutput() }
                    },
                    "veloce-lan-pump",
                )
                    .apply {
                        isDaemon = true
                        start()
                    }
            runCatching { upIn.copyTo(output); output.flush() }
            runCatching { client.shutdownOutput() }
            pump.join(2_000)
        }
    }
}
