/**
 * Main view model: state, subscriptions, connection and testing.
 * The UI observes its single ScreenState flow.
 */
package com.pira.veloce

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

/** Delay-test result for one node. */
data class Delay(
    val median: Int? = null,
    val success: Int = 0,
    val busy: Boolean = false,
    val range: String = "",
    val problem: String? = null,
) {
    val label
        get() =
            when {
                busy -> "Testing…"
                median != null -> "$median ms"
                else -> if (problem == "Stopped") "Stopped" else "No ping"
            }
}

/** One installed app, for the per-app proxy picker. */
data class Installed(val id: String, val label: String, val icon: android.graphics.Bitmap? = null)

/** The single UI state the screens observe. */
data class ScreenState(
    val profile: Profile = Profile(),
    val loading: Boolean = true,
    val busy: Boolean = false,
    val locked: Boolean = false,
    val apps: List<Installed>? = null,
    val ping: Map<String, Delay> = emptyMap(),
    val testing: Boolean = false,
    val update: UpdateState = UpdateState(),
    val core: String = "Loading…",
    val message: String? = null,
    val imports: Int = 0,
)

/** Main view model (see the file header). */
class VeloceModel(private val app: Application) : AndroidViewModel(app) {
    private val state = MutableStateFlow(ScreenState())
    val ui = state.asStateFlow()
    private val pending = MutableStateFlow<Incoming?>(null)
    private var reconnectJob: Job? = null

    /*
     * Latest policy save waiting for the in-flight one. Autosave
     * (Routing/Settings) fires while a previous save is still
     * writing; change() used to drop that edit silently and the
     * screen never retried, so routing edits and Reset could be
     * lost. Queue coalesces to the newest policy only.
     */
    private var pendingPolicy: Pair<Policy, () -> Unit>? = null

    private fun drainPendingPolicy() {
        val pending = pendingPolicy ?: return
        pendingPolicy = null
        save(pending.first, pending.second)
    }

    /** True when editing [id] changes the live chain's hops. */
    private fun affectsLive(id: String?): Boolean {
        if (id == null) return false
        val profile = state.value.profile
        if (profile.selected == id) return true
        val selected = profile.nodes.find { it.id == profile.selected }
            ?: return false
        return Chain.partnerIdOf(selected) == id
    }

    /**
     * Seamless reconnect after a tunnel-affecting settings change
     * while connected: coalesce rapid edits (typing, toggles) into
     * one reconnect, and never reconnect a tunnel the user stopped.
     */
    private fun scheduleReconnect() {
        reconnectJob?.cancel()
        reconnectJob =
            viewModelScope.launch {
                delay(1200)
                val phase = Tunnel.live.value.phase
                if (phase == Phase.ON || phase == Phase.STARTING)
                    Tunnel.reconnect(app)
            }
    }
    val incoming = pending.asStateFlow()

    fun clearLink() {
        pending.value = null
    }

    fun offerLink(text: String) {
        val value = Subscriptions.read(text)
        if (value == null) message("Invalid subscription link. Use HTTP or HTTPS.")
        else pending.value = value
    }

    private val testJobs = mutableSetOf<Job>()

    /** Session (node + start time) the Home ping already ran for. */
    private var homePingKey = ""
    private val testEpoch = java.util.concurrent.atomic.AtomicLong()
    private val testSerial = java.util.concurrent.atomic.AtomicLong()
    private val testOwners = java.util.concurrent.ConcurrentHashMap<String, Long>()

    private val slots = Semaphore(3)
    private val http =
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .callTimeout(30, TimeUnit.SECONDS)
            .followSslRedirects(false)
            .build()

    init {
        viewModelScope.launch {
            try {
                val p =
                    withContext(Dispatchers.IO) {
                        Vault.read(app).also { warmStrings(it.policy.language) }
                    }
                /*
                 * Show the UI as soon as the profiles are read.
                 * Native core setup (loading the Go library and
                 * starting its front service) used to gate this
                 * just to fill in the About version string, which
                 * froze cold start on mid-range phones such as
                 * the Redmi Note 10; the version is a constant,
                 * and the core warms up below, off the startup
                 * path. Every core user (parse, delay test,
                 * connect) ensures setup itself, so nothing waits
                 * for the warm-up.
                 */
                state.update {
                    it.copy(profile = p, loading = false, core = Core.VERSION)
                }
                watchHomePing()
                viewModelScope.launch {
                    // Let the first frames draw before competing
                    // for CPU with core setup, the update check
                    // and any expired-subscription refresh.
                    delay(2500)
                    val ready =
                        withContext(Dispatchers.IO) {
                            runCatching { Core.coreVersion(app) }.isSuccess
                        }
                    if (!ready) state.update { it.copy(core = "Unavailable") }
                    if (p.policy.autoUpdate) checkUpdates()
                    if (p.policy.refresh && Tunnel.live.value.phase == Phase.OFF) {
                        val expired =
                            p.sources.filter {
                                it.url.isNotBlank() &&
                                    System.currentTimeMillis() - it.updated > 86400000L
                            }
                        if (expired.isNotEmpty()) refresh(expired)
                    }
                }
            } catch (_: Exception) {
                state.value =
                    ScreenState(
                        loading = false,
                        locked = true,
                        message = "Could not open encrypted profiles. Your data was left untouched.",
                    )
            }
        }
    }

    /**
     * Home ping: once a connection is up, measure the connected
     * config once and show the result as a ping button under
     * the power button on Home (replacing the "Tap to
     * disconnect" text there); tapping it re-runs the test. Only for
     * configs that have a delay test at all (endpoint/Tor
     * profiles show nothing), and only once per session, so tab
     * switches and recompositions never re-test by themselves.
     */
    private fun watchHomePing() {
        viewModelScope.launch {
            Tunnel.live.collect { session ->
                if (session.phase != Phase.ON) return@collect
                val key = session.id + "@" + session.started
                if (key == homePingKey) return@collect
                homePingKey = key
                val node =
                    state.value.profile.nodes.find { it.id == session.id }
                        ?: return@collect
                if (VpnProfiles.hasNoDelayTest(node)) return@collect
                // Let the tunnel settle before the first probe.
                delay(600)
                if (Tunnel.live.value.let {
                        it.phase == Phase.ON && it.id == session.id &&
                            it.started == session.started
                    }
                )
                    measure(listOf(node))
            }
        }
    }

    fun message(text: String?) {
        state.update { it.copy(message = text) }
    }

    private fun change(
        error: String,
        transform: (Profile) -> Pair<Profile, String?>,
        after: (() -> Unit)? = null,
        allowConnected: Boolean = false,
        afterFailure: (() -> Unit)? = null,
    ) {
        val old = state.value
        if (old.locked || old.loading || old.busy) return
        if (old.testing) stopTesting()
        if (!allowConnected && Tunnel.live.value.phase != Phase.OFF) {
            message("Disconnect before changing this setting.")
            return
        }
        state.update { it.copy(busy = true) }
        viewModelScope.launch {
            try {
                val (p, note) =
                    withContext(Dispatchers.IO) {
                        val (next, info) = transform(old.profile)
                        check(next.sources.sumOf { it.nodes.size } <= 3000)
                        val valid = next.nodes.map { it.id }.toSet()
                        val fixed =
                            next.copy(
                                selected = if (next.selected in valid) next.selected else "",
                            )
                        Vault.write(app, fixed)
                        fixed to info
                    }
                /*
                 * Only a change to the delay test itself (URL,
                 * warm/cold, timeout, test type) invalidates the
                 * measured pings. Clearing them for every policy
                 * change wiped the Home ping on a theme, accent
                 * or language change while homePingKey still
                 * marked this session as measured, so Home sat
                 * on "Testing…" until the ping was tapped by
                 * hand. When the delay settings do change, forget
                 * the measured session too, so the connected
                 * config is measured again by itself.
                 */
                val delayChanged =
                    !old.profile.policy.delayConfigEquals(p.policy)
                if (delayChanged) homePingKey = ""
                state.update {
                    it.copy(
                        profile = p,
                        busy = false,
                        message = note,
                        ping =
                            if (delayChanged) emptyMap()
                            else p.nodes.mapTo(HashSet()) { node -> node.id }.let { ids ->
                                it.ping.filterKeys { id -> id in ids }
                            },
                    )
                }
                after?.invoke()
            } catch (e: ImportError) {
                state.update { it.copy(busy = false, message = e.message) }
                afterFailure?.invoke()
            } catch (_: LinkageError) {
                state.update {
                    it.copy(busy = false, message = "The native library is missing for this CPU.")
                }
                afterFailure?.invoke()
            } catch (_: Exception) {
                state.update { it.copy(busy = false, message = error) }
                afterFailure?.invoke()
            }
        }
    }

    fun save(policy: Policy, after: () -> Unit) {
        if (policy.serviceMode == "proxy" &&
            (policy.proxyPort !in 1024..65535 ||
                policy.proxyPort in setOf(17078, 17079))
        ) {
            message("Proxy mode needs a local port from 1024 to 65535.")
            return
        }
        val ruleProblem =
            policy.customRules.firstNotNullOfOrNull {
                RoutingRules.error(it).takeIf { problem -> problem.isNotEmpty() }
            }
        if (ruleProblem != null) {
            message(ruleProblem)
            return
        }
        if (
            policy.shareLan &&
                (policy.lanPort !in 1024..65535 ||
                    policy.lanPort in setOf(17078, 17079, 12334) ||
                    (policy.serviceMode == "proxy" &&
                        policy.lanPort == policy.proxyPort) ||
                    (policy.lanAuth &&
                        (policy.lanUsername.isBlank() ||
                            policy.lanUsername.any {
                                it.isWhitespace() || it == ':'
                            } ||
                            policy.lanPassword.length !in 4..128)))
        ) {
            message(
                "LAN sharing needs a free port from 1024 to 65535; with authentication on, a username and a password of 4–128 characters."
            )
            return
        }
        /**
         * Settings never require a manual disconnect: appearance,
         * language and other non-tunnel changes apply live, and a
         * tunnel-affecting change reconnects seamlessly by itself.
         */
        if (state.value.busy) {
            // Coalesce: only the newest autosave/reset is kept, and
            // it runs right after the in-flight save finishes.
            pendingPolicy = policy to after
            return
        }
        val oldPolicy = state.value.profile.policy
        val wasConnected = Tunnel.live.value.phase != Phase.OFF
        change(
            "Check DNS, MTU, Mux, fragment delay, test URL and app selection.",
            { p ->
                check(policy.mode != "only" || policy.packages.isNotEmpty())
                Core.validatePolicy(policy.json().toString())
                p.copy(policy = policy) to "Settings saved"
            },
            {
                after()
                if (wasConnected && !oldPolicy.tunnelConfigEquals(policy))
                    scheduleReconnect()
                drainPendingPolicy()
            },
            allowConnected = true,
            afterFailure = { drainPendingPolicy() },
        )
    }

    fun select(id: String, after: () -> Unit) {
        val wasConnected = Tunnel.live.value.phase == Phase.ON
        change(
            "Could not save your selection.",
            { p -> p.copy(selected = id) to null },
            {
                after()
                if (wasConnected) Tunnel.reconnect(app)
            },
            allowConnected = true,
        )
    }

    fun editSource(src: Source, name: String, url: String) =
        change(
            "Could not edit the subscription.",
            { p ->
                p.copy(
                    sources =
                        p.sources.map {
                            if (it.id == src.id)
                                it.copy(
                                    name = name.ifBlank { it.name },
                                    // A local subscription never gains a URL.
                                    url = if (it.local) "" else url.trim(),
                                )
                            else it
                        }
                ) to "Subscription updated"
            },
            allowConnected = true,
        )

    /**
     * Create an empty local subscription (a named group with no URL).
     * Configs are added into it afterwards, one by one or as a list.
     */
    fun createLocalSubscription(name: String) =
        change(
            "Could not create the local subscription.",
            { p ->
                val source =
                    Source(
                        UUID.randomUUID().toString(),
                        name.trim().take(60).ifBlank { "Local subscription" },
                        "",
                        System.currentTimeMillis(),
                        emptyList(),
                        manual = false,
                        local = true,
                    )
                p.copy(sources = listOf(source) + p.sources) to
                    "Local subscription created"
            },
            allowConnected = true,
        )

    fun remove(src: Source) =
        change(
            "Could not remove the source.",
            { p -> p.copy(sources = p.sources.filterNot { it.id == src.id }) to "Source removed" },
        )

    fun moveSource(src: Source, delta: Int) =
        change(
            "Could not reorder the groups.",
            { p -> p.moveSource(src.id, delta) to null },
            allowConnected = true,
        )

    /**
     * Delete one config from its edit dialog (confirmed there).
     * Deleting the config the tunnel is running stops the tunnel
     * first; every other config and source stays as it was.
     */
    fun removeNode(source: Source, node: Node) {
        if (
            Tunnel.live.value.phase != Phase.OFF &&
                (state.value.profile.selected == node.id ||
                    Tunnel.live.value.id == node.id)
        )
            Tunnel.stop(app)
        change(
            "Could not delete this config.",
            { p -> p.withoutNode(source, node) to "Config deleted" },
            allowConnected = true,
        )
    }

    private fun limited(input: InputStream): String {
        val buf = ByteArray(8192)
        val out = ByteArrayOutputStream()
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            check(n + out.size() <= 4194304)
            out.write(buf, 0, n)
        }
        return out.toString("UTF-8")
    }

    /** Subscription body plus provider account info from headers. */
    private fun fetch(url: String): Pair<String, SubscriptionInfo?> {
        val u = Subscriptions.checked(url)
        val req =
            Request.Builder()
                .url(u)
                .header("User-Agent", "Veloce/" + BuildConfig.VERSION_NAME)
                .build()
        return http.newCall(req).execute().use { r ->
            check(r.isSuccessful && (!u.isHttps || r.request.url.isHttps))
            val body = checkNotNull(r.body).byteStream().use(::limited)
            val headers = r.headers.names().associateWith { r.header(it).orEmpty() }
            body to SubscriptionInfo.parse(headers, body)
        }
    }

    private fun parse(text: String, name: String = ""): Pair<List<Node>, String> {
        val data = JSONObject(Core.parseFeed(app, text, name))
        val nodes = data.getJSONArray("Nodes").objects().map { Node.read(it) }
        check(nodes.isNotEmpty())
        if (data.optBoolean("AmneziaWG")) return nodes to "AmneziaWG server imported"
        if (data.optBoolean("WireGuard")) return nodes to "WireGuard server imported"
        if (data.optBoolean("Aether")) return nodes to "Aether profile imported"
        val vpnKind = data.optString("VpnKind")
        if (vpnKind.isNotBlank())
            return nodes to (VpnProfiles.displayName(vpnKind) + " profile imported")
        return nodes to
            (nodes.size.toString() +
                " servers · " +
                data.optInt("Skipped") +
                " skipped · " +
                data.optInt("Repeated") +
                " duplicates")
    }

    /**
     * Remote subscriptions become their own source. Every local import
     * (text, file, QR, clipboard) goes into the local subscription the
     * user picked, or a new one they named.
     */
    fun add(
        name: String,
        raw: String,
        uri: Uri?,
        remote: Boolean,
        consentHttp: Boolean,
        targetId: String? = null,
        targetName: String = "",
    ) {
        change(
            "Import failed. Check the URL, server format and size (4 MiB per feed, 3,000 total servers).",
            { p ->
                val url =
                    if (remote)
                        Subscriptions.checked(raw)
                            .also { require(it.isHttps || consentHttp) }
                            .toString()
                    else ""
                var fetchedInfo: SubscriptionInfo? = null
                val body =
                    when {
                        uri != null ->
                            checkNotNull(app.contentResolver.openInputStream(uri)).use(::limited)
                        remote -> fetch(url).also { fetchedInfo = it.second }.first
                        else -> raw
                    }
                if (fetchedInfo == null && !remote)
                    fetchedInfo = SubscriptionInfo.parse(emptyMap(), body)
                /**
                 * A picked file names the server after the file
                 * (wg0.conf -> wg0, home.ovpn -> home) unless the user
                 * typed a name. Detection itself is by content.
                 */
                val fileName =
                    uri?.let {
                        runCatching {
                            app.contentResolver
                                .query(
                                    it,
                                    arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
                                    null,
                                    null,
                                    null,
                                )
                                ?.use { cursor ->
                                    if (cursor.moveToFirst()) cursor.getString(0) else null
                                }
                        }.getOrNull()
                    }.orEmpty()
                val confName =
                    listOf(
                            ".conf", ".ovpn", ".txt", ".json", ".yaml", ".yml",
                            ".sswan", ".mobileconfig", ".xml",
                        )
                        .firstOrNull { fileName.endsWith(it, true) }
                        ?.let { fileName.dropLast(it.length).trim() }
                        .orEmpty()
                val (nodes, info) = parse(body, name.trim().ifBlank { confName })
                if (!remote) {
                    p.withLocalNodes(nodes, targetId, targetName) to info
                } else {
                    val prev = p.sources.find { it.url == url }
                    val title =
                        name.trim().take(60).ifBlank {
                            fetchedInfo?.title?.takeIf { it.isNotBlank() }
                                ?: prev?.name
                                ?: url.toHttpUrlOrNull()?.host
                                ?: "Local import " + (p.sources.size + 1)
                        }
                    val src =
                        Source(
                            prev?.id ?: UUID.randomUUID().toString(),
                            title,
                            url,
                            System.currentTimeMillis(),
                            nodes,
                            info = fetchedInfo ?: prev?.info,
                        )
                    p.copy(
                        sources = listOf(src) + p.sources.filterNot { it.id == src.id },
                        selected =
                            if (p.nodes.isEmpty()) nodes.first().id else p.selected,
                    ) to info
                }
            },
            { state.update { it.copy(imports = it.imports + 1) } },
            allowConnected = true,
        )
    }

    fun saveManual(
        title: String,
        raw: String,
        kind: String,
        previous: Source?,
        previousNode: Node? = null,
        targetId: String? = null,
        targetName: String = "",
        chain: ChainSettings = ChainSettings(),
    ) {
        val wasConnected = Tunnel.live.value.phase == Phase.ON
        change(
            "Invalid configuration. Check required fields, types and references. Local files, extra listeners and services are unavailable.",
            { p ->
                val parsed =
                    Node.read(JSONObject(Core.manualNode(app, raw, kind, title.trim().take(80))))
                /**
                 * Editing keeps the node id, so the selection and the
                 * rest of its local subscription stay exactly as they were.
                 */
                val identified =
                    if (previousNode != null) parsed.copy(id = previousNode.id) else parsed
                /*
                 * Universal chain (default alone): stored Android-side
                 * in _chain, never in the core outbound. A config that
                 * already carries its own detour is never silently
                 * re-detoured — the save is refused with the reason.
                 */
                if (chain.chained) {
                    check(
                        kind != "config" &&
                            !Aether.isAether(identified) &&
                            !Psiphon.isPsiphon(identified) &&
                            !Tor.isTor(identified)
                    ) { "This config cannot carry a chain here" }
                    check(!Chain.hasImportedDetour(identified)) {
                        "This config already has its own detour. Remove the chain or edit the detour in JSON first."
                    }
                    val partner = p.nodes.find { it.id == chain.partnerId }
                    val problem = Chain.error(chain, identified.id, partner)
                    check(problem.isEmpty()) { problem }
                }
                val saved = Chain.withChain(identified, chain)
                val next =
                    if (previous != null) p.replacingNode(previous, previousNode, saved)
                    else p.withLocalNodes(listOf(saved), targetId, targetName)
                next.copy(
                    selected =
                        when {
                            previous == null && p.nodes.isEmpty() -> saved.id
                            previous != null && p.selected == (previousNode?.id ?: previous.nodes.firstOrNull()?.id) ->
                                saved.id
                            else -> next.selected
                        }
                ) to "Profile saved"
            },
            {
                state.update { it.copy(imports = it.imports + 1) }
                if (wasConnected) Tunnel.reconnect(app)
            },
            allowConnected = true,
        )
    }

    /**
     * Add or edit an Aether profile. Editing preserves the source, the
     * stable aether_id and the current selection; settings apply on
     * reconnect, so a live session is left alone. A new profile goes
     * into the chosen local subscription.
     */
    fun saveAether(
        name: String,
        settings: AetherSettings,
        previous: Source?,
        previousNode: Node?,
        targetId: String? = null,
        targetName: String = "",
    ) {
        val wasConnected = Tunnel.live.value.phase == Phase.ON
        val live = affectsLive(previousNode?.id)
        change(
            "Invalid Aether profile",
            { p ->
                val problem = Aether.error(settings)
                check(problem.isEmpty()) { problem }
                val chain =
                    ChainSettings(
                        settings.chainMode,
                        settings.chainPartnerId,
                        settings.chainPartnerName,
                    )
                if (chain.chained) {
                    val partner = p.nodes.find { it.id == chain.partnerId }
                    val chainProblem =
                        Chain.error(
                            chain,
                            previousNode?.id.orEmpty(),
                            partner,
                            selfIsAether = true,
                            selfAetherProtocol = settings.protocol,
                        )
                    check(chainProblem.isEmpty()) { chainProblem }
                }
                val id = previousNode?.id ?: UUID.randomUUID().toString()
                val saved = Aether.node(name, settings, id)
                val next =
                    if (previous != null) p.replacingNode(previous, previousNode, saved)
                    else p.withLocalNodes(listOf(saved), targetId, targetName)
                next to "Profile saved"
            },
            {
                state.update { it.copy(imports = it.imports + 1) }
                // Editing the selected Aether profile or the Aether
                // hop of the live chain reconnects with the new
                // settings; an unrelated profile leaves it alone.
                if (wasConnected && live) Tunnel.reconnect(app)
            },
            allowConnected = true,
        )
    }

    /**
     * Add or edit a VPN endpoint profile (WireGuard, OpenConnect,
     * OpenVPN, IKEv2, SSTP, MASQUE or Tailscale). The endpoint
     * JSON is validated by the Hiddify (x-ray, sing-box) core parser before
     * anything is stored; credentials stay in the encrypted vault.
     */
    fun saveVpn(
        name: String,
        settings: VpnSettings,
        previous: Source?,
        previousNode: Node?,
        targetId: String?,
        targetName: String,
        chain: ChainSettings = ChainSettings(),
    ) {
        val wasConnected = Tunnel.live.value.phase == Phase.ON
        change(
            "Invalid VPN profile. Check the server and credentials.",
            { p ->
                val problem = VpnProfiles.error(settings)
                check(problem.isEmpty()) { problem }
                val endpoint = VpnProfiles.endpoint(name, settings)
                val parsed =
                    Node.read(
                        JSONObject(
                            Core.manualNode(
                                app,
                                endpoint.toString(),
                                "endpoint",
                                name.trim().take(60),
                            )
                        )
                    )
                val saved =
                    if (previousNode != null) {
                        /**
                         * Keep dependencies (e.g. WireGuard .conf DNS
                         * servers) the simple form does not show, and
                         * point their detour at the renamed endpoint.
                         */
                        val oldWrapped = JSONObject(previousNode.outbound)
                        val deps = oldWrapped.optJSONObject("_deps")
                        if (deps == null) parsed.copy(id = previousNode.id)
                        else {
                            val oldTag =
                                oldWrapped.optJSONObject("_endpoint")
                                    ?.optString("tag").orEmpty()
                            val newTag =
                                JSONObject(parsed.outbound)
                                    .optJSONObject("_endpoint")
                                    ?.optString("tag").orEmpty()
                            for (key in listOf("outbounds", "endpoints", "dns")) {
                                val arr = deps.optJSONArray(key) ?: continue
                                for (i in 0 until arr.length()) {
                                    val dep = arr.optJSONObject(i) ?: continue
                                    if (oldTag.isNotBlank() &&
                                        dep.optString("detour") == oldTag
                                    )
                                        dep.put("detour", newTag)
                                }
                            }
                            parsed.copy(
                                id = previousNode.id,
                                outbound =
                                    JSONObject(parsed.outbound)
                                        .put("_deps", deps)
                                        .toString(),
                            )
                        }
                    } else parsed
                if (chain.chained) {
                    val partner = p.nodes.find { it.id == chain.partnerId }
                    val problem = Chain.error(chain, saved.id, partner)
                    check(problem.isEmpty()) { problem }
                }
                val chained = Chain.withChain(saved, chain)
                val next =
                    if (previous != null)
                        p.replacingNode(previous, previousNode, chained)
                    else p.withLocalNodes(listOf(chained), targetId, targetName)
                next to "Profile saved"
            },
            {
                state.update { it.copy(imports = it.imports + 1) }
                if (wasConnected && previous != null) Tunnel.reconnect(app)
            },
            allowConnected = true,
        )
    }

    /**
     * Save the username/password asked at connect time for an
     * OpenVPN profile that had none (auth-user-pass .ovpn import).
     * The endpoint is validated by the core parser before storing,
     * and every other imported field is kept as-is.
     */
    fun saveOpenVpnCredentials(
        node: Node,
        username: String,
        password: String,
        after: () -> Unit,
    ) {
        change(
            "Invalid VPN profile. Check the server and credentials.",
            { p ->
                val source =
                    p.sources.firstOrNull { s -> s.nodes.any { it.id == node.id } }
                check(source != null)
                val saved = VpnProfiles.withCredentials(node, username, password)
                Core.manualNode(
                    app,
                    VpnProfiles.endpointJson(saved),
                    "endpoint",
                    saved.name,
                )
                p.replacingNode(source, node, saved) to null
            },
            after,
            allowConnected = true,
        )
    }

    /**
     * Add or edit a Psiphon profile/chain. Editing preserves the node
     * id, its source and the selection; a new profile goes into the
     * chosen local subscription.
     */
    fun savePsiphon(
        name: String,
        settings: PsiphonSettings,
        previous: Source?,
        previousNode: Node?,
        targetId: String?,
        targetName: String,
    ) {
        val wasConnected = Tunnel.live.value.phase == Phase.ON
        change(
            "Invalid Psiphon profile. Check the chain direction and partner.",
            { p ->
                val problem = Psiphon.error(settings)
                check(problem.isEmpty()) { problem }
                if (settings.needsPartner) {
                    val partner = p.nodes.find { it.id == settings.partnerId }
                    check(partner != null) {
                        "The other hop for this Psiphon chain was not found. Edit the profile and choose it again."
                    }
                    check(partner.id != previousNode?.id) {
                        "Choose the other hop for this Psiphon chain"
                    }
                    /*
                     * A partner with its own saved chain is allowed:
                     * in this chain it runs alone as one hop and its
                     * saved chain stays untouched.
                     */
                    check(
                        when {
                            settings.needsAether -> Aether.isAether(partner)
                            settings.needsTor -> Tor.isTor(partner)
                            // Server-after / Psiphon-after also accept
                            // a Tor profile as the other hop.
                            else ->
                                Psiphon.isServerPartner(partner) ||
                                    Tor.isTor(partner)
                        }
                    ) { "Choose the other hop for this Psiphon chain" }
                    if (settings.mode == "aether-after" &&
                        Aether.settingsOf(partner).protocol in
                            setOf("wg", "gool-classic")
                    )
                        error(
                            "Aether after another config needs a MASQUE-family protocol (MASQUE, Gool or MASQUE-in-MASQUE); WireGuard and classic Gool cannot dial through the first hop."
                        )
                    if (settings.mode in
                            setOf(
                                "server-after", "tor-after-psiphon",
                                "psiphon-after-tor", "aether-after-tor",
                            ) &&
                        Chain.hasImportedDetour(partner)
                    )
                        error(
                            "The other config already has its own detour, so it cannot be the exit hop. Choose another config or remove its detour in JSON first."
                        )
                }
                if (settings.exitsViaCoreOutbound)
                    Core.validatePsiphonOutbound(app, settings)
                val saved =
                    Psiphon.node(
                        name,
                        settings,
                        previousNode?.id ?: UUID.randomUUID().toString(),
                    )
                val next =
                    if (previous != null) p.replacingNode(previous, previousNode, saved)
                    else p.withLocalNodes(listOf(saved), targetId, targetName)
                next to "Profile saved"
            },
            {
                state.update { it.copy(imports = it.imports + 1) }
                if (wasConnected && previous != null) Tunnel.reconnect(app)
            },
            allowConnected = true,
        )
    }

    /**
     * Add or edit a Tor profile/chain. The Tor outbound is
     * validated by the core parser before anything is stored.
     */
    fun saveTor(
        name: String,
        settings: TorSettings,
        previous: Source?,
        previousNode: Node?,
        targetId: String?,
        targetName: String,
    ) {
        val wasConnected = Tunnel.live.value.phase == Phase.ON
        change(
            "Invalid Tor profile. Check the chain direction and partner.",
            { p ->
                val problem = Tor.error(settings)
                check(problem.isEmpty()) { problem }
                if (settings.needsPartner) {
                    val partner = p.nodes.find { it.id == settings.partnerId }
                    check(partner != null) {
                        "The other hop for this Tor chain was not found. Edit the profile and choose it again."
                    }
                    check(partner.id != previousNode?.id) {
                        "Choose the other hop for this Tor chain"
                    }
                    /*
                     * A partner with its own saved chain is allowed:
                     * in this chain it runs alone as one hop and its
                     * saved chain stays untouched.
                     */
                    check(
                        when {
                            settings.needsAether -> Aether.isAether(partner)
                            settings.needsPsiphon -> Psiphon.isPsiphon(partner)
                            // Server-after also accepts Psiphon and
                            // Aether (exit, via --upstream); Tor-after
                            // also accepts Psiphon as the first hop.
                            settings.mode == "server-after" ->
                                Psiphon.isServerPartner(partner) ||
                                    Psiphon.isPsiphon(partner) ||
                                    Aether.isAether(partner)
                            else ->
                                Psiphon.isServerPartner(partner) ||
                                    Psiphon.isPsiphon(partner)
                        }
                    ) { "Choose the other hop for this Tor chain" }
                    if (settings.mode in
                            setOf("server-after", "aether-after-tor") &&
                        Aether.isAether(partner) &&
                        Aether.settingsOf(partner).protocol in
                            setOf("wg", "gool-classic")
                    )
                        error(
                            "Aether after another config needs a MASQUE-family protocol (MASQUE, Gool or MASQUE-in-MASQUE); WireGuard and classic Gool cannot dial through the first hop."
                        )
                    if (settings.mode in
                            setOf(
                                "server-after", "tor-after-psiphon",
                                "psiphon-after-tor", "aether-after-tor",
                            ) &&
                        Chain.hasImportedDetour(partner)
                    )
                        error(
                            "The other config already has its own detour, so it cannot be the exit hop. Choose another config or remove its detour in JSON first."
                        )
                }
                Core.validateTorOutbound(app, settings)
                val saved =
                    Tor.node(
                        name,
                        settings,
                        previousNode?.id ?: UUID.randomUUID().toString(),
                    )
                val next =
                    if (previous != null) p.replacingNode(previous, previousNode, saved)
                    else p.withLocalNodes(listOf(saved), targetId, targetName)
                next to "Profile saved"
            },
            {
                state.update { it.copy(imports = it.imports + 1) }
                if (wasConnected && previous != null) Tunnel.reconnect(app)
            },
            allowConnected = true,
        )
    }

    fun refresh(sources: List<Source>) {
        change(
            "Refresh failed. Your saved servers are unchanged.",
            { p ->
                var failures = 0
                val list =
                    p.sources.map { s ->
                        if (s.url.isBlank() || s !in sources) s
                        else
                            try {
                                val (body, info) = fetch(s.url)
                                val nodes = parse(body).first
                                s.copy(
                                    updated = System.currentTimeMillis(),
                                    nodes = nodes,
                                    info = info ?: s.info,
                                    name = info?.title?.takeIf { it.isNotBlank() } ?: s.name,
                                )
                            } catch (_: Exception) {
                                failures++
                                s
                            }
                    }
                p.copy(sources = list) to
                    ("Updated " + (sources.size - failures) + " feeds · " + failures + " failed")
            },
            allowConnected = true,
        )
    }

    @Suppress("DEPRECATION")
    fun readApps() {
        viewModelScope.launch {
            val apps =
                withContext(Dispatchers.IO) {
                    val pm = app.packageManager
                    val q = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                    pm.queryIntentActivities(q, 0)
                        .mapNotNull { item ->
                            val id = item.activityInfo.packageName
                            if (id == app.packageName) null
                            else
                                Installed(
                                    id,
                                    item.loadLabel(pm).toString(),
                                    runCatching {
                                            val d = item.loadIcon(pm)
                                            val b =
                                                android.graphics.Bitmap.createBitmap(
                                                    96,
                                                    96,
                                                    android.graphics.Bitmap.Config.ARGB_8888,
                                                )
                                            val canvas = android.graphics.Canvas(b)
                                            d.setBounds(0, 0, 96, 96)
                                            d.draw(canvas)
                                            b
                                        }
                                        .getOrNull(),
                                )
                        }
                        .distinctBy { it.id }
                        .sortedBy { it.label.lowercase() }
                }
            state.update { it.copy(apps = apps) }
        }
    }

    fun checkUpdates() {
        if (state.value.update.checking) return
        state.update { it.copy(update = UpdateState("Checking GitHub…", checking = true)) }
        viewModelScope.launch {
            val result =
                withContext(Dispatchers.IO) {
                    try {
                        val req =
                            Request.Builder()
                                .url(Releases.API)
                                .header("Accept", "application/vnd.github+json")
                                .header("User-Agent", "Veloce/" + BuildConfig.VERSION_NAME)
                                .build()
                        http.newCall(req).execute().use { r ->
                            when (r.code) {
                                200 ->
                                    Releases.result(
                                        checkNotNull(r.body).byteStream().use(::limited),
                                        BuildConfig.VERSION_NAME,
                                    )
                                404 ->
                                    UpdateState(
                                        "No public release found. The repository may be private."
                                    )
                                403,
                                429 ->
                                    UpdateState(
                                        "GitHub denied access or reached its request limit."
                                    )
                                else ->
                                    UpdateState(
                                        "GitHub returned HTTP " + r.code + ". Try again later."
                                    )
                            }
                        }
                    } catch (_: IllegalArgumentException) {
                        UpdateState("Unrecognized release tag. See GitHub for details.")
                    } catch (_: Exception) {
                        UpdateState("Could not reach GitHub or read its response.")
                    }
                }
            state.update { it.copy(update = result) }
        }
    }

    fun stopTesting() {
        // Invalidate callbacks before touching the native core: an old run
        // must never update a row belonging to a fresh tap.
        testEpoch.incrementAndGet()
        testOwners.clear()
        val jobs = testJobs.toList()
        testJobs.clear()
        jobs.forEach { it.cancel() }
        state.update { s ->
            s.copy(testing = false, ping = s.ping.mapValues { (_, delay) ->
                if (delay.busy) Delay(problem = "Stopped") else delay
            })
        }
        Core.stopDelayTest()
    }

    fun measure(nodes: List<Node>) {
        if (state.value.busy || nodes.isEmpty() ||
            Tunnel.live.value.phase in listOf(Phase.STARTING, Phase.STOPPING)) return
        val p = state.value.profile.policy
        /**
         * VPN endpoints and Tor have no ping/Test in
         * any delay mode (URL, TCP or ICMP): they never enter a
         * test, bulk or single.
         */
        val todo = nodes.distinctBy { it.id }.filterNot {
            VpnProfiles.hasNoDelayTest(it) || state.value.ping[it.id]?.busy == true
        }
        if (todo.isEmpty()) return
        val epoch = testEpoch.get()
        val serial = testSerial.incrementAndGet()
        val todoIds = todo.mapTo(HashSet()) { it.id }
        for (id in todoIds) testOwners[id] = serial
        val profile = state.value.profile
        val snapshot =
            state.value.ping.filterKeys { id ->
                nodes.none { it.id == id && VpnProfiles.hasNoDelayTest(it) }
            }
        state.update {
            it.copy(
                testing = true,
                ping = snapshot + todo.associate { n -> n.id to Delay(busy = true) },
            )
        }
        val job =
            viewModelScope.launch(start = CoroutineStart.LAZY) {
                try {
                    val results =
                        withContext(Dispatchers.IO) {
                            ensureActive()
                            runCatching {
                                    Core.delays(app, todo, p, profile.selected, all = profile.nodes) { id, json ->
                                        /**
                                         * Show each result as it lands, like
                                         * hiddify-app's proxies page.
                                         */
                                        val delay =
                                            try {
                                                val j = JSONObject(json)
                                                if (j.has("reason") || !j.has("median"))
                                                    Delay(
                                                        problem =
                                                            j.optString("reason", "Failed")
                                                    )
                                                else
                                                    Delay(
                                                        j.getInt("median"),
                                                        j.getInt("success"),
                                                        false,
                                                        j.getInt("min").toString() +
                                                            "\u2013" +
                                                            j.getInt("max") +
                                                            " ms",
                                                    )
                                            } catch (_: Exception) {
                                                Delay(problem = "Failed")
                                            }
                                        state.update { st ->
                                            if (testEpoch.get() == epoch && testOwners[id] == serial)
                                                st.copy(ping = st.ping + (id to delay))
                                            else st
                                        }
                                    }
                                }
                                .getOrDefault(emptyMap())
                        }
                    ensureActive()
                    state.update { s ->
                        if (testEpoch.get() != epoch) return@update s
                        s.copy(
                            ping =
                                s.ping +
                                    todo.filter { testOwners[it.id] == serial }.associate { node ->
                                        node.id to
                                            try {
                                                val j = JSONObject(results[node.id] ?: "{}")
                                                if (j.has("reason") || !j.has("median"))
                                                    Delay(problem = j.optString("reason", "Failed"))
                                                else
                                                    Delay(
                                                        j.getInt("median"),
                                                        j.getInt("success"),
                                                        false,
                                                        j.getInt("min").toString() +
                                                            "–" +
                                                            j.getInt("max") +
                                                            " ms",
                                                    )
                                            } catch (_: Exception) {
                                                Delay(problem = "Failed")
                                            }
                                    }
                        )
                    }
                } finally {
                    testJobs.remove(coroutineContext[Job])
                    state.update { s ->
                        if (testEpoch.get() != epoch) return@update s
                        s.copy(
                            testing = testJobs.isNotEmpty(),
                            ping =
                                s.ping.mapValues { (id, v) ->
                                    if (v.busy && id in todoIds && testOwners[id] == serial)
                                        snapshot[id] ?: Delay(problem = "Stopped")
                                    else v
                                },
                        )
                    }
                    for (id in todoIds) testOwners.remove(id, serial)
                }
            }
        testJobs += job
        job.start()
    }

    override fun onCleared() {
        if (state.value.testing) stopTesting()
        super.onCleared()
    }
}
