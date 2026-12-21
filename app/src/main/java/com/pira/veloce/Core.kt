// Hiddify core adapter: setup, gRPC settings/parse, start/stop, delay probe.
package com.pira.veloce

import android.content.Context
import com.hiddify.core.PlatformInterface
import com.hiddify.core.SetupOptions
import com.hiddify.core.api.v2.hcommon.ResponseCode
import com.hiddify.core.api.v2.hcore.ChangeHiddifySettingsRequest
import com.hiddify.core.api.v2.hcore.CoreClient
import com.hiddify.core.api.v2.hcore.ParseRequest
import com.hiddify.core.close as coreClose
import com.hiddify.core.setup
import com.hiddify.core.setupWithPlatform
import com.hiddify.core.start as coreStart
import com.hiddify.core.stop as coreStop
import com.squareup.wire.GrpcClient
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.Protocol
import org.json.JSONArray
import org.json.JSONObject

object Core {
    const val VERSION = "6.1.1"
    private const val FRONT_PORT = 17078
    private const val BG_PORT = 17079
    @Volatile private var frontReady = false
    @Volatile private var bgReady = false

    private fun options(c: Context, mode: Int, port: Int): SetupOptions {
        val base = File(c.noBackupFilesDir, "hiddify").apply { mkdirs() }
        val work = File(base, "working").apply { mkdirs() }
        val temp = File(c.cacheDir, "hiddify").apply { mkdirs() }
        return SetupOptions(
            basePath = base.absolutePath,
            workingDir = work.absolutePath,
            tempDir = temp.absolutePath,
            listen = "127.0.0.1:$port",
            secret = "",
            debug = false,
            mode = mode,
            fixAndroidStack = false,
            memoryLimit = 0,
            lowMemory = false,
            appVersion = BuildConfig.VERSION_CODE.toString(),
            appMarketingVersion = BuildConfig.VERSION_NAME,
        )
    }

    private fun client(port: Int): CoreClient {
        val http =
            OkHttpClient.Builder()
                .protocols(listOf(Protocol.H2_PRIOR_KNOWLEDGE))
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .writeTimeout(10, TimeUnit.SECONDS)
                .build()
        return GrpcClient.Builder()
            .client(http)
            .baseUrl("http://127.0.0.1:$port")
            .build()
            .create(CoreClient::class)
    }

    @Synchronized
    fun ensureFront(c: Context) {
        if (frontReady) return
        setup(options(c, 3, FRONT_PORT))
        frontReady = true
    }

    fun coreVersion(c: Context): String {
        ensureFront(c)
        return VERSION
    }

    private fun parse(c: Context, content: String): JSONObject {
        ensureFront(c)
        val reply =
            client(FRONT_PORT)
                .Parse()
                .executeBlocking(ParseRequest(content = content))
        check(reply.response_code == ResponseCode.OK) {
            reply.message.ifBlank { "parse failed" }
        }
        return JSONObject(reply.content)
    }

    private fun nodeOf(out: JSONObject, endpoint: Boolean): Node? {
        val type = out.optString("type")
        if (type in setOf("", "selector", "urltest", "direct", "block", "dns")) return null
        val name = out.optString("tag").ifBlank { type }
        val server =
            out.optString("server").ifBlank {
                out.optJSONArray("peers")?.optJSONObject(0)?.optString("address").orEmpty()
            }
        val port =
            out.optInt("server_port").takeIf { it > 0 }
                ?: out.optJSONArray("peers")?.optJSONObject(0)?.optInt("port") ?: 0
        val wrapped =
            if (endpoint) JSONObject().put("_endpoint", out) else JSONObject().put("_out", out)
        val id =
            MessageDigest.getInstance("SHA-256")
                .digest(wrapped.toString().toByteArray())
                .joinToString("") { "%02x".format(it) }
                .take(24)
        return Node(id, name, type, server, port, wrapped.toString())
    }

    fun parseFeed(c: Context, text: String): String {
        val config = parse(c, text)
        val nodes = mutableListOf<Node>()
        var skipped = 0
        val seen = mutableSetOf<String>()
        var repeated = 0
        fun collect(key: String, endpoint: Boolean) {
            val arr = config.optJSONArray(key) ?: return
            for (i in 0 until arr.length()) {
                val node = arr.optJSONObject(i)?.let { nodeOf(it, endpoint) }
                if (node == null) skipped++
                else if (!seen.add(node.id)) repeated++
                else nodes += node
            }
        }
        collect("outbounds", false)
        collect("endpoints", true)
        check(nodes.isNotEmpty()) { "no compatible servers" }
        return JSONObject()
            .put("Nodes", JSONArray(nodes.map { it.json() }))
            .put("Skipped", skipped)
            .put("Repeated", repeated)
            .toString()
    }

    fun manualNode(c: Context, raw: String, kind: String, title: String): String {
        val value = JSONObject(raw)
        val config =
            when (kind) {
                "config" -> value
                "endpoint" -> JSONObject().put("endpoints", JSONArray().put(value))
                else -> JSONObject().put("outbounds", JSONArray().put(value))
            }
        val parsed = parse(c, config.toString())
        val node =
            listOf("outbounds" to false, "endpoints" to true).firstNotNullOfOrNull { (key, ep) ->
                parsed.optJSONArray(key)?.let { arr ->
                    (0 until arr.length()).firstNotNullOfOrNull { i ->
                        arr.optJSONObject(i)?.let { nodeOf(it, ep) }
                    }
                }
            } ?: error("invalid configuration")
        val named = if (title.isBlank()) node else node.copy(name = title)
        return named.json().toString()
    }

    fun validatePolicy(raw: String) {
        val p = Policy.read(JSONObject(raw))
        require(p.mtu in 576..9000) { "MTU out of range" }
        require(p.dns.isNotBlank()) { "DNS required" }
        require(p.probeTimeout in 1..60) { "probe timeout out of range" }
    }

    fun realDelay(rawNode: String, rawPolicy: String): String {
        val out = JSONObject(rawNode)
        val inner = out.optJSONObject("_out") ?: out.optJSONObject("_endpoint") ?: out
        val host = inner.optString("server")
        val port = inner.optInt("server_port")
        if (host.isBlank() || port !in 1..65535)
            return JSONObject().put("reason", "No address").toString()
        val timeout = Policy.read(JSONObject(rawPolicy)).probeTimeout * 1000
        val samples = mutableListOf<Long>()
        repeat(3) {
            runCatching {
                val started = System.nanoTime()
                Socket().use { it.connect(InetSocketAddress(host, port), timeout) }
                samples += (System.nanoTime() - started) / 1_000_000
            }
        }
        if (samples.isEmpty()) return JSONObject().put("reason", "Unreachable").toString()
        samples.sort()
        return JSONObject()
            .put("median", samples[samples.size / 2].toInt())
            .put("success", samples.size)
            .put("min", samples.first().toInt())
            .put("max", samples.last().toInt())
            .toString()
    }

    fun settingsJson(p: Policy): String =
        JSONObject()
            .put("enable-tun", true)
            .put("log-level", p.logLevel)
            .put("remote-dns-address", p.dns)
            .put("remote-dns-domain-strategy", p.strategy)
            .put("direct-dns-address", if (p.dnsDirect) p.dns else "udp://" + p.bootstrap)
            .put("enable-fake-dns", p.fakeDns)
            .put("independent-dns-cache", !p.noCache)
            .put("ipv6-mode", p.strategy)
            .put("mtu", p.mtu)
            .put("strict-route", true)
            .put("tun-implementation", p.stack)
            .put("bypass-lan", p.bypassLan)
            .put("block-quic", true)
            .put("resolve-destination", true)
            .put("region", if (p.iran == "off") "other" else "ir")
            .put("connection-test-url", p.probeUrl)
            .put(
                "mux",
                JSONObject()
                    .put("enable", p.mux != "off")
                    .put("protocol", if (p.mux == "off") "h2mux" else p.mux)
                    .put("max-streams", p.muxStreams)
                    .put("padding", p.muxPadding),
            )
            .put(
                "tls-tricks",
                JSONObject()
                    .put("enable-fragment", p.fragment != "off")
                    .put("enable-padding", p.fragment == "padding"),
            )
            .apply {
                if (p.shareLan) {
                    put("allow-connection-from-lan", true)
                    put("lan-sharing-port", p.lanPort)
                    put("lan-sharing-password", p.lanPassword)
                }
            }
            .toString()

    fun configContent(node: Node): String {
        val wrapped = JSONObject(node.outbound)
        wrapped.optJSONObject("_config")?.let { return it.toString() }
        val config = JSONObject()
        wrapped.optJSONObject("_endpoint")?.let {
            config.put("endpoints", JSONArray().put(it.put("tag", "proxy")))
        }
            ?: run {
                val out = wrapped.optJSONObject("_out") ?: wrapped
                config.put("outbounds", JSONArray().put(out.put("tag", "proxy")))
            }
        return config.toString()
    }

    @Synchronized
    fun startTunnel(c: Context, platform: PlatformInterface, p: Policy, node: Node) {
        if (!bgReady) {
            setupWithPlatform(options(c, 4, BG_PORT), platform)
            bgReady = true
        }
        val reply =
            client(BG_PORT)
                .ChangeHiddifySettings()
                .executeBlocking(
                    ChangeHiddifySettingsRequest(hiddify_settings_json = settingsJson(p))
                )
        check(reply.message.isBlank()) { reply.message }
        coreStart("", configContent(node))
    }

    @Synchronized
    fun stopTunnel() {
        runCatching { coreStop() }
        if (bgReady) {
            runCatching { coreClose(4) }
            bgReady = false
        }
    }
}
