// Settings screen: routing, DNS, per-app proxy and preferences.
package com.pira.veloce

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun Input(value: String, onChange: (String) -> Unit, label: String) {
    OutlinedTextField(
        value,
        onChange,
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        shape = RoundedCornerShape(16.dp),
        label = { Text(tr(LocalLang.current, label)) },
    )
}

@Composable
fun Choices(options: List<String>, index: Int, onChoice: (Int) -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(17.dp))
            .background(Ink.copy(.85f))
            .border(1.dp, Line, RoundedCornerShape(17.dp))
            .padding(4.dp)
    ) {
        options.forEachIndexed { i, name ->
            val selected = i == index
            Box(
                Modifier.weight(1f)
                    .clip(RoundedCornerShape(13.dp))
                    .background(if (selected) tint.copy(.16f) else Color.Transparent)
                    .clickable(role = Role.RadioButton) { onChoice(i) }
                    .heightIn(min = 44.dp)
                    .padding(vertical = 4.dp, horizontal = 2.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    tr(LocalLang.current, name),
                    fontSize = 13.sp,
                    lineHeight = 16.sp,
                    textAlign = TextAlign.Center,
                    color = if (selected) tint else Mist,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                )
            }
        }
    }
}

@Composable
private fun Toggle(name: String, detail: String, enabled: Boolean, set: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Switch) { set(!enabled) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(tr(LocalLang.current, name), fontWeight = FontWeight.Medium, fontSize = 15.sp)
            if (detail.isNotBlank())
                Text(tr(LocalLang.current, detail), fontSize = 12.sp, lineHeight = 17.sp, color = Mist)
        }
        Switch(enabled, onCheckedChange = null)
    }
}

@Composable
private fun Save(ui: ScreenState, changed: Boolean, action: () -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    OutlinedButton(
        onClick = { confirm = true },
        enabled = !ui.busy,
        modifier = Modifier.fillMaxWidth().height(52.dp),
    ) {
        Text(tr(LocalLang.current, "Reset to default"))
    }
    if (confirm)
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(tr(LocalLang.current, "Reset to default?")) },
            text = {
                Text(
                    tr(
                        LocalLang.current,
                        "All settings return to their defaults. Your servers stay untouched.",
                    )
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirm = false
                        action()
                    }
                ) {
                    Text(tr(LocalLang.current, "Reset"), color = Coral)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirm = false }) {
                    Text(tr(LocalLang.current, "Cancel"))
                }
            },
        )
}

@Composable
fun Routing(ui: ScreenState, vm: VeloceModel, openApps: () -> Unit) {
    val p = ui.profile.policy
    var d by remember(p) { mutableStateOf(p) }
    LaunchedEffect(d) {
        if (d != p) {
            kotlinx.coroutines.delay(600)
            vm.save(d) {}
        }
    }
    val ctx = LocalContext.current
    var reveal by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Title("Routing", "Choose what passes through the VPN")
        CardBox {
            Label(tr(LocalLang.current, "Routing region"))
            val regions =
                listOf(
                    "ir" to "🇮🇷 Iran",
                    "cn" to "🇨🇳 China",
                    "ru" to "🇷🇺 Russia",
                    "af" to "🇦🇫 Afghanistan",
                    "id" to "🇮🇩 Indonesia",
                    "tr" to "🇹🇷 Turkey",
                    "br" to "🇧🇷 Brazil",
                    "other" to "🌍 Other",
                )
            regions.chunked(2).forEach { row ->
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    row.forEach { (code, name) ->
                        val selected = d.region == code
                        Box(
                            Modifier.weight(1f)
                                .clip(RoundedCornerShape(13.dp))
                                .background(if (selected) tint.copy(.16f) else Ink.copy(.85f))
                                .border(
                                    1.dp,
                                    if (selected) tint else Line,
                                    RoundedCornerShape(13.dp),
                                )
                                .clickable(role = Role.RadioButton) {
                                    d = d.copy(region = code)
                                }
                                .heightIn(min = 44.dp)
                                .padding(vertical = 4.dp, horizontal = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    name.substringBefore(" "),
                                    fontSize = 18.sp,
                                    fontFamily = flagFont(LocalContext.current),
                                )
                                Text(
                                    " " + tr(LocalLang.current, name.substringAfter(" ")),
                                    fontSize = 13.sp,
                                    color = if (selected) tint else Mist,
                                    fontWeight =
                                        if (selected) FontWeight.Bold else FontWeight.Medium,
                                )
                            }
                        }
                    }
                }
            }
            val modes = listOf("off", "auto", "custom")
            Choices(listOf("Disabled", "Automatic", "Custom"), modes.indexOf(d.regionRoutingMode)) {
                d = d.copy(regionRoutingMode = modes[it])
            }
            Text(
                tr(
                    LocalLang.current,
                    when (d.regionRoutingMode) {
                        "off" -> "Regional sites and IPs follow the normal VPN route."
                        "auto" ->
                            "Regional domains and IP ranges connect directly. All other public traffic stays on the VPN."
                        else ->
                            "Only enabled lists go directly through your provider."
                    },
                ),
                color = Mist,
                fontSize = 14.sp,
                lineHeight = 20.sp,
            )
            if (d.regionRoutingMode == "custom") {
                Toggle("GeoSite", "Regional domain names", d.geoSite) { d = d.copy(geoSite = it) }
                Toggle("GeoIP", "Regional IPv4 and IPv6 ranges", d.geoIp) { d = d.copy(geoIp = it) }
            }
            if (d.regionRoutingMode != "off")
                Text(
                    tr(
                        LocalLang.current,
                        "Direct connections expose your network address to those destinations. Lists are bundled with each build.",
                    ),
                    color = Violet,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                )
        }
        CardBox {
            Label(tr(LocalLang.current, "Split tunneling"))
            Row(
                Modifier.fillMaxWidth()
                    .clickable { if (d != p) vm.save(d, openApps) else openApps() }
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.Apps, null, tint = tint)
                TwoLines(
                    "App selection",
                    trMessage(LocalLang.current, p.appSummary) +
                        (if (d != p) tr(LocalLang.current, " · Saves routing on open") else ""),
                    Modifier.weight(1f).padding(horizontal = 12.dp),
                )
                Icon(
                    Icons.Outlined.ChevronRight,
                    tr(LocalLang.current, "Configure apps"),
                    tint = Mist,
                )
            }
            HorizontalDivider(color = Line)
            Toggle("Bypass local networks", "Reach private IPs outside the tunnel", d.bypassLan) {
                d = d.copy(bypassLan = it)
            }
        }
        CardBox {
            Label(tr(LocalLang.current, "LAN sharing"))
            Toggle(
                "Share proxy on LAN",
                "HTTP and SOCKS with a password on your Wi-Fi or Ethernet address",
                d.shareLan,
            ) {
                d = d.copy(shareLan = it)
            }
            if (d.shareLan) {
                var addr by remember { mutableStateOf<String?>(null) }
                LaunchedEffect(d.shareLan) {
                    while (true) {
                        addr = runCatching { lanAddress(ctx) }.getOrNull()
                        kotlinx.coroutines.delay(2000)
                    }
                }
                val endpoint = addr?.let { "$it:${d.lanPort}" }
                val copiedText = tr(LocalLang.current, "Copied")
                Text(
                    tr(LocalLang.current, "Use this address on other devices"),
                    color = Mist,
                    fontSize = 12.sp,
                )
                TwoLines(
                    endpoint ?: "Connect to private Wi-Fi",
                    if (endpoint != null) "HTTP · SOCKS5 · Username · veloce"
                    else "Username · veloce",
                    Modifier.clickable(enabled = endpoint != null) {
                        val cm =
                            ctx.getSystemService(android.content.ClipboardManager::class.java)
                        cm?.setPrimaryClip(
                            android.content.ClipData.newPlainText("Veloce LAN", endpoint)
                        )
                        android.widget.Toast.makeText(
                                ctx,
                                copiedText,
                                android.widget.Toast.LENGTH_SHORT,
                            )
                            .show()
                    },
                )
                if (endpoint != null)
                    Text(
                        tr(LocalLang.current, "Tap to copy"),
                        color = Mist,
                        fontSize = 12.sp,
                    )
                Numeric(d.lanPort, "LAN port · 1024–65535") { d = d.copy(lanPort = it) }
                OutlinedTextField(
                    d.lanPassword,
                    { d = d.copy(lanPassword = it.take(128)) },
                    singleLine = true,
                    label = { Text(tr(LocalLang.current, "Password · 12–128 characters")) },
                    modifier = Modifier.fillMaxWidth(),
                    visualTransformation =
                        if (reveal) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { reveal = !reveal }) {
                            Icon(
                                if (reveal) Icons.Outlined.VisibilityOff
                                else Icons.Outlined.Visibility,
                                tr(LocalLang.current, "Show or hide"),
                            )
                        }
                    },
                )
                Text(
                    tr(
                        LocalLang.current,
                        "Use only on a trusted LAN. Connections to this local proxy are not encrypted by Veloce. Reconnect after changing networks.",
                    ),
                    color = Coral,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                )
            }
        }
        Save(ui, d != p) { d = Policy(language = d.language, accent = d.accent, theme = d.theme) }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
fun Apps(ui: ScreenState, vm: VeloceModel, close: () -> Unit) {
    val p = ui.profile.policy
    var mode by remember(p) { mutableStateOf(p.mode) }
    var picked by remember(p) { mutableStateOf(p.packages) }
    var query by remember { mutableStateOf("") }
    val modes = listOf("all", "except", "only")
    val apps =
        remember(ui.apps, query, p.packages) {
            val installed = ui.apps.orEmpty()
            val missing = p.packages - installed.map { it.id }.toSet()
            (missing.map { Installed(it, "Unavailable app") } + installed).filter {
                it.label.contains(query, true) || it.id.contains(query, true)
            }
        }
    Column(
        Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = close) {
                Icon(Icons.Outlined.ArrowBack, tr(LocalLang.current, "Back"))
            }
            Text(tr(LocalLang.current, "App selection"), fontSize = 22.sp, modifier = Modifier.weight(1f))
            TextButton(
                onClick = { vm.save(p.copy(mode = mode, packages = picked), close) },
                enabled = !ui.busy && (mode != "only" || picked.isNotEmpty()),
            ) {
                Text(tr(LocalLang.current, "Save"))
            }
        }
        Choices(listOf("All", "Exclude", "Only"), modes.indexOf(mode)) { mode = modes[it] }
        Text(
            tr(
                LocalLang.current,
                when (mode) {
                    "except" -> "Selected apps bypass the VPN. Other apps use the tunnel."
                    "only" -> "Only selected apps use the VPN. All others connect directly."
                    else ->
                        "Every eligible app uses the tunnel. Veloce stays outside it to reach your provider."
                },
            ),
            color = Mist,
            fontSize = 14.sp,
            lineHeight = 20.sp,
        )
        if (mode != "all") {
            Input(query, { query = it }, "Find an app or package")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    picked.size.toString() + tr(LocalLang.current, " selected"),
                    color = tint,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { picked = emptySet() }) { Text(tr(LocalLang.current, "Clear")) }
            }
            if (ui.apps == null) LinearProgressIndicator(Modifier.fillMaxWidth())
            else
                LazyColumn(Modifier.weight(1f)) {
                    items(apps, key = { it.id }) { a ->
                        val checked = a.id in picked
                        Row(
                            Modifier.fillMaxWidth()
                                .clickable {
                                    picked = if (checked) picked - a.id else picked + a.id
                                }
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (a.icon != null) {
                                Image(
                                    a.icon.asImageBitmap(),
                                    a.label,
                                    Modifier.size(39.dp).clip(RoundedCornerShape(10.dp)),
                                )
                            } else {
                                Box(
                                    Modifier.size(39.dp)
                                        .background(
                                            if (checked) tint.copy(.15f) else Panel,
                                            CircleShape,
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(a.label.take(1).uppercase(), color = tint)
                                }
                            }
                            TwoLines(a.label, a.id, Modifier.weight(1f).padding(horizontal = 10.dp))
                            Checkbox(checked, onCheckedChange = null)
                        }
                    }
                }
        }
    }
}

@Composable
private fun Numeric(value: Int, title: String, onValue: (Int) -> Unit) {
    Input(
        if (value == 0) "" else value.toString(),
        { onValue(it.filter { c -> c.isDigit() }.take(5).toIntOrNull() ?: 0) },
        title,
    )
}

@Composable
private fun Options(title: String, options: List<String>, value: String, onPick: (String) -> Unit) {
    Text(tr(LocalLang.current, title), color = Mist, fontSize = 13.sp)
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        options.forEach { v ->
            FilterChip(
                selected = value == v,
                onClick = { onPick(v) },
                label = {
                    Text(
                        tr(
                            LocalLang.current,
                            when (v) {
                                "warn" -> "Warning"
                                "off" -> "Off"
                                else -> v.replaceFirstChar { it.uppercase() }
                            },
                        )
                    )
                },
            )
        }
    }
}

@Composable
fun Settings(ui: ScreenState, vm: VeloceModel) {
    val p = ui.profile.policy
    val context = LocalContext.current
    var d by remember(p) { mutableStateOf(p) }
    LaunchedEffect(d) {
        if (d != p) {
            kotlinx.coroutines.delay(600)
            vm.save(d) {}
        }
    }
    var mtuText by remember(p) { mutableStateOf(p.mtu.toString()) }
    val presets =
        listOf(
            "Cloudflare" to "tcp://1.1.1.1",
            "Google" to "tcp://8.8.8.8",
            "Quad9" to "tcp://9.9.9.9",
        )
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Title("Settings", "VPN, DNS and app preferences")
        CardBox {
            Label(tr(LocalLang.current, "Veloce"))
            TwoLines(
                tr(LocalLang.current, "Veloce ") + BuildConfig.VERSION_NAME,
                tr(LocalLang.current, "Android · ") + BuildConfig.APPLICATION_ID,
            )
            HorizontalDivider(color = Line)
            Text(
                trMessage(LocalLang.current, ui.update.note),
                color = if (ui.update.available) tint else Mist,
                fontSize = 14.sp,
            )
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(onClick = vm::checkUpdates, enabled = !ui.update.checking) {
                    Text(tr(LocalLang.current, "Check updates"))
                }
                TextButton(
                    onClick = {
                        runCatching {
                                context.startActivity(
                                    Intent(
                                        Intent.ACTION_VIEW,
                                        Uri.parse(
                                            if (ui.update.available) ui.update.download
                                            else Releases.REPO + "/releases"
                                        ),
                                    )
                                )
                            }
                            .onFailure { vm.message("No browser available.") }
                    }
                ) {
                    Text(
                        tr(
                            LocalLang.current,
                            if (ui.update.available) "Get update" else "Releases",
                        )
                    )
                }
            }
            Toggle(
                "Check on launch",
                "Contact GitHub for the latest stable release",
                d.autoUpdate,
            ) {
                d = d.copy(autoUpdate = it)
            }
        }
        CardBox {
            Label(tr(LocalLang.current, "DNS resolver"))
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                presets.forEach { (name, address) ->
                    FilterChip(
                        selected = d.dns == address,
                        onClick = { d = d.copy(dns = address) },
                        label = { Text(tr(LocalLang.current, name)) },
                    )
                }
            }
            Input(d.dns, { d = d.copy(dns = it.trim()) }, "Resolver address")
            Text(
                tr(
                    LocalLang.current,
                    "Enter a plain IP or an https://, tls://, tcp:// or udp:// resolver.",
                ),
                color = Mist,
                fontSize = 12.sp,
                lineHeight = 17.sp,
            )
            Input(d.bootstrap, { d = d.copy(bootstrap = it.trim()) }, "Bootstrap DNS IP")
            Text(
                tr(
                    LocalLang.current,
                    "Infrastructure names such as your server hostname can use direct UDP queries to this IP.",
                ),
                color = Mist,
                fontSize = 12.sp,
                lineHeight = 17.sp,
            )
            Toggle(
                "Enable FakeDNS",
                "Map A and AAAA queries to virtual addresses inside the tunnel",
                d.fakeDns,
            ) {
                d = d.copy(fakeDns = it)
            }
            Toggle("Direct DNS", "Send resolver traffic outside the VPN", d.dnsDirect) {
                d = d.copy(dnsDirect = it)
            }
            Toggle("Disable DNS cache", "Resolve each request again", d.noCache) {
                d = d.copy(noCache = it)
            }
            Toggle(
                "IPv6",
                "Route IPv6 traffic through the tunnel when the server supports it",
                d.strategy != "ipv4_only",
            ) {
                d = d.copy(strategy = if (it) "prefer_ipv6" else "ipv4_only")
            }
            val opts = listOf("prefer_ipv4", "prefer_ipv6", "ipv4_only", "ipv6_only")
            Choices(
                listOf("Prefer v4", "Prefer v6", "IPv4 only", "IPv6 only"),
                opts.indexOf(d.strategy),
            ) {
                d = d.copy(strategy = opts[it])
            }
        }
        CardBox {
            Label(tr(LocalLang.current, "Tunnel"))
            Input(
                mtuText,
                { v ->
                    mtuText = v.filter { it.isDigit() }.take(4)
                    d = d.copy(mtu = mtuText.toIntOrNull() ?: 0)
                },
                "VPN MTU · 1280–9000",
            )
            val stacks = listOf("mixed", "system", "gvisor")
            Choices(listOf("Mixed", "System", "gVisor"), stacks.indexOf(d.stack)) {
                d = d.copy(stack = stacks[it])
            }
            Toggle(
                "Refresh on launch",
                "Update feeds older than 24 hours when disconnected",
                d.refresh,
            ) {
                d = d.copy(refresh = it)
            }
        }
        CardBox {
            Label(tr(LocalLang.current, "Transport"))
            Options(
                "Mux · compatible protocols only",
                listOf("off", "smux", "yamux", "h2mux"),
                d.mux,
            ) {
                d = d.copy(mux = it)
            }
            if (d.mux != "off") {
                Numeric(d.muxStreams, "Max streams · 1–256") { d = d.copy(muxStreams = it) }
                Toggle("Mux padding", "Requires support on your server", d.muxPadding) {
                    d = d.copy(muxPadding = it)
                }
            }
            Options("TLS fragment", listOf("off", "segment", "disorder", "record"), d.fragment) {
                d = d.copy(fragment = it)
            }
            if (d.fragment == "segment")
                Numeric(d.fragmentDelay, "Fallback delay · 1–5000 ms") {
                    d = d.copy(fragmentDelay = it)
                }
            Text(
                tr(
                    LocalLang.current,
                    "Off keeps any settings on the profile. Overrides apply to compatible managed servers.",
                ),
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = Mist,
            )
            Options(
                "Core log level",
                listOf("off", "trace", "debug", "info", "warn", "error", "fatal", "panic"),
                d.logLevel,
            ) {
                d = d.copy(logLevel = it)
            }
            Text(
                tr(
                    LocalLang.current,
                    "Detailed logs can contain destinations. Warning is the default.",
                ),
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = Mist,
            )
        }
        CardBox {
            Label(tr(LocalLang.current, "Real Delay"))
            Label(tr(LocalLang.current, "Test type"))
            Choices(
                listOf("URL test", "TCP", "ICMP"),
                listOf("url", "tcp", "icmp").indexOf(d.testType).coerceAtLeast(0),
            ) {
                d = d.copy(testType = listOf("url", "tcp", "icmp")[it])
            }
            Text(
                tr(
                    LocalLang.current,
                    "URL test measures a real request through each server. TCP only connects to the server port. ICMP pings the server.",
                ),
                color = Mist,
                fontSize = 12.sp,
                lineHeight = 17.sp,
            )
            Input(
                d.probeUrl,
                { d = d.copy(probeUrl = it.trim()) },
                "HTTPS test URL · must return 204",
            )
            Numeric(d.probeTimeout, "Timeout per request · 2–30 seconds") {
                d = d.copy(probeTimeout = it)
            }
            Choices(listOf("Cold", "Warm"), if (d.warmDelay) 1 else 0) {
                d = d.copy(warmDelay = it == 1)
            }
            Text(
                tr(
                    LocalLang.current,
                    if (d.warmDelay)
                        "Warm tests measure three requests on a reused connection after warm-up."
                    else
                        "Cold tests include the HTTPS connection to the test target. Three samples per server.",
                ),
                color = Mist,
                fontSize = 13.sp,
                lineHeight = 18.sp,
            )
            Text(
                tr(
                    LocalLang.current,
                    "Tests contact the configured target through each tested server. Groups and persistent endpoints show N/A.",
                ),
                color = Mist,
                fontSize = 12.sp,
                lineHeight = 17.sp,
            )
        }
        CardBox {
            Label(tr(LocalLang.current, "Language"))
            Languages.forEach { lang ->
                Row(
                    Modifier.fillMaxWidth()
                        .clickable { d = d.copy(language = lang.code) }
                        .padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(lang.label, Modifier.weight(1f))
                    if (d.language == lang.code) Icon(Icons.Outlined.Check, null, tint = tint)
                }
            }
        }
        CardBox {
            Label(tr(LocalLang.current, "Appearance"))
            Label(tr(LocalLang.current, "Theme"))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf("dark" to "Dark", "light" to "Light").forEach { (value, label) ->
                    val selected = d.theme == value
                    Box(
                        Modifier.weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (selected) tint.copy(.22f) else Ink.copy(.85f))
                            .border(
                                1.dp,
                                if (selected) tint else Line,
                                RoundedCornerShape(14.dp),
                            )
                            .clickable { d = d.copy(theme = value) }
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            Icon(
                                if (value == "dark") Icons.Outlined.DarkMode
                                else Icons.Outlined.LightMode,
                                null,
                                tint = if (selected) tint else Mist,
                                modifier = Modifier.size(19.dp),
                            )
                            Text(
                                tr(LocalLang.current, label),
                                color = if (selected) Ice else Mist,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            )
                        }
                    }
                }
            }
            Label(tr(LocalLang.current, "Accent color"))
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                swatches.forEachIndexed { i, color ->
                    val name = tr(LocalLang.current, listOf("Lagoon", "Glacier", "Rose")[i])
                    Box(
                        Modifier.size(48.dp)
                            .clip(CircleShape)
                            .background(color)
                            .semantics {
                                contentDescription = name
                            }
                            .clickable { d = d.copy(accent = i) },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (i == d.accent) Icon(Icons.Outlined.Check, null, tint = OnAccent)
                    }
                }
            }
            Toggle("Motion", "Animate the home screen", d.motion) { d = d.copy(motion = it) }
            Toggle(
                "Ask Psiphon chain on connect",
                "Show the chain picker every time you connect; off reuses your last choice",
                d.chainAsk,
            ) { d = d.copy(chainAsk = it) }
        }
        Save(ui, d != p) { d = Policy(language = d.language, accent = d.accent, theme = d.theme) }
        Text(
            tr(
                LocalLang.current,
                "Session totals show traffic for Veloce’s Android UID. They can include DNS and server checks.",
            ),
            color = Mist,
            fontSize = 12.sp,
            lineHeight = 17.sp,
            modifier = Modifier.padding(bottom = 18.dp),
        )
        CardBox {
            Label(tr(LocalLang.current, "About developer"))
            Text("Hossein Pira", fontWeight = FontWeight.Bold, fontSize = 16.sp)
            listOf(
                "Telegram" to "https://t.me/h3dev",
                "Email" to "mailto:h3dev.pira@gmail.com",
                "GitHub project" to "https://github.com/frank-vpl/Veloce",
            ).forEach { (name, url) ->
                Row(
                    Modifier.fillMaxWidth()
                        .clickable {
                            runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse(url))
                                )
                            }
                        }
                        .padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(tr(LocalLang.current, name), Modifier.weight(1f))
                    Text(
                        when (name) {
                            "Telegram" -> "@h3dev"
                            "Email" -> "h3dev.pira@gmail.com"
                            else -> "frank-vpl/Veloce"
                        },
                        color = tint,
                        fontSize = 13.sp,
                    )
                }
            }
        }
        CardBox {
            Label(tr(LocalLang.current, "Core versions"))
            TwoLines(
                "sing-box (Hiddify) Core " + Core.VERSION,
                if (ui.core == Core.VERSION)
                    tr(
                        LocalLang.current,
                        "Embedded VPN core · OpenConnect, OpenVPN and IKEv2 endpoints",
                    )
                else ui.core,
            )
            TwoLines(
                "Aether Core " + Aether.VERSION,
                when {
                    Aether.available(context) -> tr(LocalLang.current, "Embedded VPN core")
                    !Aether.cpuSupported() ->
                        tr(
                            LocalLang.current,
                            "Aether is not available on this CPU architecture. Other servers still work.",
                        )
                    else -> tr(LocalLang.current, "Missing core")
                },
            )
            TwoLines(
                "Psiphon Core " + Psiphon.VERSION,
                when {
                    Psiphon.binary(context).isFile ->
                        tr(
                            LocalLang.current,
                            "Official psiphon-tunnel-core · free Psiphon profiles and chains",
                        )
                    !Aether.cpuSupported() ->
                        tr(
                            LocalLang.current,
                            "Psiphon is not available on this CPU architecture. Other servers still work.",
                        )
                    else -> tr(LocalLang.current, "Missing core")
                },
            )
            TwoLines(
                tr(LocalLang.current, "CPU architecture"),
                android.os.Build.SUPPORTED_ABIS.joinToString(" · "),
            )
        }
        Spacer(Modifier.height(18.dp))
    }
}
