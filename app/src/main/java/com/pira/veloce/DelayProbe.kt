/**
 * Unified real-delay probe, matching how Hiddify measures it.
 *
 * The old probe sent one cold GET through the local proxy and read
 * the whole body, so the number included DNS inside the tunnel,
 * the TCP connect to the proxy server, the TLS / REALITY /
 * WebSocket handshake, the connect to the test target and the
 * full download — four or five round trips, which is why a server
 * Hiddify showed at ~120 ms read ~600 ms here.
 *
 * Hiddify's unified delay instead sends the request once to open
 * the connection, sends the same request again on that same
 * connection and reports only the second request; either request
 * failing fails the test. That is what [measure] does in warm
 * mode: two HEAD requests on one keep-alive connection through
 * the local mixed (HTTP) or SOCKS5 proxy, timing only the second
 * and reading headers only. Cold mode keeps a single HEAD timed
 * from the first connect, for users who want the full cost.
 */
package com.pira.veloce

import java.io.BufferedInputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/** The unified-delay probe (see the file header). */
object DelayProbe {
    // One timer for the entire probe, including connect, TLS and both HEADs.
    // Socket readTimeout alone is per read and can otherwise keep a bad
    // server occupied far beyond the user's configured timeout.
    private val deadlines = Executors.newSingleThreadScheduledExecutor { task ->
        Thread(task, "veloce-probe-timeout").apply { isDaemon = true }
    }

    /**
     * Measures [url] through the loopback proxy on [proxyPort].
     * [socks] selects SOCKS5 (Aether/Psiphon child processes);
     * otherwise the core's mixed inbound is spoken to as an HTTP
     * proxy. [warm] is the unified delay described above; cold
     * times one request including the connect. Throws on any
     * failure, like the probe it replaces.
     */
    fun measure(
        url: String,
        socks: Boolean,
        proxyPort: Int,
        timeoutMs: Int,
        warm: Boolean,
        sourceAddress: String? = null,
        cancellation: ParallelDelayRunner.Cancellation? = null,
    ): Int {
        val uri = URI(url.trim())
        val scheme = uri.scheme?.lowercase()
        require(scheme == "http" || scheme == "https") { "Test URL must be http(s)" }
        val host = uri.host?.takeIf { it.isNotBlank() }
            ?: throw IllegalArgumentException("Test URL has no host")
        val port = if (uri.port > 0) uri.port else if (scheme == "https") 443 else 80
        val path = buildString {
            append(uri.rawPath?.takeIf { it.isNotBlank() } ?: "/")
            uri.rawQuery?.let { append('?').append(it) }
        }
        val hostHeader = if (':' in host) "[$host]" else host
        val authority = if (uri.port > 0) "$hostHeader:$port" else hostHeader

        val started = System.nanoTime()
        Socket().use { raw ->
            cancellation?.register(raw)
            val deadline = deadlines.schedule(
                Runnable { runCatching { raw.close() } },
                timeoutMs.toLong(), TimeUnit.MILLISECONDS,
            )
            try {
                raw.tcpNoDelay = true
                if (sourceAddress != null)
                    raw.bind(InetSocketAddress(sourceAddress, 0))
                raw.connect(InetSocketAddress("127.0.0.1", proxyPort), timeoutMs)
                if (sourceAddress != null)
                    check(raw.localAddress.hostAddress == sourceAddress) { "Probe route unavailable" }
                raw.soTimeout = timeoutMs
                val plainIn = BufferedInputStream(raw.getInputStream())
                val plainOut = raw.getOutputStream()
                /*
                 * Plain HTTP through the mixed inbound needs no tunnel:
                 * the proxy takes the absolute URI. Everything else
                 * (HTTPS, or a SOCKS5 child) first opens a tunnel to
                 * the target, then speaks HTTP — over TLS for HTTPS —
                 * on that one connection.
                 */
                val absoluteForm = !socks && scheme == "http"
                if (!absoluteForm) {
                    if (socks) socksConnect(plainIn, plainOut, host, port)
                    else httpConnect(plainIn, plainOut, hostHeader, port)
                }
                val socket: Socket =
                    if (scheme == "https") {
                        val tls =
                            (SSLSocketFactory.getDefault() as SSLSocketFactory)
                                .createSocket(raw, host, port, true) as SSLSocket
                        tls.soTimeout = timeoutMs
                        tls.sslParameters =
                            tls.sslParameters.apply {
                                endpointIdentificationAlgorithm = "HTTPS"
                                if (host.any { it.isLetter() })
                                    serverNames = listOf(SNIHostName(host))
                            }
                        tls.startHandshake()
                        tls
                    } else raw
                val input =
                    if (socket === raw) plainIn
                    else BufferedInputStream(socket.getInputStream())
                val output = socket.getOutputStream()
                fun head(): Int {
                    val target = if (absoluteForm) "$scheme://$authority$path" else path
                    output.write(
                        (
                            "HEAD $target HTTP/1.1\r\n" +
                                "Host: $authority\r\n" +
                                "Connection: keep-alive\r\n" +
                                "Cache-Control: no-cache\r\n" +
                                "User-Agent: Veloce\r\n" +
                                "\r\n"
                            ).toByteArray(Charsets.US_ASCII)
                    )
                    output.flush()
                    return readStatus(input)
                }
                if (!warm) {
                    val code = head()
                    check(code in 200..399) { "HTTP $code" }
                    return elapsedMs(started)
                }
                /* Unified delay: first request opens everything up… */
                val first = head()
                check(first in 200..399) { "HTTP $first" }
                /* …the same request again on the same connection is
                 * the only one reported. */
                val secondStarted = System.nanoTime()
                val second = head()
                check(second in 200..399) { "HTTP $second" }
                return elapsedMs(secondStarted)
            } finally {
                deadline.cancel(false)
                cancellation?.unregister(raw)
            }
        }
    }

    private fun elapsedMs(started: Long): Int =
        ((System.nanoTime() - started) / 1_000_000).toInt().coerceAtLeast(1)

    /** Reads one response head (status line + headers), no body. */
    private fun readStatus(input: BufferedInputStream): Int {
        val head = StringBuilder()
        var matched = 0
        while (matched < 4) {
            val byte = input.read()
            check(byte >= 0) { "Connection closed" }
            head.append(byte.toChar())
            matched =
                when {
                    byte == '\r'.code && (matched == 0 || matched == 2) -> matched + 1
                    byte == '\n'.code && (matched == 1 || matched == 3) -> matched + 1
                    else -> if (byte == '\r'.code) 1 else 0
                }
            check(head.length <= 65_536) { "Response headers too large" }
        }
        val status = head.lineSequence().firstOrNull().orEmpty()
        return status.split(' ').getOrNull(1)?.toIntOrNull()
            ?: throw IllegalStateException("Bad response: ${status.take(60)}")
    }

    /** HTTP CONNECT through the mixed inbound. */
    private fun httpConnect(
        input: BufferedInputStream,
        output: OutputStream,
        hostHeader: String,
        port: Int,
    ) {
        output.write(
            (
                "CONNECT $hostHeader:$port HTTP/1.1\r\n" +
                    "Host: $hostHeader:$port\r\n" +
                    "Proxy-Connection: keep-alive\r\n" +
                    "\r\n"
                ).toByteArray(Charsets.US_ASCII)
        )
        output.flush()
        val code = readStatus(input)
        check(code in 200..299) { "Proxy CONNECT HTTP $code" }
    }

    /** SOCKS5 no-auth CONNECT, domain form so DNS stays in-tunnel. */
    private fun socksConnect(
        input: BufferedInputStream,
        output: OutputStream,
        host: String,
        port: Int,
    ) {
        output.write(byteArrayOf(0x05, 0x01, 0x00))
        output.flush()
        val greeting = readFully(input, 2)
        check(greeting[0].toInt() == 0x05 && greeting[1].toInt() == 0x00) {
            "SOCKS5 handshake failed"
        }
        val address: ByteArray =
            when {
                ':' in host ->
                    byteArrayOf(0x04) + InetAddress.getByName(host).address
                host.all { it.isDigit() || it == '.' } ->
                    byteArrayOf(0x01) + InetAddress.getByName(host).address
                else -> {
                    val name = host.toByteArray(Charsets.US_ASCII)
                    require(name.size <= 255) { "Test host too long" }
                    byteArrayOf(0x03, name.size.toByte()) + name
                }
            }
        output.write(
            byteArrayOf(0x05, 0x01, 0x00) + address +
                byteArrayOf((port shr 8).toByte(), port.toByte())
        )
        output.flush()
        val reply = readFully(input, 4)
        check(reply[0].toInt() == 0x05 && reply[1].toInt() == 0x00) {
            "SOCKS5 connect failed (${reply[1].toInt() and 0xff})"
        }
        /* Skip the bound address the reply carries. */
        val boundLength =
            when (reply[3].toInt()) {
                0x01 -> 4
                0x04 -> 16
                0x03 -> readFully(input, 1)[0].toInt() and 0xff
                else -> throw IllegalStateException("SOCKS5 bad address type")
            }
        readFully(input, boundLength + 2)
    }

    private fun readFully(input: BufferedInputStream, count: Int): ByteArray {
        val buffer = ByteArray(count)
        var read = 0
        while (read < count) {
            val chunk = input.read(buffer, read, count - read)
            check(chunk > 0) { "Connection closed" }
            read += chunk
        }
        return buffer
    }
}
