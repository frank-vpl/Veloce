/**
 * Unit tests for the unified real-delay probe: a fake local proxy
 * answers HEAD requests on one connection, slowly the first time
 * and fast the second, and the reported delay must be the second
 * request only — the Hiddify unified-delay meaning.
 */
package com.pira.veloce

import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread
import org.junit.Assert.*
import org.junit.Test

class DelayProbeTest {
    /**
     * Runs [handler] for the first accepted connection on an
     * ephemeral loopback port and returns that port.
     */
    private fun serve(handler: (Socket) -> Unit): Int {
        val server = ServerSocket(0)
        thread(isDaemon = true) {
            server.use { handler(it.accept()) }
        }
        return server.localPort
    }

    /** Reads one request head and returns its request line. */
    private fun readRequest(reader: BufferedReader): String {
        val line = reader.readLine() ?: throw AssertionError("no request")
        while (true) {
            val header = reader.readLine()
            if (header.isNullOrEmpty()) break
        }
        return line
    }

    @Test
    fun warmReportsOnlySecondRequestOnSameConnection() {
        val requests = mutableListOf<String>()
        var connections = 0
        val port = serve { socket ->
            connections++
            val reader =
                BufferedReader(InputStreamReader(socket.getInputStream()))
            val output = socket.getOutputStream()
            /* First request: slow, like a cold tunnel handshake. */
            requests += readRequest(reader)
            Thread.sleep(400)
            output.write(
                "HTTP/1.1 200 OK\r\nContent-Length: 0\r\n\r\n"
                    .toByteArray()
            )
            output.flush()
            /* Second request on the same connection: fast. */
            requests += readRequest(reader)
            output.write(
                "HTTP/1.1 200 OK\r\nContent-Length: 0\r\n\r\n"
                    .toByteArray()
            )
            output.flush()
            Thread.sleep(100)
        }
        val delay =
            DelayProbe.measure(
                "http://captive.apple.com/hotspot-detect.html",
                socks = false,
                proxyPort = port,
                timeoutMs = 5_000,
                warm = true,
            )
        assertTrue("delay $delay should exclude the slow first request", delay < 300)
        assertEquals(1, connections)
        assertEquals(2, requests.size)
        assertTrue(requests.all { it.startsWith("HEAD http://captive.apple.com/") })
    }

    @Test
    fun warmFailsWhenFirstRequestFails() {
        val port = serve { socket ->
            val reader =
                BufferedReader(InputStreamReader(socket.getInputStream()))
            readRequest(reader)
            socket.getOutputStream().apply {
                write("HTTP/1.1 502 Bad Gateway\r\nContent-Length: 0\r\n\r\n".toByteArray())
                flush()
            }
            Thread.sleep(100)
        }
        try {
            DelayProbe.measure(
                "http://captive.apple.com/hotspot-detect.html",
                socks = false,
                proxyPort = port,
                timeoutMs = 5_000,
                warm = true,
            )
            fail("first-request failure must fail the test")
        } catch (expected: IllegalStateException) {
            assertTrue(expected.message.orEmpty().contains("502"))
        }
    }

    @Test
    fun socksWarmUsesDomainConnectAndSameConnection() {
        val requests = mutableListOf<String>()
        var connectHost = ""
        val port = serve { socket ->
            val input = socket.getInputStream()
            val output = socket.getOutputStream()
            /* Greeting: VER, NMETHODS, METHODS… */
            val greeting = ByteArray(3)
            var read = 0
            while (read < 3) read += input.read(greeting, read, 3 - read)
            output.write(byteArrayOf(0x05, 0x00))
            output.flush()
            /* CONNECT with a domain address. */
            val head = ByteArray(4)
            read = 0
            while (read < 4) read += input.read(head, read, 4 - read)
            assertEquals(0x03, head[3].toInt())
            val nameLength = input.read()
            val name = ByteArray(nameLength)
            read = 0
            while (read < nameLength)
                read += input.read(name, read, nameLength - read)
            connectHost = String(name)
            input.read(); input.read() /* port */
            output.write(
                byteArrayOf(0x05, 0x00, 0x00, 0x01, 127, 0, 0, 1, 0, 80)
            )
            output.flush()
            val reader = BufferedReader(InputStreamReader(input))
            repeat(2) {
                requests += readRequest(reader)
                if (it == 0) Thread.sleep(400)
                output.write(
                    "HTTP/1.1 204 No Content\r\nContent-Length: 0\r\n\r\n"
                        .toByteArray()
                )
                output.flush()
            }
            Thread.sleep(100)
        }
        val delay =
            DelayProbe.measure(
                "http://captive.apple.com/hotspot-detect.html",
                socks = true,
                proxyPort = port,
                timeoutMs = 5_000,
                warm = true,
            )
        assertTrue("delay $delay should exclude the slow first request", delay < 300)
        assertEquals("captive.apple.com", connectHost)
        assertEquals(2, requests.size)
        assertTrue(
            requests.all { it == "HEAD /hotspot-detect.html HTTP/1.1" }
        )
    }

    @Test
    fun fullProbeTimeoutCoversBothRequests() {
        val port = serve { socket ->
            socket.use { peer ->
                val reader = BufferedReader(InputStreamReader(peer.getInputStream()))
                repeat(2) {
                    readRequest(reader)
                    // Both reads individually fit the timeout, but the
                    // entire two-request operation must not exceed it.
                    Thread.sleep(350)
                    runCatching {
                        peer.getOutputStream().write(
                            "HTTP/1.1 200 OK\r\nContent-Length: 0\r\n\r\n".toByteArray()
                        )
                        peer.getOutputStream().flush()
                    }
                }
            }
        }
        try {
            DelayProbe.measure("http://example.test/", false, port, 500, true)
            fail("the whole probe must time out")
        } catch (_: java.io.IOException) {
            // Expected: the timer closes the underlying socket.
        }
    }

    @Test
    fun explicitSourceAddressReachesLocalProxy() {
        val source = ParallelDelayRunner.sourceAddress(1)
        val actual = java.util.concurrent.atomic.AtomicReference<String>()
        val port = serve { socket ->
            socket.use { peer ->
                actual.set(peer.inetAddress.hostAddress)
                val reader = BufferedReader(InputStreamReader(peer.getInputStream()))
                readRequest(reader)
                peer.getOutputStream().apply {
                    write("HTTP/1.1 204 No Content\r\n\r\n".toByteArray())
                    flush()
                }
            }
        }
        assertTrue(
            DelayProbe.measure("http://example.test/", false, port, 2_000, false,
                sourceAddress = source) > 0
        )
        assertEquals(source, actual.get())
    }

}
