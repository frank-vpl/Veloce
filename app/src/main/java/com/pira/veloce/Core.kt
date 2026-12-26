/**
 * Hiddify (x-ray, sing-box) core adapter: setup, gRPC settings/parse,
 * start/stop and the delay probes. Everything that talks to the
 * bundled core goes through here.
 */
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
import com.hiddify.core.api.v2.hcore.StartRequest
import com.hiddify.core.api.v2.hcore.ParseRequest
import com.hiddify.core.api.v2.hcore.SelectOutboundRequest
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
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import kotlinx.coroutines.launch
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.Protocol
import org.json.JSONArray
import org.json.JSONObject

/** The Hiddify (x-ray, sing-box) core adapter (see the file header). */
object Core {
    const val VERSION = "6.2.1"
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

    private fun client(port: Int, callTimeoutMs: Long = 0): CoreClient {
        val http =
            OkHttpClient.Builder()
                .protocols(listOf(Protocol.H2_PRIOR_KNOWLEDGE))
                .connectTimeout(10, TimeUnit.SECONDS)
                .callTimeout(callTimeoutMs, TimeUnit.MILLISECONDS)
                .readTimeout(0, TimeUnit.SECONDS) // streams stay open; deadlines are ours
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
        /**
         * The core keeps one platform interface per process; a plain front
         * setup would replace the tunnel's with null (hiddify-app does this).
         */
        synchronized(testCoreLifecycle) {
            val platform = activePlatform ?: if (warmKey != null)
                TestPlatform(c.applicationContext) else null
            if (platform != null) setupWithPlatform(options(c, 3, FRONT_PORT), platform)
            else setup(options(c, 3, FRONT_PORT))
            frontReady = true
        }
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

    /**
     * Outbounds can depend on other outbounds/endpoints (detour chains)
     * and on DNS servers (domain_resolver). Rebuilding a config from the
     * node alone used to drop those, breaking chained profiles. Keep the
     * referenced pieces with the node so every config rebuild includes
     * them under their original tags.
     */
    private fun dependencies(config: JSONObject, root: JSONObject): JSONObject? {
        val byTag = mutableMapOf<String, Pair<JSONObject, Boolean>>()
        for ((key, ep) in listOf("outbounds" to false, "endpoints" to true)) {
            val arr = config.optJSONArray(key) ?: continue
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val tag = o.optString("tag")
                if (tag.isNotBlank()) byTag[tag] = o to ep
            }
        }
        val dnsByTag = mutableMapOf<String, JSONObject>()
        config.optJSONObject("dns")?.optJSONArray("servers")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val tag = o.optString("tag")
                if (tag.isNotBlank()) dnsByTag[tag] = o
            }
        }
        val outDeps = JSONArray()
        val epDeps = JSONArray()
        val dnsDeps = JSONArray()
        val seen = mutableSetOf<String>()
        fun visit(o: JSONObject) {
            for (field in listOf("detour", "domain_resolver")) {
                val ref = o.opt(field)
                val tag =
                    when (ref) {
                        is String -> ref
                        is JSONObject -> ref.optString("server")
                        else -> ""
                    }
                if (tag.isBlank() || !seen.add(tag)) continue
                byTag[tag]?.let { (dep, ep) ->
                    if (ep) epDeps.put(JSONObject(dep.toString()))
                    else outDeps.put(JSONObject(dep.toString()))
                    visit(dep)
                }
                dnsByTag[tag]?.let { dep ->
                    dnsDeps.put(JSONObject(dep.toString()))
                    visit(dep)
                }
            }
        }
        visit(root)
        /**
         * DNS servers may detour through this node itself (WireGuard .conf
         * DNS); they belong to the node even though the node does not
         * reference them by tag.
         */
        val rootTag = root.optString("tag")
        if (rootTag.isNotBlank())
            for ((tag, dep) in dnsByTag)
                if (dep.optString("detour") == rootTag && seen.add(tag))
                    dnsDeps.put(JSONObject(dep.toString()))
        if (outDeps.length() == 0 && epDeps.length() == 0 && dnsDeps.length() == 0) return null
        return JSONObject()
            .put("outbounds", outDeps)
            .put("endpoints", epDeps)
            .put("dns", dnsDeps)
    }

    private fun nodeOf(out: JSONObject, endpoint: Boolean, config: JSONObject? = null): Node? {
        val type = out.optString("type")
        if (type in setOf("", "selector", "urltest", "direct", "block", "dns")) return null
        // The core uniquifies duplicate tags as `Name § 2`; the
        // marker is stripped so duplicates show the identical
        // name with no number. The tag inside the stored
        // outbound is left alone (dependencies reference it), and
        // the id below hashes that outbound, so neither changes.
        val name = displayNodeName(out.optString("tag").ifBlank { type })
        val rawServer =
            out.optString("server").ifBlank {
                /*
                 * Tailscale has no server: show the exit node, node
                 * hostname or control host so the row is not blank.
                 */
                if (type == "tailscale")
                    out.optString("exit_node").ifBlank { out.optString("hostname") }
                        .ifBlank {
                            out.optString("control_url")
                                .substringAfter("://").substringBefore('/')
                        }
                        .ifBlank { "tailnet" }
                else ""
            }.ifBlank {
                out.optJSONArray("servers")?.optJSONObject(0)?.optString("server").orEmpty()
            }.ifBlank {
                out.optJSONArray("peers")?.optJSONObject(0)?.optString("address").orEmpty()
            }.ifBlank {
                /*
                 * DNS tunnels, GooseRelay, Call and WARP have no
                 * server field: show their tunnel domain, Google
                 * host, call host or mode so the row is not blank.
                 */
                out.optString("domain")
                    .ifBlank { out.optJSONArray("domains")?.optString(0).orEmpty() }
                    .ifBlank { out.optString("google_host") }
                    .ifBlank {
                        out.optString("join_link")
                            .substringAfter("://").substringBefore('/')
                    }
                    .ifBlank {
                        if (type in setOf("warp", "masque")) "Cloudflare WARP" else ""
                    }
            }
        /**
         * OpenConnect servers are HTTPS URLs; keep the bare host for
         * display and delay tests.
         */
        val server =
            if (type == "openconnect") {
                val authority = rawServer.substringAfter("://").substringBefore('/')
                if (authority.startsWith("["))
                    authority.substringAfter('[').substringBefore(']')
                else authority.substringBefore(':')
            } else rawServer
        val port =
            out.optInt("server_port").takeIf { it > 0 }
                ?: out.optJSONArray("servers")?.optJSONObject(0)?.optInt("server_port")
                    ?.takeIf { it > 0 }
                ?: out.optJSONArray("peers")?.optJSONObject(0)?.optInt("port")
                ?: if (type in VpnProfiles.KINDS) {
                    // Explicit port in an OpenConnect URL wins.
                    val urlPort =
                        rawServer.substringAfter("://").substringBefore('/')
                            .substringAfterLast(':', "").toIntOrNull()
                    urlPort?.takeIf { it in 1..65535 } ?: VpnProfiles.defaultPort(type)
                } else 0
        val wrapped =
            if (endpoint) JSONObject().put("_endpoint", out) else JSONObject().put("_out", out)
        if (config != null) dependencies(config, out)?.let { wrapped.put("_deps", it) }
        val id =
            MessageDigest.getInstance("SHA-256")
                .digest(wrapped.toString().toByteArray())
                .joinToString("") { "%02x".format(it) }
                .take(24)
        return Node(id, name, type, server, port, wrapped.toString())
    }

    fun parseFeed(c: Context, text: String, name: String = ""): String {
        /*
         * Native Aether JSON is kept local: the core parser knows
         * nothing about type=aether profiles.
         */
        Aether.nativeNodes(text)?.let { nodes ->
            return JSONObject()
                .put("Aether", true)
                .put("Nodes", JSONArray(cleanNodeNames(nodes).map { it.json() }))
                .put("Skipped", 0)
                .put("Repeated", 0)
                .toString()
        }
        val wireGuard = WireGuardConf.isWireGuard(text)
        val amnezia = wireGuard && WireGuardConf.isAmneziaWG(text)
        /**
         * OpenVPN .ovpn, strongSwan .sswan, Apple .mobileconfig and
         * AnyConnect XML profiles are converted locally to sing-box
         * endpoints (by content, whatever the file extension was) and
         * then validated by the core parser like everything else.
         */
        val vpnConfig = if (wireGuard) null else VpnProfiles.convert(text, name)
        val config =
            if (vpnConfig != null) parse(c, vpnConfig)
            else if (!wireGuard) parse(c, text)
            else {
                val converted = WireGuardConf.convert(text, name)
                val parsed =
                    try {
                        parse(c, converted)
                    } catch (_: Exception) {
                        /*
                         * Retry without DNS if the core parser rejects the
                         * DNS servers; they are re-attached below either way.
                         */
                        parse(c, WireGuardConf.convert(text, name, includeDns = false))
                    }
                val dns = JSONObject(converted).optJSONObject("dns")
                if (dns != null && parsed.optJSONObject("dns")?.optJSONArray("servers") == null)
                    parsed.put("dns", dns)
                parsed
            }
        val nodes = mutableListOf<Node>()
        var skipped = 0
        val seen = mutableSetOf<String>()
        var repeated = 0
        fun collect(key: String, endpoint: Boolean) {
            val arr = config.optJSONArray(key) ?: return
            for (i in 0 until arr.length()) {
                val node = arr.optJSONObject(i)?.let { nodeOf(it, endpoint, config) }
                if (node == null) skipped++
                else if (!seen.add(node.id)) repeated++
                else nodes += node
            }
        }
        collect("outbounds", false)
        collect("endpoints", true)
        check(nodes.isNotEmpty()) { "no compatible servers" }
        return JSONObject()
            .put("WireGuard", wireGuard && !amnezia)
            .put("AmneziaWG", amnezia)
            .put(
                "VpnKind",
                if (vpnConfig != null)
                    config.optJSONArray("endpoints")?.optJSONObject(0)?.optString("type")
                        .orEmpty()
                else "",
            )
            // Duplicate names in one import keep the identical
            // name for display — no numbering is added.
            .put("Nodes", JSONArray(cleanNodeNames(nodes).map { it.json() }))
            .put("Skipped", skipped)
            .put("Repeated", repeated)
            .toString()
    }

    fun manualNode(c: Context, raw: String, kind: String, title: String): String {
        val value = JSONObject(raw)
        if (kind != "endpoint" && value.optString("type") == "psiphon" &&
            value.optJSONObject("psiphon") != null
        ) {
            val settings = PsiphonSettings.read(value)
            val problem = Psiphon.error(settings)
            check(problem.isEmpty()) { problem }
            return Psiphon.node(
                    title.ifBlank { value.optString("tag") },
                    settings,
                    Psiphon.idOf(value),
                )
                .json()
                .toString()
        }
        if (kind != "endpoint" && value.optString("type") == "tor" &&
            value.optJSONObject("tor") != null
        ) {
            val settings = TorSettings.read(value)
            val problem = Tor.error(settings)
            check(problem.isEmpty()) { problem }
            return Tor.node(
                    title.ifBlank { value.optString("tag") },
                    settings,
                    Tor.idOf(value),
                )
                .json()
                .toString()
        }
        if (kind != "endpoint" && value.optString("type") == "aether") {
            check(value.optJSONObject("aether") != null) { "Invalid Aether profile" }
            val settings = AetherSettings.read(value)
            val problem = Aether.error(settings)
            check(problem.isEmpty()) { problem }
            return Aether.node(
                    title.ifBlank { value.optString("tag") },
                    settings,
                    Aether.idOf(value),
                )
                .json()
                .toString()
        }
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
                        arr.optJSONObject(i)?.let { nodeOf(it, ep, parsed) }
                    }
                }
            } ?: error("invalid configuration")
        val named = if (title.isBlank()) node else node.copy(name = title)
        return named.json().toString()
    }

    /**
     * Psiphon-after-server runs on the core's own psiphon outbound;
     * ask the core parser before saving so an unsupported core fails
     * here with a clear message instead of at connect time.
     */
    fun validatePsiphonOutbound(c: Context, settings: PsiphonSettings) {
        val config =
            JSONObject()
                .put(
                    "outbounds",
                    JSONArray()
                        .put(JSONObject().put("type", "direct").put("tag", "partner"))
                        .put(Psiphon.outbound(settings, "psiphon", "partner")),
                )
        try {
            parse(c, config.toString())
        } catch (e: Exception) {
            error(
                "Psiphon after server needs the Hiddify (x-ray, sing-box) core's Psiphon outbound, which this core rejected: " +
                    (e.message ?: "unsupported")
            )
        }
    }

    /**
     * Tor runs from the bundled binary via the core's tor outbound;
     * ask the core parser before saving so an unsupported core
     * fails here with a clear message instead of at connect time.
     * Validation goes through withTorBinary, exactly like a real
     * start, so executable_path, data_directory and the GeoIP
     * country databases are present in the checked config too.
     */
    fun validateTorOutbound(c: Context, settings: TorSettings) {
        check(
            java.io.File(c.applicationInfo.nativeLibraryDir, "libtor.so").isFile
        ) {
            "Tor is not available on this CPU architecture. Other servers still work."
        }
        val config =
            JSONObject()
                .put(
                    "outbounds",
                    JSONArray()
                        .put(JSONObject().put("type", "direct").put("tag", "partner"))
                        .put(Tor.outbound(settings, "tor", "partner")),
                )
        try {
            parse(c, withTorBinary(c, config.toString()))
        } catch (e: Exception) {
            error(
                "Tor needs the Hiddify (x-ray, sing-box) core's Tor outbound, which this core rejected: " +
                    (e.message ?: "unsupported")
            )
        }
    }

    fun validatePolicy(raw: String) {
        val p = Policy.read(JSONObject(raw))
        require(p.serviceMode in setOf("vpn", "proxy")) { "Invalid service mode" }
        require(p.proxyPort in 1024..65535) { "Proxy port out of range" }
        // The core's own gRPC listeners must stay free.
        for (rule in p.customRules) {
            val problem = RoutingRules.error(rule)
            require(problem.isEmpty()) { problem }
        }
        if (p.shareLan) {
            require(p.lanProtocol in setOf("mixed", "socks", "http")) {
                "Invalid LAN sharing protocol"
            }
            require(p.lanBind in setOf("lan", "all")) {
                "Invalid LAN sharing bind address"
            }
            require(p.lanPort in 1024..65535) {
                "LAN sharing needs a port from 1024 to 65535."
            }
            require(p.lanPort !in setOf(17078, 17079, 12334)) {
                "LAN sharing port conflicts with the core."
            }
            require(p.serviceMode != "proxy" || p.lanPort != p.proxyPort) {
                "LAN sharing port must differ from the local proxy port."
            }
            if (p.lanAuth) {
                require(p.lanUsername.isNotBlank() &&
                    p.lanUsername.none { it.isWhitespace() || it == ':' }) {
                    "LAN sharing needs a username without spaces."
                }
                require(p.lanPassword.length in 4..128) {
                    "LAN sharing password must be 4 to 128 characters."
                }
            }
        }
        require(p.proxyPort !in setOf(FRONT_PORT, BG_PORT)) {
            "Proxy port is reserved"
        }
        require(p.mtu in 576..9000) { "MTU out of range" }
        require(p.dns.isNotBlank()) { "DNS required" }
        require(p.probeTimeout in 1..60) { "probe timeout out of range" }
    }

    /**
     * Ask the core to URL-test exactly these tags and collect per-tag
     * results from the full OutboundsInfo stream, like hiddify-app.
     * Only results stamped at/after the request count, so a stale delay
     * from an earlier cycle is never reported as this test's result.
     */
    private fun collectDelays(
        client: CoreClient,
        tags: List<String>,
        deadlineMs: Long,
        onResult: ((String, String) -> Unit)?,
        idleMs: Long = 0,
        reportErrors: Boolean = true,
    ): Pair<Map<String, Int>, Map<String, String>> {
        val wanted = tags.toSet()
        val delays = mutableMapOf<String, Int>()
        val errors = mutableMapOf<String, String>()
        val startedAtSec = System.currentTimeMillis() / 1000 - 2
        val reply =
            client.UrlTest().executeBlocking(UrlTestRequest(tag = "select", tags = tags))
        check(reply.code == ResponseCode.OK) {
            reply.message.ifBlank { "url test rejected" }
        }
        kotlinx.coroutines.runBlocking {
            val (send, receive) = client.OutboundsInfo().execute()
            send.trySend(Empty())
            /**
             * hiddify-app just listens to the stream. Never put a timeout
             * on Wire's receive(): cancelling it cancels the whole gRPC
             * stream, and core updates are sparse (seconds apart for slow
             * nodes), so a 500 ms timeout killed the stream before any
             * result arrived. Collect into our own channel; timing out on
             * that is harmless.
             */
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
            val deadline = System.currentTimeMillis() + deadlineMs
            var lastProgressAt = System.currentTimeMillis()
            while (!testCancelled &&
                !delays.keys.containsAll(wanted) &&
                System.currentTimeMillis() < deadline &&
                (idleMs <= 0 ||
                    System.currentTimeMillis() - lastProgressAt < idleMs)) {
                val message =
                    kotlinx.coroutines.withTimeoutOrNull(500) {
                        runCatching { inbox.receive() }.getOrNull()
                    } ?: continue
                for (item in message.items.flatMap { it.items }) {
                    if (item.tag !in wanted || item.is_group) continue
                    val testedAt = item.url_test_time?.epochSecond ?: 0
                    if (testedAt < startedAtSec) continue
                    val d = item.url_test_delay
                    when {
                        d in 1..65534 -> {
                            if (delays[item.tag] != d) {
                                delays[item.tag] = d
                                lastProgressAt = System.currentTimeMillis()
                                errors.remove(item.tag)
                                onResult?.invoke(item.tag, delayJson(d))
                            }
                        }
                        d >= 65535 && item.error.isNotBlank() -> {
                            if (delays[item.tag] != d) {
                                delays[item.tag] = d
                                lastProgressAt = System.currentTimeMillis()
                                errors[item.tag] = item.error
                                if (reportErrors)
                                    onResult?.invoke(
                                        item.tag,
                                        JSONObject()
                                            .put("reason", item.error.take(90))
                                            .toString(),
                                    )
                            }
                        }
                        d < 0 && item.error.isNotBlank() -> {
                            if (delays[item.tag] != d) {
                                delays[item.tag] = d
                                lastProgressAt = System.currentTimeMillis()
                                errors[item.tag] = item.error
                                if (reportErrors)
                                    onResult?.invoke(
                                        item.tag,
                                        JSONObject()
                                            .put("reason", item.error.take(90))
                                            .toString(),
                                    )
                            }
                        }
                    }
                }
            }
            collector.cancel()
            runCatching { send.close() }
            runCatching { receive.cancel() }
        }
        return delays to errors
    }

    /**
     * Native priority URL tests for a running tunnel (or a device which
     * cannot bind per-source loopback probes). The tags-list RPC goes
     * through the normal monitoring queue; the individual tag RPC is
     * explicitly the priority path in Hiddify 6.2.1.
     */
    private fun collectFireAll(
        client: CoreClient,
        nodes: List<Node>,
        deadlineMs: Long,
        concurrency: Int = 32,
        onResult: ((String, String) -> Unit)?,
        results: MutableMap<String, String>,
        errors: MutableMap<String, String> = mutableMapOf(),
        cancelled: () -> Boolean = { testCancelled },
    ) {
        if (nodes.isEmpty()) return
        val limit = concurrency.coerceIn(1, 32)
        val pending = nodes.map { it.id }.toMutableSet()
        val queued = java.util.ArrayDeque(nodes)
        val active = mutableSetOf<String>()
        val askStartedAtMs = mutableMapOf<String, Long>()
        val askStartedAtNano = mutableMapOf<String, Long>()
        val rejected = java.util.concurrent.ConcurrentHashMap<String, String>()
        val firstNoticeAt = mutableMapOf<String, Long>()
        val batches = (nodes.size + limit - 1) / limit
        val deadline =
            System.nanoTime() + (deadlineMs * batches + 10_000L) * 1_000_000L
        // Separate, time-bounded unary calls; the stream is intentionally
        // long-lived. A dead RPC must not hold a worker or a subsequent run.
        val askClient = Core.client(BG_PORT, callTimeoutMs = 2_000)
        kotlinx.coroutines.runBlocking {
            // Updates are complete snapshots, so only the newest is needed.
            val inbox = kotlinx.coroutines.channels.Channel<OutboundGroupList>(
                kotlinx.coroutines.channels.Channel.CONFLATED
            )
            val collector = launch(kotlinx.coroutines.Dispatchers.IO) {
                while (!cancelled()) {
                    try {
                        val stream = client.OutboundsInfo()
                        val (send, receive) = stream.executeIn(this)
                        try {
                            // trySend can silently fail on an unready channel.
                            // Send the required request and finish that side.
                            send.send(Empty())
                            send.close()
                            for (message in receive) inbox.send(message)
                        } finally {
                            runCatching { send.close() }
                            receive.cancel()
                            stream.cancel()
                        }
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        // Startup or stream disconnect: re-subscribe promptly.
                    }
                    kotlinx.coroutines.delay(50)
                }
            }
            val pool = Executors.newFixedThreadPool(minOf(nodes.size, limit))
            try {
                while (!cancelled() && pending.isNotEmpty() &&
                    System.nanoTime() < deadline
                ) {
                    /*
                     * Sliding window: only the selected number of
                     * native tests is asked at once. As soon as one
                     * settles, the next queued server takes its slot
                     * without waiting for the rest of the window.
                     */
                    while (!cancelled() && active.size < limit &&
                        queued.isNotEmpty()
                    ) {
                        val node = queued.removeFirst()
                        active += node.id
                        askStartedAtMs[node.id] = System.currentTimeMillis()
                        val askStarted = System.nanoTime()
                        askStartedAtNano[node.id] = askStarted
                        val askDeadline = askStarted + deadlineMs * 1_000_000L
                        pool.execute {
                            while (!cancelled() &&
                                System.nanoTime() < askDeadline &&
                                System.nanoTime() < deadline
                            ) {
                                val failure = runCatching {
                                    val call = askClient.UrlTest()
                                    call.timeout.timeout(2, TimeUnit.SECONDS)
                                    val reply = call.executeBlocking(
                                        UrlTestRequest(tag = node.id)
                                    )
                                    check(reply.code == ResponseCode.OK) {
                                        reply.message.ifBlank {
                                            "url test rejected"
                                        }
                                    }
                                }.exceptionOrNull()
                                if (failure == null) break
                                val msg = failure.message.orEmpty()
                                val starting =
                                    msg.contains("service not ready", true) ||
                                        msg.contains("refused", true) ||
                                        msg.contains("UNAVAILABLE", true) ||
                                        msg.contains("failed to connect", true) ||
                                        msg.contains("timeout", true)
                                if (!starting) {
                                    rejected[node.id] =
                                        msg.ifBlank { "Failed" }
                                    break
                                }
                                try {
                                    Thread.sleep(50)
                                } catch (_: InterruptedException) {
                                    break
                                }
                            }
                        }
                    }
                    val message =
                        kotlinx.coroutines.withTimeoutOrNull(100) {
                            inbox.receive()
                        }
                    if (cancelled()) break
                    if (message != null)
                        for (item in message.items.flatMap { it.items }) {
                            if (item.tag !in active || item.is_group) continue
                            val stamp = item.url_test_time ?: continue
                            val testedAt =
                                stamp.epochSecond * 1000L +
                                    stamp.nano / 1_000_000L
                            // Do not mistake a cached/previous tap, or a
                            // monitoring result from before this server's
                            // slot opened, for its new result.
                            val askedAt = askStartedAtMs[item.tag] ?: continue
                            if (testedAt < askedAt - 250L) continue
                            val d = item.url_test_delay
                            if (d in 1..65534) {
                                pending.remove(item.tag)
                                active.remove(item.tag)
                                errors.remove(item.tag)
                                val json = delayJson(d)
                                results[item.tag] = json
                                onResult?.invoke(item.tag, json)
                            } else if (d >= 65535 || d < 0) {
                                // The native 4-second notice may still turn
                                // into a successful test. Keep it pending
                                // until settled.
                                if (item.tag !in firstNoticeAt)
                                    firstNoticeAt[item.tag] =
                                        System.nanoTime()
                                if (item.error.isNotBlank())
                                    errors[item.tag] = item.error
                            }
                        }
                    val now = System.nanoTime()
                    val settled = active.filter { id ->
                        rejected.containsKey(id) ||
                            (firstNoticeAt[id]?.let { t ->
                                now - t > 6_500_000_000L
                            } == true) ||
                            (askStartedAtNano[id]?.let { t ->
                                now - t > deadlineMs * 1_000_000L
                            } == true)
                    }
                    for (id in settled) {
                        pending.remove(id)
                        active.remove(id)
                        val json =
                            reasonJson(rejected[id] ?: errors[id] ?: "Failed")
                        results[id] = json
                        onResult?.invoke(id, json)
                    }
                }
            } finally {
                pool.shutdownNow()
                collector.cancel()
                inbox.cancel()
            }
        }
    }

    @Volatile private var testRunning = false
    @Volatile private var testCancelled = false
    private val delayGeneration = AtomicLong()
    @Volatile private var activeParallel: ParallelDelayRunner.Cancellation? = null

    /*
     * A test-only core keeps the currently viewed group's outbounds loaded.
     * Each outbound gets its own loopback source address, and native routing
     * matches that source to the exact outbound ID. This avoids shared
     * selector mutation and avoids waiting for the monitoring cycle/stream.
     */
    @Volatile private var warmKey: String? = null
    @Volatile private var warmLastUsed = 0L
    @Volatile private var bulkRunning = false
    @Volatile private var warmPort = 0
    @Volatile private var warmSources: Map<String, String> = emptyMap()
    @Volatile private var warmNodeContent: Map<String, String> = emptyMap()
    @Volatile private var warmSettings: String? = null
    private val warmGeneration = AtomicLong()
    private val testCoreLifecycle = Any()

    private fun bulkNodes(nodes: List<Node>): List<Node> =
        nodes.filterNot {
            Aether.isAether(it) || VpnProfiles.isVpn(it) ||
                Psiphon.isPsiphon(it) || Tor.isTor(it) ||
                VpnProfiles.hasNoDelayTest(it)
        }.distinctBy { it.id }.sortedBy { it.id }

    private fun warmKeyOf(nodes: List<Node>, p: Policy): String =
        bulkNodes(nodes).joinToString("|") { it.id + ":" + it.outbound.hashCode() } +
            "#" + settingsJson(p, tun = false, mixed = true).hashCode()

    /** Called under testLock, or during takeover under testCoreLifecycle. */
    private fun stopWarmCoreLocked() {
        synchronized(testCoreLifecycle) {
            if (warmKey == null) return@synchronized
            warmGeneration.incrementAndGet()
            warmKey = null
            warmSources = emptyMap()
            warmNodeContent = emptyMap()
            warmSettings = null
            warmPort = 0
            runCatching { coreStop() }
            runCatching { coreClose(4) }
        }
    }

    private fun startWarmCoreLocked(c: Context, nodes: List<Node>, p: Policy, key: String) =
        synchronized(testCoreLifecycle) {
            check(!bgReady) { "Tunnel is already running" }
            stopWarmCoreLocked()
            val outbounds = JSONArray()
            val endpoints = JSONArray()
            val dnsServers = JSONArray()
            val seenTags = mutableSetOf<String>()
            for (node in bulkNodes(nodes))
                addNode(node, outbounds, endpoints, dnsServers, seenTags)
            val testableIds = bulkNodes(nodes).filter { it.id in seenTags }.map { it.id }
            check(testableIds.isNotEmpty()) { "no testable servers" }
            val sources = testableIds.mapIndexed { i, id ->
                id to ParallelDelayRunner.sourceAddress(i)
            }.toMap()
            outbounds.put(
                JSONObject().put("type", "selector").put("tag", "select")
                    .put("outbounds", JSONArray(testableIds))
                    .put("default", testableIds.first())
            )
            val config = JSONObject().put("outbounds", outbounds)
            if (endpoints.length() > 0) config.put("endpoints", endpoints)
            if (dnsServers.length() > 0)
                config.put("dns", JSONObject().put("servers", dnsServers))
            // A private, temporary port instead of the tunnel's public mixed port.
            val port = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { it.localPort }
            val rules = JSONArray()
            for ((id, address) in sources) {
                rules.put(
                    JSONObject().put("list_order", rules.length()).put("enabled", true)
                        .put("name", "delay:" + id).put("outbound", "proxy")
                        .put("source_ip_cidr", JSONArray().put("$address/32"))
                        .put("proxy_filter", "^" + Regex.escape(id) + "$")
                )
            }
            // Never route an unmatched probe through the default selected server.
            rules.put(
                JSONObject().put("list_order", rules.length()).put("enabled", true)
                    .put("name", "delay:unmatched").put("outbound", "block")
                    .put("source_ip_cidr", JSONArray().put("127.65.0.0/16"))
            )
            val settings = JSONObject(settingsJson(p, tun = false, mixed = true))
                .put("mixed-port", port)
                .put("enable-ntp", false)
                .put("find-process", false)
                .put("resolve-destination", false)
                .put("enable-fake-dns", false)
                .put("route-rule", JSONObject().put("rules", rules))
            try {
                setupWithPlatform(options(c, 4, BG_PORT), TestPlatform(c.applicationContext))
                val grpc = client(BG_PORT, callTimeoutMs = 5_000)
                val reply = grpc.ChangeHiddifySettings().executeBlocking(
                    ChangeHiddifySettingsRequest(hiddify_settings_json = settings.toString())
                )
                check(reply.message.isBlank()) { reply.message }
                // The JNI coreStart waits for StartService. The gRPC Start
                // queues the same start and returns immediately (6.2.1).
                // Probes can start waiting for their own listener right now.
                val start = grpc.Start().executeBlocking(
                    StartRequest(config_content = withTorBinary(c, config.toString()))
                )
                check(start.core_state == CoreStates.STARTING && start.message.isBlank()) {
                    start.message.ifBlank { "Test core did not start" }
                }
                warmSources = sources
                warmNodeContent = nodes.associate { it.id to it.outbound }
                warmSettings = settingsJson(p, tun = false, mixed = true)
                warmPort = port
                warmLastUsed = System.currentTimeMillis()
                warmKey = key
            } catch (e: Exception) {
                runCatching { coreStop() }
                runCatching { coreClose(4) }
                throw e
            }
            val generation = warmGeneration.incrementAndGet()
            Thread {
                while (warmGeneration.get() == generation) {
                    Thread.sleep(30_000)
                    if (warmGeneration.get() == generation && !bulkRunning &&
                        System.currentTimeMillis() - warmLastUsed > 180_000
                    ) {
                        synchronized(testLock) {
                            if (warmGeneration.get() == generation && !bulkRunning &&
                                System.currentTimeMillis() - warmLastUsed > 180_000
                            ) stopWarmCoreLocked()
                        }
                    }
                }
            }.apply { isDaemon = true }.start()
        }

    /** Only report a local measurement if the native-built rule really targets its ID. */
    private fun verifiedProbeRoutes(c: Context, sources: Map<String, String>, port: Int): Boolean =
        runCatching {
            val work = c.getExternalFilesDir(null) ?: File(c.filesDir, "working")
            val config = JSONObject(File(work, "data/current-config.json").readText())
            val inbounds = config.optJSONArray("inbounds") ?: return@runCatching false
            if ((0 until inbounds.length()).none {
                inbounds.optJSONObject(it)?.optInt("listen_port") == port
            }) return@runCatching false
            val rules = config.optJSONObject("route")?.optJSONArray("rules")
                ?: return@runCatching false
            val routes = mutableMapOf<String, String>()
            for (i in 0 until rules.length()) {
                val rule = rules.optJSONObject(i) ?: continue
                val field = rule.opt("source_ip_cidr")
                val cidrs = when (field) {
                    is JSONArray -> (0 until field.length()).map { field.optString(it) }
                    is String -> listOf(field)
                    else -> emptyList()
                }
                for (cidr in cidrs)
                    if (cidr.endsWith("/32")) {
                        val address = cidr.substringBefore('/')
                        if (address !in routes) routes[address] = rule.optString("outbound")
                    }
            }
            sources.all { (id, address) -> routes[address] == id }
        }.getOrDefault(false)

    fun prewarmTestCore(c: Context, nodes: List<Node>, p: Policy) {
        if (bgReady || p.testType != "url") return
        val bulk = bulkNodes(nodes)
        if (bulk.size <= 1) return
        val key = warmKeyOf(bulk, p)
        if (warmKey == key) {
            warmLastUsed = System.currentTimeMillis()
            return
        }
        synchronized(testLock) {
            if (bgReady || bulkRunning || warmKey == key) return
            runCatching { startWarmCoreLocked(c, bulk, p, key) }
        }
    }

    private val testLock = Any()

    fun stopDelayTest() {
        delayGeneration.incrementAndGet()
        testCancelled = true
        activeParallel?.cancel()
        AetherRuntime.cancelProbe()
        // The warm core may be reused on the next tap. The cancellation
        // token closes active probes without stopping the core or the VPN.
        if (testRunning && warmKey == null && !bgReady) {
            runCatching { coreStop() }
            runCatching { coreClose(4) }
        }
    }

    /**
     * Put one node (tagged by id) plus its preserved dependencies into a
     * config under construction. Dependency tags stay original; a dep
     * whose tag collides with a node id or an earlier dep is skipped.
     */
    private fun addNode(
        node: Node,
        outbounds: JSONArray,
        endpoints: JSONArray,
        dnsServers: JSONArray,
        seenTags: MutableSet<String>,
        aetherPort: Int? = null,
        partner: Node? = null,
        detourOverride: String? = null,
    ) {
        /*
         * Aether is not a sing-box outbound: the app runs the bundled
         * Aether core itself and points sing-box at its loopback SOCKS5.
         * Only the selected Aether profile has a running core; other
         * Aether profiles stay out of the config (their delay test runs
         * a probe core instead).
         */
        if (Aether.isAether(node)) {
            if (aetherPort == null) return
            outbounds.put(
                JSONObject()
                    .put("type", "socks")
                    .put("tag", node.id)
                    .put("server", "127.0.0.1")
                    .put("server_port", aetherPort)
                    .put("version", "5")
            )
            seenTags += node.id
            return
        }
        if (Psiphon.isPsiphon(node)) {
            val settings = Psiphon.settingsOf(node)
            when (settings.mode) {
                /*
                 * Psiphon dials through the chosen server: the core's
                 * own psiphon outbound with that server as detour.
                 */
                "psiphon-after" -> {
                    val partnerId = partner?.id ?: settings.partnerId
                    check(partnerId.isNotBlank()) { "Choose the other hop for this Psiphon chain" }
                    outbounds.put(Psiphon.outbound(settings, node.id, partnerId))
                }
                /*
                 * The chosen server dials through Psiphon's local
                 * SOCKS5 (the partner outbound carries the detour,
                 * injected by the caller); this node is a selector
                 * over that partner so the chain keeps its own tag.
                 */
                "server-after" -> {
                    check(aetherPort != null) { "Psiphon core is not running" }
                    val partnerId = partner?.id ?: settings.partnerId
                    check(partnerId.isNotBlank()) { "Choose the other hop for this Psiphon chain" }
                    outbounds.put(
                        JSONObject()
                            .put("type", "socks")
                            .put("tag", node.id + "-psiphon")
                            .put("server", "127.0.0.1")
                            .put("server_port", aetherPort)
                            .put("version", "5")
                    )
                    seenTags += node.id + "-psiphon"
                    outbounds.put(
                        JSONObject()
                            .put("type", "selector")
                            .put("tag", node.id)
                            .put("outbounds", JSONArray().put(partnerId))
                            .put("default", partnerId)
                    )
                }
                /*
                 * Alone and the Aether chains exit through the child
                 * process's SOCKS5 port.
                 */
                else -> {
                    if (aetherPort == null) return
                    outbounds.put(
                        JSONObject()
                            .put("type", "socks")
                            .put("tag", node.id)
                            .put("server", "127.0.0.1")
                            .put("server_port", aetherPort)
                            .put("version", "5")
                    )
                }
            }
            seenTags += node.id
            return
        }
        if (Tor.isTor(node)) {
            val settings = Tor.settingsOf(node)
            when (settings.mode) {
                /*
                 * Server after Tor: Tor is its own outbound and the
                 * partner dials through it (detour injected by the
                 * caller); this node is a selector over the partner.
                 */
                "server-after" -> {
                    val partnerId = partner?.id ?: settings.partnerId
                    check(partnerId.isNotBlank()) {
                        "Choose the other hop for this Tor chain"
                    }
                    outbounds.put(Tor.outbound(settings, node.id + "-tor", null))
                    seenTags += node.id + "-tor"
                    outbounds.put(
                        JSONObject()
                            .put("type", "selector")
                            .put("tag", node.id)
                            .put("outbounds", JSONArray().put(partnerId))
                            .put("default", partnerId)
                    )
                }
                /*
                 * Alone, Tor after server and Tor after Aether exit
                 * through Tor; the partner (if any) is Tor's detour.
                 * For Tor-after-Aether the partner Aether profile is
                 * rewritten to its loopback SOCKS5 by the caller.
                 */
                else -> {
                    val detour =
                        if (settings.needsServer || settings.needsAether)
                            partner?.id ?: settings.partnerId
                        else null
                    if (settings.needsServer || settings.needsAether)
                        check(!detour.isNullOrBlank()) {
                            "Choose the other hop for this Tor chain"
                        }
                    outbounds.put(Tor.outbound(settings, node.id, detour))
                }
            }
            seenTags += node.id
            return
        }
        val wrapped = JSONObject(node.outbound)
        val ep = wrapped.optJSONObject("_endpoint")
        val originalTag = (ep ?: wrapped.optJSONObject("_out"))?.optString("tag").orEmpty()
        if (ep != null) {
            val clean = JSONObject(ep.toString()).put("tag", node.id)
            if (detourOverride != null) clean.put("detour", detourOverride)
            endpoints.put(clean)
        } else {
            val out = wrapped.optJSONObject("_out") ?: wrapped
            val clean = JSONObject(out.toString())
            clean.remove("_deps")
            clean.put("tag", node.id)
            if (detourOverride != null) clean.put("detour", detourOverride)
            outbounds.put(clean)
        }
        seenTags += node.id
        val deps = wrapped.optJSONObject("_deps") ?: return
        fun addDeps(key: String, target: JSONArray) {
            val arr = deps.optJSONArray(key) ?: return
            for (i in 0 until arr.length()) {
                val dep = arr.optJSONObject(i) ?: continue
                val tag = dep.optString("tag")
                if (tag.isBlank() || !seenTags.add(tag)) continue
                val copy = JSONObject(dep.toString())
                /*
                 * A dependency may detour through this node under its
                 * original tag (WireGuard .conf DNS); follow the rename
                 * to the node id above.
                 */
                if (originalTag.isNotBlank() && copy.optString("detour") == originalTag)
                    copy.put("detour", node.id)
                target.put(copy)
            }
        }
        addDeps("outbounds", outbounds)
        addDeps("endpoints", endpoints)
        addDeps("dns", dnsServers)
    }

    private fun delayJson(delay: Int) =
        JSONObject()
            .put("median", delay)
            .put("success", 1)
            .put("min", delay)
            .put("max", delay)
            .toString()

    /**
     * Real delay exactly like Hiddify: the core itself URL-tests every
     * outbound (connection-test-url through each proxy) and reports
     * url_test_delay. Disconnected, the core runs in background mode with
     * TUN off, holding all tested nodes in one selector group.
     * coreStart is asynchronous: the core reports STARTING, then WAITING
     * once it is up (STARTED after a positive ping). UrlTest before that
     * fails with "service not ready" and every delay comes back -1, so
     * wait for the core like hiddify-app waits for its status stream.
     */
    fun realDelays(
        c: Context,
        nodes: List<Node>,
        p: Policy,
        onResult: ((String, String) -> Unit)? = null,
        chainPort: Int? = null,
    ): Map<String, String> {
        if (nodes.isEmpty()) return emptyMap()
        // VPN endpoints are not urltest outbounds; never test them.
        val testable = nodes.filterNot { VpnProfiles.hasNoDelayTest(it) }
        if (testable.isEmpty()) return emptyMap()
        if (testable.size != nodes.size)
            return realDelays(c, testable, p, onResult, chainPort)
        val waitMs = (p.probeTimeout + 12 + (nodes.size + 9) / 10 * 12) * 1000L
        if (bgReady) {
            /*
             * Connected: the tunnel config holds every profile node (like
             * hiddify-app's profile), so each requested tag is tested and
             * reported individually — never one delay copied to all.
             */
            testCancelled = false
            return try {
                val (delays, errors) =
                    collectDelays(client(BG_PORT), nodes.map { it.id }, waitMs, onResult)
                nodes.associate { node ->
                    val delay = delays[node.id]
                    node.id to
                        if (delay != null && delay in 1..65534) delayJson(delay)
                        else
                            JSONObject()
                                .put("reason", (errors[node.id] ?: "Failed").take(90))
                                .toString()
                }
            } catch (e: Exception) {
                val reason = (e.message ?: "Failed").take(90)
                nodes.associate { it.id to JSONObject().put("reason", reason).toString() }
            }
        }
        synchronized(testLock) {
            if (bgReady) return realDelays(c, nodes, p, onResult, chainPort)
            testCancelled = false
            stopWarmCoreLocked()
            val outbounds = JSONArray()
            val endpoints = JSONArray()
            val dnsServers = JSONArray()
            val seenTags = mutableSetOf<String>()
            val chain =
                nodes.firstOrNull { Psiphon.isPsiphon(it) || Tor.isTor(it) }
            val chainMode =
                chain?.let {
                    if (Psiphon.isPsiphon(it)) Psiphon.settingsOf(it).mode
                    else Tor.settingsOf(it).mode
                }
            val chainPartnerId =
                chain?.let {
                    if (Psiphon.isPsiphon(it)) Psiphon.settingsOf(it).partnerId
                    else Tor.settingsOf(it).partnerId
                }
            val chainPartner =
                chainPartnerId?.let { id -> nodes.find { it.id == id } }
            for (node in nodes)
                addNode(
                    node, outbounds, endpoints, dnsServers, seenTags,
                    aetherPort =
                        if (chain != null && Tor.isTor(chain) &&
                            Tor.settingsOf(chain).needsAether
                        )
                            if (node.id == chainPartner?.id) chainPort else null
                        else if (node.id == chain?.id) chainPort else null,
                    partner = if (node.id == chain?.id) chainPartner else null,
                    detourOverride =
                        if (chainMode == "server-after" &&
                            node.id == chainPartner?.id && chain != null
                        )
                            chain.id +
                                if (Psiphon.isPsiphon(chain)) "-psiphon"
                                else "-tor"
                        else null,
                )
            outbounds.put(
                JSONObject()
                    .put("type", "selector")
                    .put("tag", "select")
                    .put(
                        "outbounds",
                        JSONArray(nodes.filter { it.id in seenTags }.map { it.id }),
                    )
                    .put("default", nodes.first { it.id in seenTags }.id)
            )
            val config = JSONObject().put("outbounds", outbounds)
            if (endpoints.length() > 0) config.put("endpoints", endpoints)
            if (dnsServers.length() > 0)
                config.put("dns", JSONObject().put("servers", dnsServers))
            var delays: Map<String, Int> = emptyMap()
            var errors: Map<String, String> = emptyMap()
            var failure: String? = null
            try {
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
                coreStart("", withTorBinary(c, config.toString()))
                testRunning = true
                /**
                 * coreStart is asynchronous and the core first runs its
                 * own monitoring cycle; UrlTest before it is ready fails
                 * with "service not ready". Retry until accepted.
                 */
                val readyDeadline =
                    System.currentTimeMillis() + (30 + (nodes.size + 9) / 10 * 12) * 1000L
                while (true) {
                    try {
                        val result =
                            collectDelays(
                                client(BG_PORT), nodes.map { it.id }, waitMs, onResult
                            )
                        delays = result.first
                        errors = result.second
                        break
                    } catch (e: Exception) {
                        val msg = e.message.orEmpty()
                        if (!msg.contains("service not ready") ||
                            testCancelled ||
                            System.currentTimeMillis() > readyDeadline) throw e
                        Thread.sleep(500)
                    }
                }
            } catch (e: Exception) {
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
                            .put("reason", (errors[node.id] ?: failure ?: "Failed").take(90))
                            .toString()
            }
        }
    }


    /**
     * ---- Three selectable delay tests (Settings > Test type) ----
     * URL test (default): disconnected ordinary servers use independent
     * app probes via verified per-source routes; connected warm tests
     * use native priority requests. Special chains retain their own paths.
     * TCP: direct connect to the server host:port. ICMP: system ping.
     */
    fun delays(
        c: Context,
        nodes: List<Node>,
        p: Policy,
        selectedId: String = "",
        all: List<Node> = nodes,
        onResult: ((String, String) -> Unit)? = null,
    ): Map<String, String> {
        val requestedGeneration = delayGeneration.get()
        /**
         * Aether has no fixed server to ping: its delay test is always a
         * real URL request through the tunnel it scans for, whatever
         * test type is selected in Settings. WireGuard, OpenConnect,
         * OpenVPN, IKEv2, SSTP, MASQUE, Tailscale and Tor are
         * excluded from every delay mode (NO_DELAY_KINDS): the VPN
         * protocols are persistent sing-box endpoints with no
         * urltest support, and Tor has no fixed server to ping, so
         * none of them has a ping/Test at all.
         */
        val aether = nodes.filter { Aether.isAether(it) }
        val vpn = nodes.filter { VpnProfiles.isVpn(it) && !VpnProfiles.hasNoDelayTest(it) }
        /**
         * Psiphon profiles always get the URL test: alone and the
         * Aether chains through a probe child process, the server
         * chains through a one-off sing-box config holding the chain
         * and its partner server.
         */
        val psiphon = nodes.filter { Psiphon.isPsiphon(it) }
        /**
         * Tor profiles have no delay test in any mode or chain:
         * they are in NO_DELAY_KINDS, so they never reach here as
         * a test target (VeloceModel and Servers exclude them,
         * and the rest filter below drops them too).
         */
        val rest =
            nodes.filterNot {
                Aether.isAether(it) || VpnProfiles.isVpn(it) ||
                    Psiphon.isPsiphon(it) || Tor.isTor(it) ||
                    VpnProfiles.hasNoDelayTest(it)
            }
        /*
         * DNS tunnels, GooseRelay, Call, Bond, WARP MASQUE and
         * Xray profiles have no fixed server host:port to ping, so
         * like Aether and Psiphon they always get the real URL
         * test, whatever test type is selected.
         */
        val urlOnlyKinds =
            setOf("dnstt", "masterdns", "soar", "gooserelay", "call", "bond", "masque", "xray")
        val urlOnly = rest.filter { it.kind in urlOnlyKinds }
        val direct = rest.filterNot { it.kind in urlOnlyKinds }
        fun restDelays(): Map<String, String> {
            /*
             * A manual single test while a bulk test runs must
             * answer at once, not wait for the list: ask the
             * running core for that one tag on its priority
             * path, beside the bulk test and without the
             * test lock. Only when the running core actually
             * holds the tag (connected, or in the bulk test
             * core's config); otherwise the normal path below
             * starts its own test core as before.
             */
            val ordinary = rest.distinctBy { it.id }
            if (ordinary.isNotEmpty() && p.testType == "url" &&
                (!bgReady || p.warmDelay)
            ) {
                return bulkUrlDelays(c, ordinary, p, onResult, requestedGeneration)
            }
            val out = mutableMapOf<String, String>()
            if (urlOnly.isNotEmpty())
                out += urlDelays(c, urlOnly, p, selectedId, onResult)
            if (direct.isNotEmpty())
                out +=
                    when (p.testType) {
                        "tcp" -> directDelays(direct, p, onResult, icmp = false)
                        "icmp" -> directDelays(direct, p, onResult, icmp = true)
                        else -> urlDelays(c, direct, p, selectedId, onResult)
                    }
            return out
        }
        if (aether.isEmpty() && vpn.isEmpty() && psiphon.isEmpty())
            return restDelays()
        testCancelled = false
        val results = mutableMapOf<String, String>()
        if (rest.isNotEmpty()) results += restDelays()
        if (testCancelled) return results
        for (node in vpn) {
            if (bgReady && node.id != selectedId) {
                val json = reasonJson("Disconnect to test this VPN profile")
                results[node.id] = json
                onResult?.invoke(node.id, json)
            } else {
                results += urlDelays(c, listOf(node), p, selectedId, onResult)
            }
        }
        if (aether.isNotEmpty()) results += aetherDelays(c, aether, p, onResult, all)
        for (node in psiphon) {
            if (testCancelled) break
            val settings = Psiphon.settingsOf(node)
            val partner = all.find { it.id == settings.partnerId }
            when {
                settings.exitsViaChild ->
                    results += aetherDelays(c, listOf(node), p, onResult, all)
                bgReady && node.id != selectedId -> {
                    val json = reasonJson("Disconnect to test this Psiphon chain")
                    results[node.id] = json
                    onResult?.invoke(node.id, json)
                }
                partner == null -> {
                    val json =
                        reasonJson(
                            "The other hop for this Psiphon chain was not found"
                        )
                    results[node.id] = json
                    onResult?.invoke(node.id, json)
                }
                settings.mode == "server-after" -> {
                    /**
                     * Probe Psiphon first, then URL-test the chain
                     * (partner detouring through its local SOCKS5).
                     */
                    val json =
                        try {
                            val session = AetherRuntime.startProbe(c, node, partner)
                            try {
                                urlDelays(
                                    c, listOf(node, partner), p, selectedId,
                                    onResult, chainPort = session.port,
                                )[node.id] ?: reasonJson("Failed")
                            } finally {
                                AetherRuntime.stopProbe(session)
                            }
                        } catch (_: AetherCancelled) {
                            reasonJson("Stopped")
                        } catch (e: Exception) {
                            reasonJson(e.message ?: "Failed")
                        }
                    results[node.id] = json
                    onResult?.invoke(node.id, json)
                }
                else ->
                    results +=
                        urlDelays(c, listOf(node, partner), p, selectedId, onResult)
                            .filterKeys { it == node.id }
            }
        }
        return results
    }

    /**
     * Disconnected URL tests use separate, verified source-address routes
     * on one core. Connected tests use the native per-tag priority RPC,
     * without changing the selected server or interrupting the tunnel.
     * Never fall back to a selector loop: it was the slow sequential tail.
     */
    private fun bulkUrlDelays(
        c: Context,
        nodes: List<Node>,
        p: Policy,
        onResult: ((String, String) -> Unit)?,
        generation: Long,
    ): Map<String, String> {
        val results = linkedMapOf<String, String>()
        val errors = mutableMapOf<String, String>()
        fun cancelled() = delayGeneration.get() != generation
        fun record(id: String, json: String) {
            if (cancelled()) return
            results[id] = json
            onResult?.invoke(id, json)
        }
        synchronized(testLock) {
            if (cancelled()) return nodes.associate { it.id to reasonJson("Stopped") }
            testCancelled = false
            bulkRunning = true
            val cancellation = ParallelDelayRunner.Cancellation()
            activeParallel = cancellation
            try {
                if (cancelled()) cancellation.cancel()
                if (bgReady) {
                    collectFireAll(
                        client(BG_PORT), nodes,
                        (p.probeTimeout.coerceIn(1, 30) + 12) * 1000L,
                        p.delayConcurrency,
                        { id, json -> if (!cancelled()) onResult?.invoke(id, json) },
                        results, errors, cancelled = { cancelled() || cancellation.isCancelled() },
                    )
                } else {
                    val key = warmKeyOf(nodes, p)
                    // A single row from the prewarmed group can use its
                    // already loaded route; don't rebuild the whole core.
                    if (warmKey != key &&
                        !(nodes.size == 1 &&
                            warmNodeContent[nodes.first().id] == nodes.first().outbound &&
                            warmSettings == settingsJson(p, tun = false, mixed = true))
                    ) startWarmCoreLocked(c, nodes, p, key)
                    warmLastUsed = System.currentTimeMillis()
                    val ids = nodes.mapTo(HashSet()) { it.id }
                    val sources = warmSources.filterKeys { it in ids }
                    val port = warmPort
                    val deadline = System.nanoTime() + 15_000_000_000L
                    var ready = false
                    while (!cancelled() && !cancellation.isCancelled() &&
                        System.nanoTime() < deadline
                    ) {
                        ready = runCatching {
                            Socket().use { it.connect(InetSocketAddress("127.0.0.1", port), 100) }
                            true
                        }.getOrDefault(false)
                        if (ready) break
                        Thread.sleep(50)
                    }
                    if (!cancelled() && !cancellation.isCancelled()) {
                        check(ready) { "Test core did not start" }
                        val canBind = sources.size == nodes.size && runCatching {
                            Socket().use {
                                it.bind(InetSocketAddress(sources.values.first(), 0))
                            }
                            true
                        }.getOrDefault(false)
                        if (canBind && verifiedProbeRoutes(c, sources, port)) {
                            ParallelDelayRunner.run<Node, String>(
                                nodes, cancellation, p.delayConcurrency,
                                { node ->
                                    try {
                                        delayJson(
                                            DelayProbe.measure(
                                                url = p.probeUrl,
                                                socks = true,
                                                proxyPort = port,
                                                timeoutMs = p.probeTimeout.coerceIn(1, 30) * 1000,
                                                warm = p.warmDelay,
                                                sourceAddress = sources.getValue(node.id),
                                                cancellation = cancellation,
                                            )
                                        )
                                    } catch (e: Exception) {
                                        reasonJson(if (cancelled()) "Stopped" else e.message ?: "Failed")
                                    }
                                },
                                { node, json -> record(node.id, json) },
                            )
                        } else if (p.warmDelay) {
                            // A core/device without per-source routing can
                            // still test all tags with the native priority API.
                            collectFireAll(
                                client(BG_PORT), nodes,
                                (p.probeTimeout.coerceIn(1, 30) + 12) * 1000L,
                                p.delayConcurrency,
                                { id, json -> if (!cancelled()) onResult?.invoke(id, json) },
                                results, errors, cancelled = { cancelled() || cancellation.isCancelled() },
                            )
                        } else {
                            for (node in nodes) record(node.id, reasonJson("Probe route unavailable"))
                        }
                        warmLastUsed = System.currentTimeMillis()
                    }
                }
            } catch (e: Exception) {
                for (node in nodes)
                    if (node.id !in results)
                        errors[node.id] = e.message ?: "Failed"
                if (!bgReady && !cancelled()) stopWarmCoreLocked()
            } finally {
                cancellation.cancel()
                if (activeParallel === cancellation) activeParallel = null
                bulkRunning = false
            }
            for (node in nodes) {
                if (node.id !in results) {
                    val reason = if (cancelled()) "Stopped" else errors[node.id] ?: "Failed"
                    val json = reasonJson(reason)
                    results[node.id] = json
                    if (!cancelled()) onResult?.invoke(node.id, json)
                }
            }
        }
        return results
    }

    private fun aetherDelays(
        c: Context,
        nodes: List<Node>,
        p: Policy,
        onResult: ((String, String) -> Unit)?,
        all: List<Node> = nodes,
    ): Map<String, String> {
        val results = mutableMapOf<String, String>()
        fun record(node: Node, json: String) {
            results[node.id] = json
            onResult?.invoke(node.id, json)
        }
        AetherRuntime.resetProbeCancel()
        synchronized(testLock) {
            for (node in nodes) {
                if (testCancelled) {
                    record(node, reasonJson("Stopped"))
                    continue
                }
                val json =
                    try {
                        val livePort =
                            AetherRuntime.tunnelPort?.takeIf {
                                AetherRuntime.tunnelNodeId == node.id
                            }
                        if (livePort != null)
                            delayJson(httpThroughProxy(p, Proxy.Type.SOCKS, livePort))
                        else {
                            val session =
                                AetherRuntime.startProbe(
                                    c, node,
                                    all.find {
                                        it.id ==
                                            Psiphon.settingsOf(node).partnerId
                                    },
                                )
                            try {
                                delayJson(httpThroughProxy(p, Proxy.Type.SOCKS, session.port))
                            } finally {
                                AetherRuntime.stopProbe(session)
                            }
                        }
                    } catch (_: AetherCancelled) {
                        reasonJson("Stopped")
                    } catch (e: Exception) {
                        if (testCancelled) reasonJson("Stopped")
                        else reasonJson(e.message ?: "Failed")
                    }
                record(node, json)
            }
        }
        return results
    }

    private fun reasonJson(reason: String) =
        JSONObject().put("reason", reason.take(90)).toString()

    private fun directDelays(
        nodes: List<Node>,
        p: Policy,
        onResult: ((String, String) -> Unit)?,
        icmp: Boolean,
    ): Map<String, String> {
        if (nodes.isEmpty()) return emptyMap()
        synchronized(testLock) {
            testCancelled = false
            val pool = Executors.newFixedThreadPool(
                minOf(nodes.size, p.delayConcurrency.coerceIn(1, 32))
            )
            try {
                val futures =
                    nodes.map { node ->
                        pool.submit(
                            Callable {
                                val json =
                                    try {
                                        if (testCancelled) reasonJson("Stopped")
                                        else
                                            delayJson(
                                                if (icmp) icmpDelay(node, p)
                                                else tcpDelay(node, p)
                                            )
                                    } catch (e: Exception) {
                                        reasonJson(e.message ?: "Failed")
                                    }
                                onResult?.invoke(node.id, json)
                                node.id to json
                            }
                        )
                    }
                return futures.map { it.get() }.toMap()
            } finally {
                pool.shutdownNow()
            }
        }
    }

    private fun tcpDelay(node: Node, p: Policy): Int {
        require(node.server.isNotBlank() && node.port > 0) { "No server address" }
        val started = System.nanoTime()
        Socket().use { socket ->
            socket.connect(
                InetSocketAddress(node.server, node.port),
                p.probeTimeout.coerceIn(1, 30) * 1000,
            )
        }
        return ((System.nanoTime() - started) / 1_000_000).toInt().coerceAtLeast(1)
    }

    private fun icmpDelay(node: Node, p: Policy): Int {
        require(node.server.isNotBlank()) { "No server address" }
        val timeout = p.probeTimeout.coerceIn(1, 30)
        runCatching {
            val process =
                ProcessBuilder("/system/bin/ping", "-c", "1", "-W", timeout.toString(), node.server)
                    .redirectErrorStream(true)
                    .start()
            val output = process.inputStream.bufferedReader().readText()
            process.waitFor()
            val match = Regex("time[=<]([0-9.]+) ?ms").find(output)
            if (match != null)
                return match.groupValues[1].toDouble().toInt().coerceAtLeast(1)
        }
        // Fallback where the ping binary is unavailable or blocked.
        val started = System.nanoTime()
        val reachable =
            InetAddress.getByName(node.server).isReachable(timeout * 1000)
        check(reachable) { "Ping timed out" }
        return ((System.nanoTime() - started) / 1_000_000).toInt().coerceAtLeast(1)
    }

    private fun httpThroughMixed(p: Policy, url: String = p.probeUrl): Int =
        httpThroughProxy(p, Proxy.Type.HTTP, 12334, url)

    /**
     * Real delay through the local proxy, unified like Hiddify:
     * in warm mode (the default) the request is sent twice on
     * the same connection and only the second is reported, so
     * the number is one round trip through the server instead
     * of the whole cold connect. See DelayProbe.
     */
    private fun httpThroughProxy(
        p: Policy,
        type: Proxy.Type,
        port: Int,
        url: String = p.probeUrl,
    ): Int =
        DelayProbe.measure(
            url = url,
            socks = type == Proxy.Type.SOCKS,
            proxyPort = port,
            timeoutMs = p.probeTimeout.coerceIn(1, 30) * 1000,
            warm = p.warmDelay,
        )

    private fun waitMixedPort(deadlineMs: Long, port: Int = 12334): Boolean {
        val deadline = System.currentTimeMillis() + deadlineMs
        while (!testCancelled && System.currentTimeMillis() < deadline) {
            val open =
                runCatching {
                        Socket().use { it.connect(InetSocketAddress("127.0.0.1", port), 300) }
                        true
                    }
                    .getOrDefault(false)
            if (open) return true
            Thread.sleep(250)
        }
        return false
    }

    private fun urlDelays(
        c: Context,
        nodes: List<Node>,
        p: Policy,
        selectedId: String,
        onResult: ((String, String) -> Unit)?,
        chainPort: Int? = null,
    ): Map<String, String> {
        if (nodes.isEmpty()) return emptyMap()
        synchronized(testLock) {
            testCancelled = false
            val results = mutableMapOf<String, String>()
            fun record(node: Node, json: String) {
                synchronized(results) { results[node.id] = json }
                onResult?.invoke(node.id, json)
            }
            /**
             * Connected in Proxy mode the mixed inbound listens on
             * the user's custom port, not the internal 12334.
             */
            val mixedPort =
                if (bgReady && p.serviceMode == "proxy") p.proxyPort else 12334
            fun selectIn(group: String, nodeId: String): Boolean =
                runCatching {
                    val reply =
                        client(BG_PORT)
                            .SelectOutbound()
                            .executeBlocking(
                                SelectOutboundRequest(
                                    group_tag = group,
                                    outbound_tag = nodeId,
                                )
                            )
                    reply.code == ResponseCode.OK
                }.getOrDefault(false)
            fun testOne(node: Node, group: String, port: Int): String =
                try {
                    check(selectIn(group, node.id)) { "select failed" }
                    delayJson(
                        try {
                            httpThroughProxy(p, Proxy.Type.HTTP, port)
                        } catch (e: Exception) {
                            /**
                             * WireGuard endpoints: the first request
                             * only triggers the handshake, and a
                             * v4-only (or v6-only) tunnel cannot
                             * reach the probe host when DNS answers
                             * with the other family. Retry once
                             * against an IP literal of the tunnel's
                             * own family, which needs no DNS and
                             * runs on the warmed-up handshake.
                             */
                            val endpoint =
                                JSONObject(node.outbound)
                                    .optJSONObject("_endpoint")
                                    ?: throw e
                            val addresses =
                                endpoint.optJSONArray("address")?.let { arr ->
                                    List(arr.length()) { arr.optString(it) }
                                }.orEmpty()
                            val v6Only =
                                addresses.isNotEmpty() &&
                                    addresses.all { ":" in it }
                            httpThroughProxy(
                                p,
                                Proxy.Type.HTTP,
                                port,
                                if (v6Only) "http://[2606:4700:4700::1111]/"
                                else "http://1.1.1.1/",
                            )
                        }
                    )
                } catch (e: Exception) {
                    if (testCancelled) reasonJson("Stopped")
                    else reasonJson(e.message ?: "Failed")
                }
            fun testAll(group: String, port: Int) {
                for (node in nodes) {
                    if (testCancelled) record(node, reasonJson("Stopped"))
                    else record(node, testOne(node, group, port))
                }
            }
            if (bgReady) {
                /*
                 * Connected: the tunnel core already serves the mixed
                 * proxy and holds every node in the selector. Switch per
                 * node, then restore the user's server afterwards.
                 */
                try {
                    check(waitMixedPort(5_000, mixedPort)) { "proxy not ready" }
                    testAll("select", mixedPort)
                } catch (e: Exception) {
                    val reason = e.message ?: "Failed"
                    for (node in nodes) if (node.id !in results) record(node, reasonJson(reason))
                } finally {
                    if (selectedId.isNotBlank())
                        runCatching {
                            client(BG_PORT)
                                .SelectOutbound()
                                .executeBlocking(
                                    SelectOutboundRequest(
                                        group_tag = "select",
                                        outbound_tag = selectedId,
                                    )
                                )
                        }
                }
                return results
            }
            // Disconnected: background core, TUN off, mixed proxy on.
            stopWarmCoreLocked()
            val outbounds = JSONArray()
            val endpoints = JSONArray()
            val dnsServers = JSONArray()
            val seenTags = mutableSetOf<String>()
            val chain =
                nodes.firstOrNull { Psiphon.isPsiphon(it) || Tor.isTor(it) }
            val chainMode =
                chain?.let {
                    if (Psiphon.isPsiphon(it)) Psiphon.settingsOf(it).mode
                    else Tor.settingsOf(it).mode
                }
            val chainPartnerId =
                chain?.let {
                    if (Psiphon.isPsiphon(it)) Psiphon.settingsOf(it).partnerId
                    else Tor.settingsOf(it).partnerId
                }
            val chainPartner =
                chainPartnerId?.let { id -> nodes.find { it.id == id } }
            for (node in nodes)
                addNode(
                    node, outbounds, endpoints, dnsServers, seenTags,
                    aetherPort =
                        if (chain != null && Tor.isTor(chain) &&
                            Tor.settingsOf(chain).needsAether
                        )
                            if (node.id == chainPartner?.id) chainPort else null
                        else if (node.id == chain?.id) chainPort else null,
                    partner = if (node.id == chain?.id) chainPartner else null,
                    detourOverride =
                        if (chainMode == "server-after" &&
                            node.id == chainPartner?.id && chain != null
                        )
                            chain.id +
                                if (Psiphon.isPsiphon(chain)) "-psiphon"
                                else "-tor"
                        else null,
                )
            val testableIds = nodes.filter { it.id in seenTags }.map { it.id }
            outbounds.put(
                JSONObject()
                    .put("type", "selector")
                    .put("tag", "select")
                    .put("outbounds", JSONArray(testableIds))
                    .put("default", testableIds.first())
            )
            val inbounds =
                JSONArray()
                    .put(
                        JSONObject()
                            .put("type", "mixed")
                            .put("tag", "mixed-in")
                            .put("listen", "127.0.0.1")
                            .put("listen_port", 12334)
                            .put("detour", "select")
                    )
            val config =
                JSONObject()
                    .put("outbounds", outbounds)
                    .put("inbounds", inbounds)
            if (endpoints.length() > 0) config.put("endpoints", endpoints)
            if (dnsServers.length() > 0)
                config.put("dns", JSONObject().put("servers", dnsServers))
            try {
                runCatching {
                    ensureFront(c)
                    client(FRONT_PORT)
                        .ChangeHiddifySettings()
                        .executeBlocking(
                            ChangeHiddifySettingsRequest(
                                hiddify_settings_json = settingsJson(p, tun = false, mixed = true)
                            )
                        )
                }
                setupWithPlatform(options(c, 4, BG_PORT), TestPlatform(c.applicationContext))
                val reply =
                    client(BG_PORT)
                        .ChangeHiddifySettings()
                        .executeBlocking(
                            ChangeHiddifySettingsRequest(
                                hiddify_settings_json = settingsJson(p, tun = false, mixed = true)
                            )
                        )
                check(reply.message.isBlank()) { reply.message }
                coreStart("", withTorBinary(c, config.toString()))
                testRunning = true
                check(waitMixedPort(30_000)) { "core proxy did not start" }
                testAll("select", 12334)
            } catch (e: Exception) {
                val reason = e.message ?: "Failed"
                for (node in nodes) if (node.id !in results) record(node, reasonJson(reason))
            } finally {
                testRunning = false
                runCatching { coreStop() }
                runCatching { coreClose(4) }
            }
            return results
        }
    }

    /**
     * tun=true is the real connection (VPN or Proxy service mode);
     * tun=false is the disconnected delay-test core. In Proxy mode
     * the TUN stays off and the mixed SOCKS/HTTP inbound listens on
     * the user's custom port instead of the internal 12334, so no
     * Android VpnService interface is created at all.
     */
    fun settingsJson(p: Policy, tun: Boolean = true, mixed: Boolean = false): String =
        JSONObject()
            .put("enable-tun", tun && p.serviceMode != "proxy")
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
            .put("enable-mixed-port", tun || mixed)
            .put(
                "mixed-port",
                if (tun && p.serviceMode == "proxy") p.proxyPort else 12334,
            )
            /*
             * The core closes the mixed port in VPN mode unless
             * asked (localPortOpen: !EnableTun || LocalProxyInVpn):
             * with the TUN up it assumes every app already goes
             * through the tunnel. Our own app is excluded from the
             * VPN, so the Home exit-location lookup, the connected
             * delay test and the LAN-sharing forwarder all reach
             * the core through 127.0.0.1:12334 — without this the
             * port never listens in VPN mode and the exit flag
             * only ever worked in Proxy mode. Loopback only; LAN
             * access stays off (allow-connection-from-lan below).
             */
            .put("local-proxy-in-vpn", tun)
            .put("enable-ntp", true)
            .put("find-process", true)
            .put("ipv6-mode", p.strategy)
            .put("mtu", p.mtu)
            .put("strict-route", true)
            .put("tun-implementation", if (p.stack == "mixed") "sing15" else p.stack)
            .put("bypass-lan", p.bypassLan)
            .put("block-quic", true)
            .put("resolve-destination", true)
            .put(
                "region",
                if (!tun || p.regionRoutingMode == "off") "other" else p.region,
            )
            .apply {
                /*
                 * Routing rules through the core's RouteRule API:
                 * the user's custom rules first (top to bottom, the
                 * first match wins), then hiddify-app's builtin
                 * bypassRegion rule. Automatic region routing sends
                 * both rule-sets; Custom sends only the toggled
                 * ones, so GeoSite and GeoIP are independent. The
                 * test core (tun=false) gets no route rules:
                 * downloading rule-sets through the selector must
                 * not slow a delay test.
                 */
                if (tun) {
                    val rules = JSONArray()
                    var order = 0
                    for (rule in p.customRules)
                        rules.put(RoutingRules.coreRule(rule, order++))
                    if (p.regionRoutingMode != "off" && p.region != "other") {
                        val sets = JSONArray()
                        val geo =
                            "https://raw.githubusercontent.com/hiddify/hiddify-geo/rule-set"
                        if (p.regionRoutingMode == "automatic" || p.geoSite)
                            sets.put("$geo/country/geosite-{region}.srs")
                        if (p.regionRoutingMode == "automatic" || p.geoIp)
                            sets.put("$geo/country/geoip-{region}.srs")
                        rules.put(
                            JSONObject()
                                .put("list_order", order)
                                .put("enabled", sets.length() > 0)
                                .put("name", "builtin:bypassRegion")
                                .put("outbound", "direct")
                                .put("rule_set", sets)
                        )
                    }
                    if (rules.length() > 0)
                        put("route-rule", JSONObject().put("rules", rules))
                }
            }
            /*
             * The core discards our selector and builds its own "select"
             * group; with more than one node its default is the "lowest"
             * balancer, i.e. the fastest node wins no matter which server
             * the user picked (an Iran-exit node is fastest from Iran, so
             * the exit IP stayed Iranian). "first" starts the group on
             * the profile's first proxy, and configContent puts the
             * chosen node first.
             */
            .put("default-proxy", "first")
            .put("connection-test-url", p.probeUrl)
            .put("connection-test-urls", JSONArray().put(p.probeUrl))
            /*
             * The builder only adds its monitoring + unified
             * delay block when the Clash API is enabled
             * (verified in core 6.2.1 `build` output: without
             * this key there is no monitoring and no unified
             * delay, so the core UrlTest bulk test and its
             * warm number cannot work). Port 0 keeps the API
             * on a random loopback port with a generated
             * secret; nothing in the app connects to it.
             */
            .put("enable-clash-api", true)
            .put("clash-api-port", 0)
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
            /*
             * LAN sharing is served by the app's own forwarder
             * (LanShare), which adds protocol choice, bind address
             * and optional username/password auth on top of the
             * mixed inbound; the core must not bind the LAN port.
             */
            .put("allow-connection-from-lan", false)
            .toString()

    /**
     * Like hiddify-app's profile config: every node is in the config,
     * tagged by id, with the selector defaulting to the chosen one.
     * That is what lets Real Delay test any server while connected.
     */
    fun configContent(
        node: Node,
        all: List<Node> = listOf(node),
        aetherPort: Int? = null,
    ): String {
        val wrapped = JSONObject(node.outbound)
        wrapped.optJSONObject("_config")?.let { return it.toString() }
        check(!Aether.isAether(node) || aetherPort != null) {
            "Aether core is not running"
        }
        /**
         * A Psiphon chain's partner server stays in the config even
         * when it is a VPN endpoint; every other Aether/Psiphon/VPN
         * profile stays out, as below.
         */
        val psiphon = if (Psiphon.isPsiphon(node)) Psiphon.settingsOf(node) else null
        val tor = if (Tor.isTor(node)) Tor.settingsOf(node) else null
        val partner =
            (psiphon?.partnerId ?: tor?.partnerId)?.takeIf { it.isNotBlank() }
                ?.let { id -> all.find { it.id == id } }
        if (psiphon != null && (psiphon.needsServer || psiphon.needsAether))
            check(partner != null) {
                "The other hop for this Psiphon chain was not found. Edit the profile and choose it again."
            }
        if (tor != null && (tor.needsServer || tor.needsAether))
            check(partner != null) {
                "The other hop for this Tor chain was not found. Edit the profile and choose it again."
            }
        /**
         * Only the selected Aether profile is in the config, rewritten
         * to its loopback SOCKS5; other Aether profiles have no running
         * core to dial. The same holds for the VPN endpoints
         * (OpenConnect/OpenVPN/IKEv2/SSTP/MASQUE/Tailscale): including
         * every saved one would make the core authenticate to all of
         * them at connect time, so only the selected VPN endpoint is
         * included.
         */
        val nodes =
            (listOf(node) + all).distinctBy { it.id }.filter {
                (!Aether.isAether(it) && !Psiphon.isPsiphon(it) &&
                    !Tor.isTor(it) && !VpnProfiles.isVpn(it)) ||
                    it.id == node.id || it.id == partner?.id
            }
        val outbounds = JSONArray()
        val endpoints = JSONArray()
        val dnsServers = JSONArray()
        val seenTags = mutableSetOf<String>()
        for (n in nodes)
            addNode(
                n,
                outbounds,
                endpoints,
                dnsServers,
                seenTags,
                /*
                 * The Aether child port belongs to the selected
                 * Aether/Psiphon profile, or to a Tor chain's Aether
                 * partner (Tor after Aether).
                 */
                if (n.id == node.id ||
                    (tor?.needsAether == true && n.id == partner?.id)
                )
                    aetherPort
                else null,
                partner = if (n.id == node.id) partner else null,
                /*
                 * Server-after-Psiphon/Tor: the partner dials
                 * through the chain's first hop.
                 */
                detourOverride =
                    when {
                        psiphon?.mode == "server-after" &&
                            n.id == partner?.id -> node.id + "-psiphon"
                        tor?.mode == "server-after" &&
                            n.id == partner?.id -> node.id + "-tor"
                        else -> null
                    },
            )
        val ids = nodes.filter { it.id in seenTags }.map { it.id }
        outbounds.put(
            JSONObject()
                .put("type", "selector")
                .put("tag", "select")
                .put("outbounds", JSONArray(ids))
                .put("default", node.id)
        )
        val config = JSONObject().put("outbounds", outbounds)
        if (endpoints.length() > 0) config.put("endpoints", endpoints)
        if (dnsServers.length() > 0) config.put("dns", JSONObject().put("servers", dnsServers))
        return config.toString()
    }

    @Synchronized
    fun startTunnel(
        c: Context,
        platform: PlatformInterface,
        p: Policy,
        node: Node,
        all: List<Node> = listOf(node),
        aetherPort: Int? = null,
    ) {
        // hiddify-app sets the background core up on every connect.
        System.setProperty("GODEBUG", "efence=1,stacktraceback=2")
        System.setProperty("GOGC", "off")
        activePlatform = platform
        /*
         * The tunnel takes the background core over: a warm
         * test core for the Servers group stops first, so the
         * setup below never fights it for the same port.
         */
        delayGeneration.incrementAndGet()
        testCancelled = true
        activeParallel?.cancel()
        synchronized(testCoreLifecycle) {
            stopWarmCoreLocked()
            bgReady = true
            setupWithPlatform(options(c, 4, BG_PORT), platform)
        }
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
        coreStart(
            "",
            withTorBinary(
                c,
                withTailscaleState(
                    c,
                    configContent(node, all, aetherPort),
                ),
            ),
        )
        /*
         * Belt and braces: explicitly select the chosen node once the
         * core accepts it, so traffic can never exit through the
         * balancer's fastest node instead of the user's server.
         */
        Thread {
            repeat(40) {
                val ok =
                    runCatching {
                        val reply =
                            client(BG_PORT)
                                .SelectOutbound()
                                .executeBlocking(
                                    SelectOutboundRequest(
                                        group_tag = "select",
                                        outbound_tag = node.id,
                                    )
                                )
                        reply.code == ResponseCode.OK
                    }.getOrDefault(false)
                if (ok) return@Thread
                Thread.sleep(250)
            }
        }.start()
    }

    /**
     * Copy the bundled Tor GeoIP country databases (assets/tor/,
     * from the Guardian Project AAR — see scripts/tor.sh) into
     * private filesDir/tor/, next to the per-profile Tor data
     * directories. Tor needs GeoIPFile/GeoIPv6File to resolve
     * ExitNodes {CC}; without them a manual exit country matches
     * no relay. Re-copied when the bundled Tor version changes;
     * returns null if the assets cannot be copied, in which case
     * Tor still starts (automatic exit selection needs no GeoIP).
     */
    @Synchronized
    private fun torGeoIpDir(c: Context): File? {
        val dir = File(c.filesDir, "tor").apply { mkdirs() }
        val names = listOf("geoip", "geoip6")
        fun ready() = names.all { File(dir, it).length() > 0 }
        val marker = File(dir, ".geoip-version")
        if (ready() &&
            runCatching { marker.readText() }.getOrNull() == Tor.VERSION
        )
            return dir
        return runCatching {
            for (name in names) {
                val tmp = File(dir, "$name.tmp")
                c.assets.open("tor/$name").use { input ->
                    tmp.outputStream().use { input.copyTo(it) }
                }
                check(tmp.length() > 0) { "empty Tor GeoIP asset: $name" }
                val dest = File(dir, name)
                if (!tmp.renameTo(dest)) {
                    tmp.copyTo(dest, overwrite = true)
                    tmp.delete()
                }
            }
            marker.writeText(Tor.VERSION)
            dir
        }
            .getOrNull()
            ?.takeIf { ready() }
    }

    /**
     * The core's tor outbound execs a Tor binary (see Tor.kt), so
     * every tor outbound gets executable_path pointing at the
     * bundled libtor.so, an absolute per-profile data_directory
     * under private files (the relative default would land in the
     * core working dir and Tor needs a private, writable home),
     * and GeoIPFile/GeoIPv6File pointing at the bundled country
     * databases so a manual exit country (ExitNodes {CC}) works.
     * An imported tor outbound with its own executable_path or
     * GeoIP paths keeps them.
     */
    private fun withTorBinary(c: Context, config: String): String {
        val root = runCatching { JSONObject(config) }.getOrNull() ?: return config
        val outbounds = root.optJSONArray("outbounds") ?: return config
        var changed = false
        var geoIpDir: File? = null
        var geoIpTried = false
        for (i in 0 until outbounds.length()) {
            val out = outbounds.optJSONObject(i) ?: continue
            if (out.optString("type") != "tor") continue
            if (out.optString("executable_path").isBlank()) {
                val binary =
                    java.io.File(c.applicationInfo.nativeLibraryDir, "libtor.so")
                check(binary.isFile) {
                    "Tor is not available on this CPU architecture. Other servers still work."
                }
                out.put("executable_path", binary.absolutePath)
            }
            /**
             * obfs4/WebTunnel/Snowflake/meek bridges need their
             * pluggable-transport program: bundled lyrebird, the
             * same PT binary Tor Browser ships.
             */
            val lyrebird =
                java.io.File(c.applicationInfo.nativeLibraryDir, "liblyrebird.so")
            if (lyrebird.isFile) {
                val args = out.optJSONArray("extra_args") ?: JSONArray()
                args.put("--ClientTransportPlugin")
                    .put(
                        "meek_lite,obfs2,obfs3,obfs4,scramblesuit,snowflake,webtunnel exec " +
                            lyrebird.absolutePath
                    )
                out.put("extra_args", args)
            }
            val tag =
                out.optString("tag").ifBlank { "default" }
                    .replace(Regex("[^A-Za-z0-9._-]"), "_")
            out.put(
                "data_directory",
                java.io.File(c.filesDir, "tor/$tag").apply { mkdirs() }
                    .absolutePath,
            )
            if (!geoIpTried) {
                geoIpDir = torGeoIpDir(c)
                geoIpTried = true
            }
            geoIpDir?.let { Tor.withGeoIp(out, it.absolutePath) }
            changed = true
        }
        return if (changed) root.toString() else config
    }

    /**
     * A Tailscale endpoint without its own state_directory gets a
     * per-profile directory under the app's private files, so the
     * node identity (and an auth-key login) survives reconnects and
     * two Tailscale profiles never share one identity. An imported
     * custom state_directory is kept exactly as given.
     */
    private fun withTailscaleState(c: Context, config: String): String {
        val root = runCatching { JSONObject(config) }.getOrNull() ?: return config
        val endpoints = root.optJSONArray("endpoints") ?: return config
        var changed = false
        for (i in 0 until endpoints.length()) {
            val ep = endpoints.optJSONObject(i) ?: continue
            if (ep.optString("type") != "tailscale") continue
            val dir = ep.optString("state_directory")
            if (dir.isBlank() || dir == "tailscale") {
                val tag = ep.optString("tag").ifBlank { "default" }
                ep.put(
                    "state_directory",
                    File(c.filesDir, "tailscale/$tag").apply { mkdirs() }
                        .absolutePath,
                )
                changed = true
            }
        }
        return if (changed) root.toString() else config
    }

    @Synchronized
    fun stopTunnel() {
        activePlatform = null
        runCatching { clearCoreStoppedListener() }
        synchronized(testCoreLifecycle) {
            delayGeneration.incrementAndGet()
            testCancelled = true
            activeParallel?.cancel()
            if (bgReady) {
                runCatching { coreStop() }
                runCatching { coreClose(4) }
                bgReady = false
            } else if (warmKey != null) {
                stopWarmCoreLocked()
            } else {
                runCatching { coreStop() }
            }
        }
    }
}


/**
 * Platform for the disconnected delay-test core: no TUN, but the core gets
 * the local DNS transport and interface monitor, exactly like hiddify-app's
 * background core. Without it, server domains resolve through filtered
 * foreign DNS and every URL test fails with -1.
 */
private class TestPlatform(override val appContext: Context) : CorePlatform {
    override fun autoDetectInterfaceControl(fd: Int) {}

    override fun sendNotification(notification: com.hiddify.core.Notification) {}

    override fun cancelNotification(identifier: String, typeID: Int) {}

    override fun openTun(options: com.hiddify.core.TunOptions): Int =
        error("delay test core has no TUN")
}
