// Main view model: state, subscriptions, connection and testing.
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

data class Installed(val id: String, val label: String, val icon: android.graphics.Bitmap? = null)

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

class VeloceModel(private val app: Application) : AndroidViewModel(app) {
    private val state = MutableStateFlow(ScreenState())
    val ui = state.asStateFlow()
    private val pending = MutableStateFlow<Incoming?>(null)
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
                val p = withContext(Dispatchers.IO) { Vault.read(app) }
                val version =
                    withContext(Dispatchers.IO) {
                        runCatching {
Core.coreVersion(app)
                            }
                            .getOrDefault("Unavailable")
                    }
                state.update { it.copy(profile = p, loading = false, core = version) }
                if (p.policy.autoUpdate) checkUpdates()
                if (p.policy.refresh && Tunnel.live.value.phase == Phase.OFF) {
                    val expired =
                        p.sources.filter {
                            it.url.isNotBlank() &&
                                System.currentTimeMillis() - it.updated > 86400000L
                        }
                    if (expired.isNotEmpty()) refresh(expired)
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

    fun message(text: String?) {
        state.update { it.copy(message = text) }
    }

    private fun change(
        error: String,
        transform: (Profile) -> Pair<Profile, String?>,
        after: (() -> Unit)? = null,
        allowConnected: Boolean = false,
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
                state.update {
                    it.copy(
                        profile = p,
                        busy = false,
                        message = note,
                        ping =
                            if (p.policy != old.profile.policy) emptyMap()
                            else it.ping.filterKeys { id -> p.nodes.any { node -> node.id == id } },
                    )
                }
                after?.invoke()
            } catch (e: ImportError) {
                state.update { it.copy(busy = false, message = e.message) }
            } catch (_: LinkageError) {
                state.update {
                    it.copy(busy = false, message = "The native library is missing for this CPU.")
                }
            } catch (_: Exception) {
                state.update { it.copy(busy = false, message = error) }
            }
        }
    }

    fun save(policy: Policy, after: () -> Unit) {
        if (
            policy.shareLan &&
                (policy.lanPort !in 1024..65535 || policy.lanPassword.length !in 12..128)
        ) {
            message(
                "LAN sharing needs a port from 1024 to 65535 and a password of 12–128 characters."
            )
            return
        }
        change(
            "Check DNS, MTU, Mux, fragment delay, test URL and app selection.",
            { p ->
                check(policy.mode != "only" || policy.packages.isNotEmpty())
                Core.validatePolicy(policy.json().toString())
                p.copy(policy = policy) to "Settings saved"
            },
            after,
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
                                it.copy(name = name.ifBlank { it.name }, url = url.trim())
                            else it
                        }
                ) to "Subscription updated"
            },
            allowConnected = true,
        )

    fun remove(src: Source) =
        change(
            "Could not remove the source.",
            { p -> p.copy(sources = p.sources.filterNot { it.id == src.id }) to "Source removed" },
        )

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

    private fun fetch(url: String): String {
        val u = Subscriptions.checked(url)
        val req =
            Request.Builder()
                .url(u)
                .header("User-Agent", "Veloce/" + BuildConfig.VERSION_NAME + " (sing-box)")
                .build()
        return http.newCall(req).execute().use { r ->
            check(r.isSuccessful && (!u.isHttps || r.request.url.isHttps))
            checkNotNull(r.body).byteStream().use(::limited)
        }
    }

    private fun parse(text: String, name: String = ""): Pair<List<Node>, String> {
        val data = JSONObject(Core.parseFeed(app, text, name))
        val nodes = data.getJSONArray("Nodes").objects().map { Node.read(it) }
        check(nodes.isNotEmpty())
        if (data.optBoolean("WireGuard")) return nodes to "WireGuard server imported"
        if (data.optBoolean("Aether")) return nodes to "Aether profile imported"
        return nodes to
            (nodes.size.toString() +
                " servers · " +
                data.optInt("Skipped") +
                " skipped · " +
                data.optInt("Repeated") +
                " duplicates")
    }

    fun add(name: String, raw: String, uri: Uri?, remote: Boolean, consentHttp: Boolean) {
        change(
            "Import failed. Check the URL, server format and size (4 MiB per feed, 3,000 total servers).",
            { p ->
                val url =
                    if (remote)
                        Subscriptions.checked(raw)
                            .also { require(it.isHttps || consentHttp) }
                            .toString()
                    else ""
                val body =
                    when {
                        uri != null ->
                            checkNotNull(app.contentResolver.openInputStream(uri)).use(::limited)
                        remote -> fetch(url)
                        else -> raw
                    }
                // A picked WireGuard file names the server after the file
                // (wg0.conf -> wg0) unless the user typed a name.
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
                    if (fileName.endsWith(".conf", true)) fileName.dropLast(5).trim() else ""
                val (nodes, info) = parse(body, name.trim().ifBlank { confName })
                val prev = p.sources.find { url.isNotBlank() && it.url == url }
                val title =
                    name.trim().take(60).ifBlank {
                        prev?.name
                            ?: confName.takeIf { it.isNotBlank() }?.take(60)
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
                    )
                p.copy(
                    sources = listOf(src) + p.sources.filterNot { it.id == src.id },
                    selected = if (p.sources.isEmpty()) nodes.first().id else p.selected,
                ) to info
            },
            { state.update { it.copy(imports = it.imports + 1) } },
            allowConnected = true,
        )
    }

    fun saveManual(title: String, raw: String, kind: String, previous: Source?) {
        val wasConnected = Tunnel.live.value.phase == Phase.ON
        change(
            "Invalid configuration. Check required fields, types and references. Local files, extra listeners and services are unavailable.",
            { p ->
                val saved =
                    Node.read(JSONObject(Core.manualNode(app, raw, kind, title.trim().take(80))))
                val source =
                    Source(
                        previous?.id ?: UUID.randomUUID().toString(),
                        saved.name,
                        "",
                        System.currentTimeMillis(),
                        listOf(saved),
                        true,
                    )
                p.copy(
                    sources = listOf(source) + p.sources.filterNot { it.id == source.id },
                    selected = saved.id,
                ) to "Profile saved"
            },
            {
                state.update { it.copy(imports = it.imports + 1) }
                if (wasConnected) Tunnel.reconnect(app)
            },
            allowConnected = true,
        )
    }

    // Add or edit an Aether profile. Editing preserves the source id,
    // the stable aether_id and the current selection; settings apply
    // on reconnect, so a live session is left alone.
    fun saveAether(
        name: String,
        settings: AetherSettings,
        previous: Source?,
        previousNode: Node?,
    ) {
        change(
            "Invalid Aether profile",
            { p ->
                val problem = Aether.error(settings)
                check(problem.isEmpty()) { problem }
                val id = previousNode?.id ?: UUID.randomUUID().toString()
                val saved = Aether.node(name, settings, id)
                // Editing one Aether node of a multi-node import splits
                // it into its own manual source; the rest stay put.
                val split = previous != null && previous.nodes.size > 1
                val source =
                    Source(
                        if (previous == null || split)
                            UUID.randomUUID().toString()
                        else previous.id,
                        saved.name,
                        "",
                        System.currentTimeMillis(),
                        listOf(saved),
                        true,
                    )
                val others =
                    if (split)
                        p.sources.mapNotNull {
                            if (it.id != previous.id) it
                            else
                                it.copy(
                                        nodes =
                                            it.nodes.filterNot { n -> n.id == saved.id }
                                    )
                                    .takeIf { src -> src.nodes.isNotEmpty() }
                        }
                    else p.sources.filterNot { it.id == source.id }
                p.copy(
                    sources = listOf(source) + others,
                    selected = if (previous == null) saved.id else p.selected,
                ) to "Profile saved"
            },
            { state.update { it.copy(imports = it.imports + 1) } },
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
                                val nodes = parse(fetch(s.url)).first
                                s.copy(updated = System.currentTimeMillis(), nodes = nodes)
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
        Core.stopDelayTest()
        testJobs.forEach { it.cancel() }
        testJobs.clear()
    }

    fun measure(nodes: List<Node>) {
        if (state.value.busy || nodes.isEmpty()) return
        val p = state.value.profile.policy
        val todo = nodes.distinctBy { it.id }
        val snapshot = state.value.ping
        state.update {
            it.copy(
                testing = true,
                ping = snapshot + todo.associate { n -> n.id to Delay(busy = true) },
            )
        }
        val job =
            viewModelScope.launch {
                try {
                    val results =
                        withContext(Dispatchers.IO) {
                            runCatching {
                                    Core.delays(app, todo, p, state.value.profile.selected) { id, json ->
                                        // Show each result as it lands, like
                                        // hiddify-app's proxies page.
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
                                            st.copy(ping = st.ping + (id to delay))
                                        }
                                    }
                                }
                                .getOrDefault(emptyMap())
                        }
                    ensureActive()
                    state.update { s ->
                        s.copy(
                            ping =
                                s.ping +
                                    todo.associate { node ->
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
                        s.copy(
                            testing = testJobs.isNotEmpty(),
                            ping =
                                s.ping.mapValues { (id, v) ->
                                    if (v.busy && todo.any { it.id == id })
                                        snapshot[id] ?: Delay(problem = "Stopped")
                                    else v
                                },
                        )
                    }
                }
            }
        testJobs += job
    }

    override fun onCleared() {
        if (state.value.testing) stopTesting()
        super.onCleared()
    }
}
