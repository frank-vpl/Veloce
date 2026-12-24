/**
 * Aether core (CluvexStudio/Aether v2.5.0, AGPL-3.0): a Cloudflare WARP
 * client that registers a free identity, scans for a reachable gateway
 * and serves SOCKS5 on loopback. It ships as libaether.so in jniLibs
 * (extracted by legacy packaging so it stays executable) and always runs
 * as a child process; sing-box dials its loopback SOCKS5 port. The app's
 * own UID is excluded from the VPN (see TunnelService.openTun), so
 * Aether's gateway traffic goes direct and cannot loop into the tunnel
 * it feeds. Settings, validation, CLI arguments, endpoint-scan parsing
 * and WARP key generation mirror Veloce Desktop's Aether implementation.
 */
package com.pira.veloce

import android.content.Context
import android.os.Build
import java.io.File
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import org.json.JSONArray
import org.json.JSONObject

/** Saved settings of one Aether (WARP) profile. */
data class AetherSettings(
    val protocol: String = "masque", // masque | wg | gool | gool-classic | mim
    val scan: String = "balanced", // turbo | balanced | thorough | verified | ironclad
    val ip: String = "v4", // v4 | v6 | both
    val transport: String = "h3", // h3 | h2 (MASQUE-family protocols)
    val noize: String = "", // "" (upstream default) | off | light | firewall | balanced | gfw | aggressive
    val ech: Boolean = false,
    val fragment: Boolean = false,
    val peer: String = "", // "" = auto scan; ip:port (outer,inner for gool-classic/mim)
    val exitLoc: String = "", // "" | DE,SE | !IR,AZ
    val nat64: String = "auto", // gool only: auto | off | NL,GB | /96 prefix
    val dns: String = "", // resolvers inside the tunnel, comma separated IPs
    val keepalive: Int = 5, // WireGuard persistent keepalive seconds
) {
    fun json() =
        JSONObject()
            .put("protocol", protocol)
            .put("scan", scan)
            .put("ip", ip)
            .put("transport", transport)
            .put("noize", noize)
            .put("ech", ech)
            .put("fragment", fragment)
            .put("peer", peer.trim())
            .put("exitLoc", exitLoc.trim().uppercase())
            .put("nat64", nat64.trim().ifBlank { "auto" })
            .put("dns", dns.trim())
            .put("keepalive", keepalive)

    /**
     * Upstream flag mapping (aether/src/cli.rs at v2.5.0): --protocol
     * takes masque|wg|gool|mim only; classic gool is the separate
     * --gool-classic flag. --ech needs a value (auto|base64). A manual
     * peer is --peer for masque/wg, --gool-peer for modern gool, and the
     * pair flags --wiw-peers/--mim-peers (outer[,inner]) for the nested
     * modes. Protocol, scan and IP are always passed so Aether never
     * drops into its interactive prompts. Same order as Veloce Desktop.
     */
    fun args(port: Int, config: String): List<String> {
        val args =
            mutableListOf(
                "--bind",
                "127.0.0.1:$port",
                "--config",
                config,
                "--scan",
                scan,
                "--ip",
                ip,
            )
        if (protocol == "gool-classic") args += "--gool-classic"
        else {
            args += "--protocol"
            args += protocol
        }
        if (protocol in setOf("masque", "gool", "mim"))
            args += if (transport == "h2") "--h2" else "--h3"
        if (noize.isNotEmpty()) {
            args += "--noize"
            args += noize
        }
        if (ech) {
            args += "--ech"
            args += "auto"
        }
        if (fragment) args += "--fragment"
        if (peer.isNotBlank()) {
            args +=
                when (protocol) {
                    "gool" -> "--gool-peer"
                    "gool-classic" -> "--wiw-peers"
                    "mim" -> "--mim-peers"
                    else -> "--peer"
                }
            args += peer.trim()
        }
        if (exitLoc.isNotBlank()) {
            args += "--exit-loc"
            args += exitLoc.trim().uppercase()
        }
        if (protocol == "gool" && nat64.isNotBlank()) {
            args += "--nat64"
            args += nat64.trim()
        }
        if (dns.isNotBlank()) {
            args += "--dns"
            args += dns.trim()
        }
        args += "--keepalive"
        args += keepalive.toString()
        return args
    }

    companion object {
        fun read(raw: JSONObject?): AetherSettings {
            val a = raw?.optJSONObject("aether") ?: return AetherSettings()
            fun text(key: String, default: String) =
                (a.opt(key) as? String)?.trim() ?: default
            val keepalive = a.opt("keepalive")
            return AetherSettings(
                protocol = text("protocol", "masque"),
                scan = text("scan", "balanced"),
                ip = text("ip", "v4"),
                transport = text("transport", "h3"),
                noize = text("noize", ""),
                ech = a.opt("ech") == true,
                fragment = a.opt("fragment") == true,
                peer = text("peer", ""),
                exitLoc = text("exitLoc", "").uppercase(),
                nat64 = text("nat64", "auto"),
                dns = text("dns", ""),
                keepalive =
                    when (keepalive) {
                        is Int -> keepalive
                        is Long ->
                            if (keepalive in 0..3600) keepalive.toInt() else 3601
                        else -> 5
                    },
            )
        }
    }
}

/** Builds Aether nodes/outbounds and validates their settings. */
object Aether {
    const val VERSION = "2.5.0"
    const val CANCELLED = "Connection cancelled"
    /**
     * A thorough/ironclad scan on a filtered network legitimately takes
     * minutes; the UI shows a scanning status for the whole wait.
     */
    const val READY_TIMEOUT_MS = 300_000L
    val ABIS = setOf("arm64-v8a", "armeabi-v7a", "x86_64")

    fun cleanName(name: String) =
        name
            .replace(Regex("[\\u0000-\\u001f\\u202a-\\u202e\\u2066-\\u2069]"), "")
            .trim()
            .take(60)
            .ifBlank { "Aether" }

    /**
     * The stored profile: type=aether, tag is the display name and
     * aether_id is the stable node id that survives edits and renames.
     */
    fun raw(name: String, settings: AetherSettings, id: String): JSONObject =
        JSONObject()
            .put("type", "aether")
            .put("tag", cleanName(name))
            .put("aether_id", id)
            .put("aether", settings.json())

    fun node(name: String, settings: AetherSettings, id: String): Node {
        val raw = raw(name, settings, id)
        return Node(
            id,
            raw.getString("tag"),
            "aether",
            "",
            0,
            JSONObject().put("_out", raw).toString(),
        )
    }

    fun isAether(node: Node) = node.kind == "aether"

    fun settingsOf(node: Node): AetherSettings =
        AetherSettings.read(JSONObject(node.outbound).optJSONObject("_out"))

    fun idOf(raw: JSONObject): String =
        (raw.opt("aether_id") as? String)?.trim()?.takeIf { it.isNotEmpty() }
            ?: UUID.randomUUID().toString()

    /**
     * Native Aether JSON (an exported/shared Aether profile) is kept
     * local, like native WireGuard JSON: the core parser knows nothing
     * about it. Returns null unless every entry is a valid Aether
     * profile, exactly like Veloce Desktop.
     */
    fun nativeNodes(text: String): List<Node>? {
        val parsed =
            try {
                org.json.JSONTokener(text.trim()).nextValue()
            } catch (_: Exception) {
                return null
            }
        val entries: List<JSONObject> =
            when {
                parsed is JSONArray ->
                    List(parsed.length()) { parsed.optJSONObject(it) ?: return null }
                parsed is JSONObject && parsed.optString("type") == "aether" ->
                    listOf(parsed)
                parsed is JSONObject &&
                    parsed.optJSONArray("outbounds") != null &&
                    (parsed.optJSONArray("endpoints")?.length() ?: 0) == 0 ->
                    parsed.getJSONArray("outbounds").let { arr ->
                        List(arr.length()) { arr.optJSONObject(it) ?: return null }
                    }
                else -> return null
            }
        if (entries.isEmpty()) return null
        val nodes = mutableListOf<Node>()
        val seen = mutableSetOf<String>()
        for (entry in entries) {
            if (entry.optString("type") != "aether") return null
            if (entry.optJSONObject("aether") == null) return null
            val settings = AetherSettings.read(entry)
            if (error(settings).isNotEmpty()) return null
            var id = idOf(entry)
            if (!seen.add(id)) id = UUID.randomUUID().toString().also { seen += it }
            nodes += node(entry.optString("tag"), settings, id)
        }
        return nodes
    }

    private fun ipv4(v: String): Boolean {
        val parts = v.split(".")
        return parts.size == 4 &&
            parts.all {
                it.isNotEmpty() &&
                    it.length <= 3 &&
                    it.all(Char::isDigit) &&
                    (it.length == 1 || it[0] != '0') &&
                    it.toInt() <= 255
            }
    }

    private fun ipv6(v: String): Boolean {
        if (v.isEmpty() || '%' in v) return false
        var body = v
        // An embedded IPv4 tail counts as two groups.
        var tail = 0
        if ('.' in body) {
            val cut = body.lastIndexOf(':')
            if (cut < 0 || !ipv4(body.substring(cut + 1))) return false
            body = body.substring(0, cut)
            tail = 2
            if (body.endsWith(":")) body += ":"
        }
        val halves = body.split("::")
        if (halves.size > 2) return false
        fun groups(s: String): Int? {
            if (s.isEmpty()) return 0
            val parts = s.split(":")
            return if (
                parts.all {
                    it.length in 1..4 && it.all { c -> c in '0'..'9' || c in 'a'..'f' || c in 'A'..'F' }
                }
            )
                parts.size
            else null
        }
        val left = groups(halves[0]) ?: return false
        if (halves.size == 1) return left + tail == 8
        val right = groups(halves[1]) ?: return false
        return left + right + tail < 8
    }

    fun isIp(v: String) = ipv4(v) || ipv6(v)

    fun validPeer(value: String): Boolean {
        val host: String
        val port: String
        if (value.startsWith("[")) {
            val close = value.indexOf(']')
            if (close < 0 || value.getOrNull(close + 1) != ':') return false
            host = value.substring(1, close)
            port = value.substring(close + 2)
        } else {
            val cut = value.lastIndexOf(':')
            if (cut < 0) return false
            host = value.substring(0, cut)
            port = value.substring(cut + 1)
        }
        val number = port.toIntOrNull() ?: return false
        return isIp(host) && port.all(Char::isDigit) && number in 1..65535
    }

    /**
     * Returns a translated-message key, or "" when the settings are
     * valid. Same rules as Veloce Desktop's form and Rust validation:
     * nothing reaches the command line unless it matches the upstream
     * CLI's own value sets, and arguments pass as an argv array.
     */
    fun error(a: AetherSettings): String {
        if (a.protocol !in setOf("masque", "wg", "gool", "gool-classic", "mim"))
            return "Invalid Aether protocol"
        if (a.scan !in setOf("turbo", "balanced", "thorough", "verified", "ironclad"))
            return "Invalid Aether scan mode"
        if (a.ip !in setOf("v4", "v6", "both")) return "Invalid Aether IP version"
        if (a.transport !in setOf("h3", "h2")) return "Invalid Aether transport"
        if (a.noize !in setOf("", "off", "light", "firewall", "balanced", "gfw", "aggressive"))
            return "Invalid Aether obfuscation"
        val peer = a.peer.trim()
        if (peer.isNotEmpty()) {
            val hops = peer.split(",").map { it.trim() }
            val pair = a.protocol in setOf("gool-classic", "mim")
            if (hops.size > if (pair) 2 else 1) return "Invalid Aether peer"
            if (hops.any { !validPeer(it) }) return "Invalid Aether peer"
            if (hops.size == 2 && hops[0] == hops[1]) return "Invalid Aether peer"
        }
        val exit = a.exitLoc.trim().uppercase()
        if (exit.isNotEmpty() && !Regex("^!?[A-Z]{2}(,[A-Z]{2})*$").matches(exit))
            return "Invalid Aether exit location"
        val nat = a.nat64.trim()
        if (
            nat.isNotEmpty() &&
                !Regex("^(auto|off)$", RegexOption.IGNORE_CASE).matches(nat) &&
                !Regex("^[A-Za-z]{2}(,[A-Za-z]{2})*$").matches(nat) &&
                !(nat.endsWith("/96") && ipv6(nat.dropLast(3)))
        )
            return "Invalid Aether NAT64"
        val dns = a.dns.trim()
        if (dns.isNotEmpty() && dns.split(",").map { it.trim() }.any { !isIp(it) })
            return "Invalid Aether DNS"
        if (a.keepalive !in 0..3600) return "Invalid Aether keepalive"
        return ""
    }

    private fun endpointToken(text: String): String? {
        val token =
            text.trimStart().split(Regex("\\s+")).firstOrNull()?.trim('(', ')', ',', ';')
                ?: return null
        return token.takeIf { validPeer(it) }
    }

    /**
     * The endpoint lines the bundled core logs per protocol (upstream
     * modes/{masque,wireguard,gool,mim}.rs at v2.5.0). The last matching
     * line wins: with an exit-location rule the core can name an
     * endpoint, reject its exit and scan again.
     */
    fun scannedEndpoint(protocol: String, lines: List<String>): String? {
        var found: String? = null
        for (line in lines) {
            val hit =
                when (protocol) {
                    "masque" ->
                        line.substringAfter("selected MASQUE gateway ", "")
                            .takeIf { it.isNotEmpty() }
                            ?.let(::endpointToken)
                            ?: line.substringAfter("using cloudflare edge ", "")
                                .takeIf { it.isNotEmpty() }
                                ?.let(::endpointToken)
                    "wg" ->
                        line.substringAfter("selected WireGuard endpoint ", "")
                            .takeIf { it.isNotEmpty() }
                            ?.let(::endpointToken)
                            ?: line.substringAfter("using cloudflare edge ", "")
                                .takeIf { it.isNotEmpty() }
                                ?.let(::endpointToken)
                    /*
                     * The manual peer of gool is the inner WireGuard
                     * endpoint (--gool-peer); the MASQUE gateway is
                     * scanned each time.
                     */
                    "gool" ->
                        line.substringAfter("gool ready: masque ", "")
                            .substringAfter(" carries wireguard ", "")
                            .takeIf { it.isNotEmpty() }
                            ?.let(::endpointToken)
                    "gool-classic" ->
                        line.substringAfter("using cloudflare edge ", "")
                            .takeIf { " (outer) and " in it }
                            ?.let {
                                val outer = endpointToken(it.substringBefore(" (outer) and "))
                                val inner = endpointToken(it.substringAfter(" (outer) and "))
                                if (outer != null && inner != null) "$outer,$inner" else null
                            }
                    "mim" ->
                        line.substringAfter("masque-in-masque ready: ", "")
                            .takeIf { " (outer) and " in it }
                            ?.let {
                                val outer = endpointToken(it.substringBefore(" (outer) and "))
                                val inner = endpointToken(it.substringAfter(" (outer) and "))
                                if (outer != null && inner != null) "$outer,$inner" else null
                            }
                    else -> null
                }
            if (hit != null) found = hit
        }
        return found
    }

    /**
     * Identity files each --register kind writes beside aether.toml
     * (upstream provision.rs at v2.5.0).
     */
    fun keyFiles(kind: String): List<String>? =
        when (kind) {
            "wg" -> listOf("aether.toml")
            "masque" -> listOf("aether-masque.toml")
            "gool" -> listOf("aether-masque.toml", "aether-masque-gool.toml")
            "gool-classic" -> listOf("aether.toml", "aether-secondary.toml")
            "mim" -> listOf("aether-masque.toml", "aether-masque-secondary.toml")
            "all" ->
                listOf(
                    "aether.toml",
                    "aether-secondary.toml",
                    "aether-masque.toml",
                    "aether-masque-secondary.toml",
                    "aether-masque-gool.toml",
                )
            else -> null
        }

    /**
     * No upstream 32-bit x86 Android binary exists; every other ABI the
     * app ships (arm64-v8a, armeabi-v7a, x86_64) has one.
     */
    fun cpuSupported(): Boolean = Build.SUPPORTED_ABIS.any { it in ABIS }

    fun binary(c: Context): File =
        File(c.applicationInfo.nativeLibraryDir, "libaether.so")

    fun available(c: Context): Boolean = cpuSupported() && binary(c).isFile

    // Translated-message key explaining why Aether cannot run, or "".
    fun unavailableReason(c: Context): String =
        when {
            !cpuSupported() ->
                "Aether is not available on this CPU architecture. Other servers still work."
            !binary(c).isFile ->
                "Bundled Aether core was not found. Reinstall Veloce."
            else -> ""
        }
}

/** Thrown when the user cancels an Aether connect/scan. */
class AetherCancelled : Exception(Aether.CANCELLED)

// One running Aether child process with a bounded log tail.
class AetherSession(
    val nodeId: String,
    private val process: Process,
    val port: Int,
    private val probeDir: File?,
) {
    private val tail = ArrayDeque<String>()

    init {
        for (stream in listOf(process.inputStream, process.errorStream))
            Thread {
                runCatching {
                    stream.bufferedReader().forEachLine { line ->
                        synchronized(tail) {
                            if (tail.size >= 100) tail.removeFirst()
                            tail.addLast(line.take(300))
                        }
                    }
                }
            }
                .apply { isDaemon = true }
                .start()
    }

    fun alive(): Boolean =
        try {
            process.exitValue()
            false
        } catch (_: IllegalThreadStateException) {
            true
        }

    fun exitCode(): Int? =
        try {
            process.exitValue()
        } catch (_: IllegalThreadStateException) {
            null
        }

    fun lines(): List<String> = synchronized(tail) { tail.toList() }

    fun lastLog(): String = lines().takeLast(3).joinToString(" · ")

    fun stop() {
        if (alive()) {
            process.destroy()
            val deadline = System.currentTimeMillis() + 1000
            while (alive() && System.currentTimeMillis() < deadline) Thread.sleep(40)
            if (alive()) {
                // destroyForcibly is API 26+; minSdk is 23.
                if (Build.VERSION.SDK_INT >= 26)
                    runCatching {
                        Process::class.java
                            .getMethod("destroyForcibly")
                            .invoke(process)
                    }
                else process.destroy()
            }
        }
        runCatching { process.waitFor() }
        probeDir?.deleteRecursively()
    }
}

/** Owns the running Aether child process and its local proxy. */
object AetherRuntime {
    @Volatile private var tunnel: AetherSession? = null
    @Volatile private var op: AetherSession? = null
    @Volatile private var probe: AetherSession? = null
    private val connectCancel = AtomicBoolean(false)
    private val opCancel = AtomicBoolean(false)
    private val probeCancel = AtomicBoolean(false)
    @Volatile var onTunnelStopped: ((String) -> Unit)? = null

    val tunnelPort: Int? get() = tunnel?.takeIf { it.alive() }?.port
    val tunnelNodeId: String? get() = tunnel?.takeIf { it.alive() }?.nodeId

    private fun identityDir(c: Context): File =
        File(c.filesDir, "aether").apply { mkdirs() }

    /**
     * Identity/state lives in filesDir/aether, never beside the
     * executable: the WARP identity files Aether writes there must
     * survive updates and stay private. Delay-test probes get an
     * ephemeral copy so a probe can run beside a live Aether session
     * (and beside other probes) without two processes writing the same
     * identity files.
     */
    private fun stateDir(c: Context, probeCopy: Boolean): Pair<File, File?> {
        val dir = identityDir(c)
        if (!probeCopy) return dir to null
        val copy =
            File(c.filesDir, "aether-probe-" + System.nanoTime()).apply { mkdirs() }
        dir.listFiles()?.filter { it.isFile }?.forEach {
            runCatching { it.copyTo(File(copy, it.name), overwrite = true) }
        }
        return copy to copy
    }

    private fun builder(c: Context, args: List<String>, dir: File): ProcessBuilder {
        val bin = Aether.binary(c)
        check(bin.isFile) { Aether.unavailableReason(c) }
        bin.setExecutable(true, false)
        val pb =
            ProcessBuilder(listOf(bin.absolutePath) + args)
                .directory(dir)
                .redirectErrorStream(false)
        /**
         * A clean environment for every Aether run: no inherited
         * system-proxy variables (our own proxy may already be set when
         * probing) and no AETHER_* overrides that could silently change
         * the profile's settings.
         */
        val env = pb.environment()
        env.keys
            .filter { key ->
                val name = key.uppercase()
                name.startsWith("AETHER_") ||
                    name in
                        setOf(
                            "HTTP_PROXY",
                            "HTTPS_PROXY",
                            "ALL_PROXY",
                            "SOCKS_PROXY",
                            "NO_PROXY",
                            "RUST_LOG",
                        )
            }
            .forEach { env.remove(it) }
        // Android has no writable /tmp; Rust's temp_dir honours TMPDIR.
        env["TMPDIR"] = c.cacheDir.absolutePath
        return pb
    }

    private fun spawn(c: Context, args: List<String>, dir: File, port: Int, nodeId: String, probeDir: File?): AetherSession {
        val process =
            try {
                builder(c, args, dir).start()
            } catch (e: Exception) {
                probeDir?.deleteRecursively()
                throw IllegalStateException(
                    "Aether core could not start. Check that the bundled binary is present and executable.",
                    e,
                )
            }
        return AetherSession(nodeId, process, port, probeDir)
    }

    private fun freePort(): Int = ServerSocket(0).use { it.localPort }

    private fun socksReady(port: Int): Boolean =
        try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress("127.0.0.1", port), 800)
                socket.soTimeout = 800
                socket.getOutputStream().write(byteArrayOf(5, 1, 0))
                socket.getOutputStream().flush()
                val reply = ByteArray(2)
                var read = 0
                while (read < 2) {
                    val n = socket.getInputStream().read(reply, read, 2 - read)
                    if (n < 0) break
                    read += n
                }
                read == 2 && reply[0] == 5.toByte() && reply[1] == 0.toByte()
            }
        } catch (_: Exception) {
            false
        }

    /**
     * Start Aether and wait until its SOCKS5 greeting answers: the
     * proxy only opens once the tunnel is validated end to end, so a
     * successful greeting means traffic can flow.
     */
    private fun start(
        c: Context,
        node: Node,
        settings: AetherSettings,
        probeCopy: Boolean,
        cancel: AtomicBoolean,
        register: (AetherSession?) -> Unit,
    ): AetherSession {
        val problem = Aether.error(settings)
        check(problem.isEmpty()) { problem }
        val unavailable = Aether.unavailableReason(c)
        check(unavailable.isEmpty()) { unavailable }
        return startChild(c, node, probeCopy, cancel, register, "Aether") { dir ->
            val port = freePort()
            settings.args(port, File(dir, "aether.toml").absolutePath) to port
        }
    }

    /**
     * Psiphon profiles run the same child process (the Aether core
     * driving the official psiphon-tunnel-core helper), with the
     * partner Aether profile's settings for the Aether chain modes.
     */
    private fun startPsiphon(
        c: Context,
        node: Node,
        partner: Node?,
        probeCopy: Boolean,
        cancel: AtomicBoolean,
        register: (AetherSession?) -> Unit,
    ): AetherSession {
        val settings = Psiphon.settingsOf(node)
        val problem = Psiphon.error(settings)
        check(problem.isEmpty()) { problem }
        if (settings.needsAether)
            check(partner != null && Aether.isAether(partner)) {
                "The Aether profile for this Psiphon chain was not found. Edit the profile and choose it again."
            }
        val unavailable = Psiphon.unavailableReason(c, settings)
        check(unavailable.isEmpty()) { unavailable }
        return startChild(c, node, probeCopy, cancel, register, "Psiphon") { dir ->
            Psiphon.childArgs(
                c,
                settings,
                partner,
                freePort(),
                freePort(),
                File(dir, "aether.toml").absolutePath,
            )
        }
    }

    private fun startChild(
        c: Context,
        node: Node,
        probeCopy: Boolean,
        cancel: AtomicBoolean,
        register: (AetherSession?) -> Unit,
        label: String,
        build: (File) -> Pair<List<String>, Int>,
    ): AetherSession {
        val (dir, probeDir) = stateDir(c, probeCopy)
        val (args, port) = build(dir)
        val session = spawn(c, args, dir, port, node.id, probeDir)
        register(session)
        val started = System.currentTimeMillis()
        try {
            while (true) {
                if (cancel.get()) throw AetherCancelled()
                if (!session.alive()) {
                    val log = session.lastLog()
                    error(
                        if (log.isEmpty())
                            "$label stopped during startup. Check the network and profile settings."
                        else "$label stopped during startup: $log"
                    )
                }
                if (socksReady(port)) return session
                if (System.currentTimeMillis() - started > Aether.READY_TIMEOUT_MS) {
                    val log = session.lastLog()
                    error(
                        "$label did not find a working gateway in time. Try another protocol or scan mode." +
                            if (log.isEmpty()) "" else " Last log: $log"
                    )
                }
                Thread.sleep(250)
            }
        } catch (e: Throwable) {
            register(null)
            session.stop()
            throw e
        }
    }

    /**
     * Tunnel session: started before sing-box, killed on disconnect,
     * server switch and core failure (TunnelService owns that order).
     * Reset by the caller before the connect attempt begins, so a
     * cancel that lands before the child spawns is never lost.
     */
    fun resetConnectCancel() = connectCancel.set(false)

    fun resetOpCancel() = opCancel.set(false)

    fun resetProbeCancel() = probeCancel.set(false)

    fun startTunnel(c: Context, node: Node, partner: Node? = null): Int {
        stopTunnel()
        val session =
            if (Psiphon.isPsiphon(node))
                startPsiphon(c, node, partner, false, connectCancel) { tunnel = it }
            else start(c, node, Aether.settingsOf(node), false, connectCancel) { tunnel = it }
        tunnel = session
        Thread {
                while (session.alive()) Thread.sleep(500)
                if (tunnel === session) {
                    tunnel = null
                    onTunnelStopped?.invoke(session.lastLog())
                }
            }
            .apply { isDaemon = true }
            .start()
        return session.port
    }

    fun stopTunnel() {
        val session = tunnel
        tunnel = null
        session?.stop()
    }

    /**
     * Power button while connecting: flag first, then kill the child so
     * the scan unwinds at once instead of waiting out the poll.
     */
    fun cancelConnect() {
        connectCancel.set(true)
        val session = tunnel
        tunnel = null
        session?.stop()
    }

    /**
     * Endpoint scan, like PattNG's Aether editor: run the core with the
     * profile's own settings and no manual peer, let it scan for and
     * validate a gateway (SOCKS5 only opens once traffic flows), read
     * the endpoint it selected from its log, then stop it. The caller
     * fills the manual-peer field with the result, so later connections
     * skip the scan. Cancellable through the op flag.
     */
    fun scan(c: Context, settings: AetherSettings): String {
        guardOp()
        val session =
            start(
                c,
                Node("", "Aether", "aether", "", 0, "{}"),
                settings.copy(peer = ""),
                false,
                opCancel,
            ) { op = it }
        /**
         * The endpoint line is logged before SOCKS5 opens, but the log
         * drain threads can lag a moment behind the greeting.
         */
        var endpoint: String? = null
        val deadline = System.currentTimeMillis() + 2000
        while (endpoint == null && System.currentTimeMillis() < deadline) {
            endpoint = Aether.scannedEndpoint(settings.protocol, session.lines())
            if (endpoint == null) Thread.sleep(100)
        }
        op = null
        session.stop()
        return endpoint ?: error("Aether scan did not report an endpoint")
    }

    /**
     * Generate/renew WARP keys, like PattNG's WARP keys page: the
     * core's --register run registers fresh identities and exits
     * without a scan or tunnel. It never replaces an existing identity
     * file, so the run happens in a scratch directory and the new
     * files are moved over the old ones only once registration has
     * fully succeeded — a failed or cancelled run leaves the keys in
     * use untouched.
     */
    fun registerKeys(c: Context, kind: String, fragment: Boolean, ech: Boolean) {
        val files = Aether.keyFiles(kind) ?: error("Invalid Aether key kind")
        guardOp()
        val unavailable = Aether.unavailableReason(c)
        check(unavailable.isEmpty()) { unavailable }
        val dir = identityDir(c)
        val scratch =
            File(
                c.filesDir,
                "aether-keys-" + android.os.Process.myPid() + "-" + System.nanoTime(),
            )
                .apply { mkdirs() }
        try {
            val args = mutableListOf("--register", kind, "--config", File(scratch, "aether.toml").absolutePath)
            if (fragment) args += "--fragment"
            if (ech) {
                args += "--ech"
                args += "auto"
            }
            val session = spawn(c, args, scratch, 0, "", null)
            op = session
            try {
                val started = System.currentTimeMillis()
                while (session.alive()) {
                    if (opCancel.get()) throw AetherCancelled()
                    if (System.currentTimeMillis() - started > Aether.READY_TIMEOUT_MS)
                        error("WARP key generation timed out")
                    Thread.sleep(200)
                }
                if (opCancel.get()) throw AetherCancelled()
                if (session.exitCode() != 0)
                    error("WARP key generation failed. Check the network and try again.")
                if (files.any { !File(scratch, it).isFile }) {
                    if (opCancel.get()) throw AetherCancelled()
                    error("WARP key generation failed. Check the network and try again.")
                }
            } finally {
                op = null
                session.stop()
            }
            for (file in files) {
                val from = File(scratch, file)
                val target = File(dir, file)
                if (!from.renameTo(target)) {
                    from.copyTo(target, overwrite = true)
                    from.delete()
                }
            }
        } finally {
            scratch.deleteRecursively()
        }
    }

    fun cancelOp() {
        opCancel.set(true)
        val session = op
        op = null
        session?.stop()
    }

    /**
     * Scan and key generation must not disturb a live Aether session
     * (same identity files) or a connect still in flight.
     */
    private fun guardOp() {
        if (tunnel?.alive() == true)
            error("Disconnect Aether before scanning or generating keys.")
    }

    /**
     * Delay-test probe: ephemeral identity copy beside any live
     * session; the caller measures a URL request through its SOCKS5.
     */
    fun startProbe(c: Context, node: Node, partner: Node? = null): AetherSession {
        val session =
            if (Psiphon.isPsiphon(node))
                startPsiphon(c, node, partner, true, probeCancel) { probe = it }
            else start(c, node, Aether.settingsOf(node), true, probeCancel) { probe = it }
        probe = session
        return session
    }

    fun stopProbe(session: AetherSession) {
        if (probe === session) probe = null
        session.stop()
    }

    fun cancelProbe() {
        probeCancel.set(true)
        val session = probe
        probe = null
        session?.stop()
    }
}
