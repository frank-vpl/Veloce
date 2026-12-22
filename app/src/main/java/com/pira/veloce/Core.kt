// Hiddify core adapter: setup, gRPC settings/parse, start/stop, delay probe.
package com.pira.veloce

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import com.hiddify.core.PlatformInterface
import com.hiddify.core.SetupOptions
import com.hiddify.core.api.v2.hcommon.Empty
import com.hiddify.core.api.v2.hcommon.ResponseCode
import com.hiddify.core.api.v2.hcore.OutboundGroupList
import com.hiddify.core.api.v2.hcore.UrlTestRequest
import com.hiddify.core.api.v2.hcore.ChangeHiddifySettingsRequest
import com.hiddify.core.api.v2.hcore.CoreClient
import com.hiddify.core.api.v2.hcore.CoreStates
import com.hiddify.core.api.v2.hcore.ParseRequest
import com.hiddify.core.close as coreClose
import com.hiddify.core.CoreStoppedListener
import com.hiddify.core.clearCoreStoppedListener
import com.hiddify.core.redirectStderr
import com.hiddify.core.setCoreStoppedListener
import com.hiddify.core.setup
import com.hiddify.core.setupWithPlatform
import com.hiddify.core.start as coreStart
import com.hiddify.core.stop as coreStop
import com.squareup.wire.GrpcClient
import java.io.File
import kotlinx.coroutines.launch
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
    @Volatile private var activePlatform: PlatformInterface? = null
    @Volatile var onCoreStopped: ((String) -> Unit)? = null

    private fun options(c: Context, mode: Int, port: Int): SetupOptions {
        // Same directories hiddify-app gives the core.
        val base = c.filesDir.apply { mkdirs() }
        val work = (c.getExternalFilesDir(null) ?: File(base, "working")).apply { mkdirs() }
        val temp = c.cacheDir.apply { mkdirs() }
        val memory = ActivityManager.MemoryInfo()
        c.getSystemService(ActivityManager::class.java)?.getMemoryInfo(memory)
        return SetupOptions(
            basePath = base.absolutePath,
            workingDir = work.absolutePath,
            tempDir = temp.absolutePath,
            listen = "127.0.0.1:$port",
            secret = "",
            debug = false,
            mode = mode,
            // hiddify-app Bugs.fixAndroidStack (golang/go#68760).
            fixAndroidStack =
                Build.VERSION.SDK_INT in 24..25 || Build.VERSION.SDK_INT >= 28,
            memoryLimit = memory.totalMem / 4,
            lowMemory =
                c.getSystemService(ActivityManager::class.java)?.isLowRamDevice == true ||
                    memory.totalMem in 1 until (2560L shl 20),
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
        // The core keeps one platform interface per process; a plain front
        // setup would replace the tunnel's with null (hiddify-app does this).
        val platform = activePlatform
        if (platform != null) setupWithPlatform(options(c, 3, FRONT_PORT), platform)
        else setup(options(c, 3, FRONT_PORT))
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

    // Hiddify-style ping: ask the running core to URL-test the active
    // outbound through the tunnel and read its measured delay.
    private fun coreUrlTestDelay(): Int? {
        if (!bgReady) return null
        return runCatching {
                val c = client(BG_PORT)
                c.UrlTest().executeBlocking(UrlTestRequest(tag = "select"))
                kotlinx.coroutines.runBlocking {
                    val (send, receive) = c.OutboundsInfo().execute()
                    send.trySend(Empty())
                    var delay: Int? = null
                    kotlinx.coroutines.withTimeoutOrNull(10_000) {
                        while (delay == null) {
                            val message = receive.receive()
                            delay =
                                (message.items
                                        .flatMap { it.items }
                                        .firstOrNull { !it.is_group && it.is_selected && it.url_test_delay in 1..65534 }
                                    ?: message.items
                                        .flatMap { it.items }
                                        .firstOrNull { !it.is_group && it.url_test_delay in 1..65534 })
                                    ?.url_test_delay
                        }
                    }
                    runCatching { send.close() }
                    runCatching { receive.cancel() }
                    delay
                }
            }
            .getOrNull()
    }

    @Volatile private var testRunning = false
    @Volatile private var testCancelled = false

    // Tests serialize on their own lock, never on Core itself: startTunnel
    // is @Synchronized on Core, so a test holding that monitor made
    // connecting wait until the whole test finished.
    private val testLock = Any()

    // Connecting must never wait for a delay test: stop the test core now.
    fun stopDelayTest() {
        testCancelled = true
        runCatching { coreStop() }
        if (testRunning) runCatching { coreClose(4) }
    }

    private fun delayJson(delay: Int) =
        JSONObject()
            .put("median", delay)
            .put("success", 1)
            .put("min", delay)
            .put("max", delay)
            .toString()

    // Real delay exactly like Hiddify: the core itself URL-tests every
    // outbound (connection-test-url through each proxy) and reports
    // url_test_delay. Disconnected, the core runs in background mode with
    // TUN off, holding all tested nodes in one selector group.
    // coreStart is asynchronous: the core reports STARTING, then WAITING
    // once it is up (STARTED after a positive ping). UrlTest before that
    // fails with "service not ready" and every delay comes back -1, so
    // wait for the core like hiddify-app waits for its status stream.
    fun realDelays(
        c: Context,
        nodes: List<Node>,
        p: Policy,
        onResult: ((String, String) -> Unit)? = null,
    ): Map<String, String> {
        if (nodes.isEmpty()) return emptyMap()
        if (bgReady) {
            val delay = coreUrlTestDelay() ?: return nodes.associate { it.id to
                JSONObject().put("reason", "Failed").toString() }
            return nodes.associate { it.id to delayJson(delay) }
        }
        synchronized(testLock) {
            if (bgReady) return realDelays(c, nodes, p)
            testCancelled = false
            val outbounds = JSONArray()
            val endpoints = JSONArray()
            val tags = JSONArray()
            for (node in nodes) {
                val wrapped = JSONObject(node.outbound)
                val ep = wrapped.optJSONObject("_endpoint")
                if (ep != null) endpoints.put(JSONObject(ep.toString()).put("tag", node.id))
                else {
                    val out = wrapped.optJSONObject("_out") ?: wrapped
                    outbounds.put(JSONObject(out.toString()).put("tag", node.id))
                }
                tags.put(node.id)
            }
            outbounds.put(
                JSONObject()
                    .put("type", "selector")
                    .put("tag", "select")
                    .put("outbounds", tags)
                    .put("default", nodes.first().id)
            )
            val config = JSONObject().put("outbounds", outbounds)
            if (endpoints.length() > 0) config.put("endpoints", endpoints)
            val delays = mutableMapOf<String, Int>()
            val errors = mutableMapOf<String, String>()
            var failure: String? = null
            try {
                // hiddify-app sends the settings to the front core as well.
                runCatching {
                    ensureFront(c)
                    client(FRONT_PORT)
                        .ChangeHiddifySettings()
                        .executeBlocking(
                            ChangeHiddifySettingsRequest(
                                hiddify_settings_json = settingsJson(p, tun = false)
                            )
                        )
                }
                setupWithPlatform(options(c, 4, BG_PORT), TestPlatform(c.applicationContext))
                val reply =
                    client(BG_PORT)
                        .ChangeHiddifySettings()
                        .executeBlocking(
                            ChangeHiddifySettingsRequest(
                                hiddify_settings_json = settingsJson(p, tun = false)
                            )
                        )
                check(reply.message.isBlank()) { reply.message }
                coreStart("", config.toString())
                testRunning = true
                val client = client(BG_PORT)
                // The core first runs its own monitoring cycle over every
                // node (10 workers, up to ~10 s each); with 48 nodes that
                // outlasts a fixed wait and UrlTest then fails with
                // "service not ready". Retry until the core accepts it,
                // exactly as long as the nodes can take.
                val readyDeadline =
                    System.currentTimeMillis() +
                        (30 + (nodes.size + 9) / 10 * 12) * 1000L
                while (true) {
                    try {
                        client
                            .UrlTest()
                            .executeBlocking(
                                UrlTestRequest(tag = "select", tags = nodes.map { it.id })
                            )
                        break
                    } catch (e: Exception) {
                        val msg = e.message.orEmpty()
                        if (!msg.contains("service not ready") ||
                            testCancelled ||
                            System.currentTimeMillis() > readyDeadline) throw e
                        Thread.sleep(500)
                    }
                }
                // Full list, not MainOutboundsInfo: the main list carries
                // only each group's selected proxy (select -> lowest ->
                // one node), so every other tested node never reported a
                // delay and read Failed. hiddify-app reads the full
                // OutboundsInfo for its proxies page.
                val wanted = nodes.map { it.id }.toSet()
                kotlinx.coroutines.runBlocking {
                    val (send, receive) = client.OutboundsInfo().execute()
                    send.trySend(Empty())
                    // hiddify-app just listens to the stream. Never put a
                    // timeout on Wire's receive(): cancelling it cancels
                    // the whole gRPC stream, and core updates are sparse
                    // (seconds apart for slow nodes), so a 500 ms timeout
                    // killed the stream before any result arrived and the
                    // test sat in Testing until the deadline. Collect into
                    // our own channel; timing out on that is harmless.
                    val inbox =
                        kotlinx.coroutines.channels.Channel<OutboundGroupList>(
                            kotlinx.coroutines.channels.Channel.UNLIMITED
                        )
                    val collector =
                        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                            runCatching {
                                while (true) inbox.trySend(receive.receive())
                            }
                        }
                    // Monitoring tests 10 at a time with a 10 s deadline
                    // each; scale the wait with the node count. At 4 s it
                    // reports an interim 65535 ("unavailable for now", no
                    // error yet) — recording that as final made every slow
                    // VLESS node read Failed before its real result landed.
                    val deadline =
                        System.currentTimeMillis() +
                            (p.probeTimeout + 12 + (nodes.size + 9) / 10 * 12) * 1000L
                    while (!testCancelled &&
                        delays.keys.containsAll(wanted).not() &&
                        System.currentTimeMillis() < deadline) {
                        val message =
                            kotlinx.coroutines.withTimeoutOrNull(500) {
                                runCatching { inbox.receive() }.getOrNull()
                            } ?: continue
                        for (item in message.items.flatMap { it.items }) {
                            if (item.tag !in wanted) continue
                            val d = item.url_test_delay
                            when {
                                d in 1..65534 -> {
                                    if (delays[item.tag] != d) {
                                        delays[item.tag] = d
                                        errors.remove(item.tag)
                                        onResult?.invoke(item.tag, delayJson(d))
                                    }
                                }
                                d >= 65535 && item.error.isNotBlank() -> {
                                    if (delays[item.tag] != d) {
                                        delays[item.tag] = d
                                        errors[item.tag] = item.error
                                        onResult?.invoke(
                                            item.tag,
                                            JSONObject()
                                                .put("reason", item.error.take(90))
                                                .toString(),
                                        )
                                    }
                                }
                                d < 0 && item.error.isNotBlank() -> {
                                    delays[item.tag] = d
                                    errors[item.tag] = item.error
                                }
                            }
                        }
                    }
                    collector.cancel()
                    runCatching { send.close() }
                    runCatching { receive.cancel() }
                }
            } catch (e: Exception) {
                // Surface the real error instead of a silent Failed.
                failure = e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName
            } finally {
                testRunning = false
                runCatching { coreStop() }
                runCatching { coreClose(4) }
            }
            return nodes.associate { node ->
                val delay = delays[node.id]
                node.id to
                    if (delay != null && delay in 1..65534) delayJson(delay)
                    else
                        JSONObject()
                            .put(
                                "reason",
                                (errors[node.id] ?: failure ?: "Failed").take(90),
                            )
                            .toString()
            }
        }
    }

    fun settingsJson(p: Policy, tun: Boolean = true): String =
        JSONObject()
            .put("enable-tun", tun)
            .put("log-level", p.logLevel)
            .put("remote-dns-address", p.dns)
            .put("remote-dns-domain-strategy", "")
            .put(
                "direct-dns-address",
                (if (p.dnsDirect) p.dns else p.bootstrap).let {
                    if ("://" in it) it else "udp://$it"
                },
            )
            .put("direct-dns-domain-strategy", "")
            .put("enable-fake-dns", p.fakeDns)
            .put("independent-dns-cache", !p.noCache)
            .put("enable-mixed-port", tun)
            .put("mixed-port", 12334)
            .put("enable-ntp", true)
            .put("find-process", true)
            .put("ipv6-mode", p.strategy)
            .put("mtu", p.mtu)
            .put("strict-route", true)
            .put("tun-implementation", if (p.stack == "mixed") "sing15" else p.stack)
            .put("bypass-lan", p.bypassLan)
            .put("block-quic", true)
            .put("resolve-destination", true)
            .put("region", if (p.iran == "off") "other" else p.region)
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
        // Hiddify's profile config always has the "select" selector group;
        // UrlTest("select") and OutboundsInfo report through it.
        val select =
            JSONObject()
                .put("type", "selector")
                .put("tag", "select")
                .put("outbounds", JSONArray().put("proxy"))
                .put("default", "proxy")
        wrapped.optJSONObject("_endpoint")?.let {
            config.put("endpoints", JSONArray().put(it.put("tag", "proxy")))
            config.put("outbounds", JSONArray().put(select))
        }
            ?: run {
                val out = wrapped.optJSONObject("_out") ?: wrapped
                config.put(
                    "outbounds",
                    JSONArray().put(out.put("tag", "proxy")).put(select),
                )
            }
        return config.toString()
    }

    @Synchronized
    fun startTunnel(c: Context, platform: PlatformInterface, p: Policy, node: Node) {
        // hiddify-app sets the background core up on every connect.
        System.setProperty("GODEBUG", "efence=1,stacktraceback=2")
        System.setProperty("GOGC", "off")
        activePlatform = platform
        setupWithPlatform(options(c, 4, BG_PORT), platform)
        runCatching {
            redirectStderr(File(c.getExternalFilesDir(null) ?: c.filesDir, "stderr.log").path)
        }
        setCoreStoppedListener(
            object : CoreStoppedListener {
                override fun onCoreStopped(messageType: Int, message: String) {
                    onCoreStopped?.invoke(message)
                }
            }
        )
        bgReady = true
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
        activePlatform = null
        runCatching { clearCoreStoppedListener() }
        runCatching { coreStop() }
        if (bgReady) {
            runCatching { coreClose(4) }
            bgReady = false
        }
    }
}


// Platform for the disconnected delay-test core: no TUN, but the core gets
// the local DNS transport and interface monitor, exactly like hiddify-app's
// background core. Without it, server domains resolve through filtered
// foreign DNS and every URL test fails with -1.
private class TestPlatform(override val appContext: Context) : CorePlatform {
    override fun autoDetectInterfaceControl(fd: Int) {}

    override fun sendNotification(notification: com.hiddify.core.Notification) {}

    override fun cancelNotification(identifier: String, typeID: Int) {}

    override fun openTun(options: com.hiddify.core.TunOptions): Int =
        error("delay test core has no TUN")
}
