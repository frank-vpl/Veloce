/**
 * Manual profile editor for creating nodes by hand.
 * Fields are rendered from the core schema (see Catalog.kt),
 * so new outbound options appear without new form code.
 */
package com.pira.veloce

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

@Composable
internal fun Pick(
    label: String,
    value: String,
    options: List<String>,
    emptyLabel: String = "Default",
    select: (String) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(
            onClick = { open = true },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(15.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    trLabel(LocalLang.current, label),
                    modifier = Modifier.weight(1f).padding(end = 12.dp),
                    color = Mist,
                    fontSize = 13.sp,
                )
                Text(
                    "\u2066" + tr(LocalLang.current, value.ifBlank { emptyLabel }) + "\u2069",
                    maxLines = 1,
                    fontSize = 14.sp,
                )
                Spacer(Modifier.width(6.dp))
                Icon(Icons.Outlined.ArrowDropDown, null)
            }
        }
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            modifier = Modifier.heightIn(max = 360.dp),
        ) {
            options.forEach { v ->
                DropdownMenuItem(
                    text = {
                        Text(
                            tr(LocalLang.current, v.ifBlank { emptyLabel }),
                            color = if (v == value) tint else Ice,
                        )
                    },
                    onClick = {
                        open = false
                        select(v)
                    },
                )
            }
        }
    }
}

@Composable
private fun Group(
    title: String,
    present: Boolean,
    onClear: () -> Unit,
    content: @Composable () -> Unit,
) {
    var opened by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth()
            .border(1.dp, Line, RoundedCornerShape(15.dp))
            .padding(horizontal = 11.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().clickable { opened = !opened }.heightIn(min = 47.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                if (opened) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                null,
                tint = tint,
            )
            Text(
                trLabel(LocalLang.current, title),
                modifier = Modifier.weight(1f).padding(start = 4.dp),
                fontSize = 14.sp,
            )
            if (present)
                TextButton(
                    onClick = {
                        onClear()
                        opened = false
                    }
                ) {
                    Text(tr(LocalLang.current, "Clear"))
                }
        }
        if (opened) {
            content()
            Spacer(Modifier.height(2.dp))
        }
    }
}

@Composable
private fun SchemaFields(
    cat: Catalog,
    schema: JSONObject,
    value: JSONObject,
    depth: Int,
    showAll: Boolean,
    errors: MutableMap<String, String>,
    path: String,
    change: (JSONObject) -> Unit,
) {
    val props = schema.optJSONObject("properties") ?: return
    val required = cat.required(schema)
    val fields =
        cat.propertyNames(schema).filter { name ->
            name != "type" &&
                !(depth == 0 && name == "tag") &&
                (depth != 0 ||
                    showAll ||
                    name in Catalog.common ||
                    name in required ||
                    value.has(name))
        }
    fields.forEach { name ->
        key(path, name) {
            val node = props.optJSONObject(name)
            if (node != null)
                Field(
                    cat,
                    name,
                    node,
                    value.opt(name),
                    depth,
                    name in required,
                    errors,
                    "$path/$name",
                ) {
                    change(value.changed(name, it))
                }
        }
    }
}

@Composable
private fun Field(
    cat: Catalog,
    name: String,
    source: JSONObject,
    current: Any?,
    depth: Int,
    required: Boolean,
    errors: MutableMap<String, String>,
    path: String,
    edit: (Any?) -> Unit,
) {
    val base = cat.resolve(source)
    val options = cat.alternatives(base)
    val typed = options.filter { cat.typeOf(it).isNotBlank() }
    val obj = current as? JSONObject
    val variant = obj?.optString("type").orEmpty()
    val schema = typed.find { cat.typeOf(it) == variant } ?: base
    val type = cat.primitive(base, current)
    val label = name.friendly() + (if (required) " *" else "")
    val enums = cat.enums(schema)
    val arr = base.optJSONObject("items")?.let { cat.resolve(it) }
    fun clear() {
        errors.keys
            .toList()
            .filter { it == path || it.startsWith("$path/") }
            .forEach { errors.remove(it) }
        edit(null)
    }
    when {
        name == "alpn" -> AlpnField(current) { value ->
            if (value == null) clear() else { errors.remove(path); edit(value) }
        }
        name in setOf("headers", "extra_headers") && (current == null || current is JSONObject) ->
            HeaderFields(current, edit) { problem ->
                if (problem == null) errors.remove(path) else errors[path] = problem
            }
        name in setOf("insecure", "allow_insecure", "allowInsecure") && type == "boolean" ->
            Column {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("allowInsecure", Modifier.weight(1f))
                    Switch(
                        checked = current == true,
                        onCheckedChange = { enabled -> errors.remove(path); edit(enabled) },
                    )
                }
                if (current == true) Text(tr(LocalLang.current, "Certificate verification is disabled."),
                    color = Coral, fontSize = 12.sp)
            }
        depth < 5 && typed.isNotEmpty() ->
            Group(label, current != null, { clear() }) {
                Pick("Type", variant, listOf("") + typed.map(cat::typeOf), emptyLabel = "None") { newType ->
                    if (newType != variant) {
                        clear()
                        if (newType.isNotBlank()) edit(JSONObject().put("type", newType))
                    }
                }
                if (obj != null && variant.isNotBlank())
                    key(variant) {
                        SchemaFields(cat, schema, obj, depth + 1, true, errors, path) { edit(it) }
                    }
            }
        depth < 5 && schema.optJSONObject("properties") != null ->
            Group(label, current != null, { clear() }) {
                val nested = obj ?: JSONObject()
                SchemaFields(cat, schema, nested, depth + 1, true, errors, path) { next ->
                    if (next.length() == 0) clear() else edit(next)
                }
            }
        depth < 4 && type == "array" && arr?.optJSONObject("properties") != null ->
            Group(label, current != null, { clear() }) {
                val items = current as? JSONArray ?: JSONArray()
                repeat(items.length()) { index ->
                    key(index) {
                        HorizontalDivider(color = Line)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(tr(LocalLang.current, "Item ") + (index + 1), modifier = Modifier.weight(1f))
                            IconButton(
                                onClick = {
                                    val list = JSONArray(items.toString())
                                    list.remove(index)
                                    errors.keys
                                        .toList()
                                        .filter { it.startsWith("$path/") }
                                        .forEach { errors.remove(it) }
                                    edit(if (list.length() == 0) null else list)
                                }
                            ) {
                                Icon(
                                    Icons.Outlined.DeleteOutline,
                                    tr(LocalLang.current, "Remove item"),
                                    tint = Coral,
                                )
                            }
                        }
                        SchemaFields(
                            cat,
                            arr,
                            items.optJSONObject(index) ?: JSONObject(),
                            depth + 1,
                            true,
                            errors,
                            "$path/$index",
                        ) {
                            edit(JSONArray(items.toString()).put(index, it))
                        }
                    }
                }
                OutlinedButton(onClick = { edit(JSONArray(items.toString()).put(JSONObject())) }) {
                    Text(tr(LocalLang.current, "Add item"))
                }
            }
        type == "array" && arr != null && arr.optJSONObject("properties") == null -> {
            /**
             * Lists of plain values (WireGuard addresses/allowed IPs,
             * certificate PEM lines, …) as comma- or line-separated
             * text instead of raw JSON.
             */
            val lineList =
                name.contains("certificate") || name.contains("client_key") ||
                    name == "key" || name.contains("static_key")
            val initial =
                (current as? JSONArray)?.let { a ->
                    List(a.length()) { a.opt(it)?.toString().orEmpty() }
                        .joinToString(if (lineList) "\n" else ", ")
                }.orEmpty()
            var text by remember(path) { mutableStateOf(initial) }
            LaunchedEffect(current == null) { if (current == null) text = "" }
            OutlinedTextField(
                text,
                { input ->
                    text = input
                    val items =
                        input.split(if (lineList) '\n' else ',')
                            .map { it.trim() }
                            .filter { it.isNotEmpty() }
                    if (items.isEmpty()) clear()
                    else {
                        errors.remove(path)
                        edit(JSONArray(items))
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(trLabel(LocalLang.current, label)) },
                singleLine = !lineList,
                minLines = if (lineList) 3 else 1,
                maxLines = if (lineList) 6 else 1,
                placeholder = {
                    Text(
                        tr(
                            LocalLang.current,
                            if (lineList) "One PEM line per row" else "Comma-separated list",
                        )
                    )
                },
                shape = RoundedCornerShape(14.dp),
                keyboardOptions =
                    KeyboardOptions(
                        autoCorrectEnabled = false,
                        keyboardType = KeyboardType.Text,
                    ),
                textStyle =
                    LocalTextStyle.current.copy(
                        textDirection = androidx.compose.ui.text.style.TextDirection.Ltr,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Left,
                    ),
            )
        }
        type == "boolean" ->
            Pick(label, current?.toString().orEmpty(), listOf("", "true", "false")) {
                if (it.isEmpty()) clear() else edit(it.toBoolean())
            }
        enums.isNotEmpty() ->
            Pick(label, current?.toString().orEmpty(), listOf("") + enums) {
                when {
                    it.isBlank() -> clear()
                    type == "integer" -> edit(it.toLongOrNull())
                    else -> edit(it)
                }
            }
        else -> {
            val secret =
                listOf(
                        "password",
                        "private_key",
                        "pre_shared_key",
                        "psk",
                        "token",
                        "passphrase",
                        "auth_str",
                    )
                    .any { name.contains(it) }
            var show by remember { mutableStateOf(false) }
            val multiline =
                type == "object" || type == "array" || type == "" || name.contains("private_key")
            var text by
                remember(current?.toString()) { mutableStateOf(current?.toString().orEmpty()) }
            val example =
                when (type) {
                    "object" -> "JSON object"
                    "array" -> "JSON array"
                    "integer" ->
                        listOfNotNull(base.opt("minimum"), base.opt("maximum")).joinToString("–")
                    else -> base.optJSONArray("examples")?.opt(0)?.toString().orEmpty()
                }
            OutlinedTextField(
                text,
                { input ->
                    text = input
                    if (input.isEmpty()) clear()
                    else {
                        val candidate = runCatching {
                            when (type) {
                                "integer" ->
                                    input.toLong().also {
                                        require(
                                            it >= base.optLong("minimum", Long.MIN_VALUE) &&
                                                it <= base.optLong("maximum", Long.MAX_VALUE)
                                        )
                                    }
                                "number" -> input.toDouble().also { require(it.isFinite()) }
                                "object" -> JSONObject(input)
                                "array" -> JSONArray(input)
                                "" ->
                                    if (input.startsWith("{")) JSONObject(input)
                                    else if (input.startsWith("[")) JSONArray(input) else input
                                else -> input
                            }
                        }
                        candidate
                            .onSuccess {
                                errors.remove(path)
                                edit(it)
                            }
                            .onFailure { errors[path] = "Check " + label }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(trLabel(LocalLang.current, label)) },
                singleLine = !multiline,
                minLines = if (multiline) 2 else 1,
                maxLines = if (multiline) 6 else 1,
                placeholder = {
                    if (example.isNotBlank()) Text(tr(LocalLang.current, example))
                },
                shape = RoundedCornerShape(14.dp),
                keyboardOptions =
                    KeyboardOptions(
                        autoCorrectEnabled = false,
                        keyboardType =
                            when {
                                type == "integer" -> KeyboardType.Number
                                secret -> KeyboardType.Password
                                else -> KeyboardType.Text
                            },
                    ),
                isError = path in errors,
                visualTransformation =
                    if (secret && !show) PasswordVisualTransformation()
                    else VisualTransformation.None,
                trailingIcon =
                    if (secret) {
                        {
                            IconButton(onClick = { show = !show }) {
                                Icon(
                                    if (show) Icons.Outlined.VisibilityOff
                                    else Icons.Outlined.Visibility,
                                    tr(LocalLang.current, "Show or hide field"),
                                )
                            }
                        }
                    } else null,
            )
        }
    }
}

/** Dialog wrapping the manual profile editor. */
@Composable
fun ManualDialog(
    busy: Boolean,
    previous: Source?,
    vm: VeloceModel,
    profile: Profile = Profile(),
    previousNode: Node? = null,
    presetLocalId: String? = null,
    dismiss: () -> Unit,
) {
    var catalog by remember { mutableStateOf<Catalog?>(null) }
    var loaded by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        catalog =
            withContext(Dispatchers.Default) {
                Catalog(JSONObject())
            }
        loaded = true
    }
    val old =
        remember(previous, previousNode) {
            (previousNode ?: previous?.nodes?.firstOrNull())?.let { JSONObject(it.outbound) }
        }
    var localId by remember {
        mutableStateOf(presetLocalId ?: profile.localSubscriptions.firstOrNull()?.id)
    }
    var newLocalName by remember { mutableStateOf("") }
    val localReady = previous != null || localId != null || newLocalName.isNotBlank()
    val original =
        remember(old) {
            old?.optJSONObject("_config")
                ?: old?.optJSONObject("_endpoint")
                ?: old?.optJSONObject("_out")
        }
    val kinds = listOf("outbound", "endpoint", "config", "smartdns")
    /**
     * Adding starts with no type chosen (select box only); editing
     * keeps the existing profile's kind preselected.
     */
    var kind by remember {
        mutableStateOf<String?>(
            when {
                previous == null && previousNode == null -> null
                old?.optJSONObject("_out")?.optString("type") == "smartdns" -> "smartdns"
                old?.has("_config") == true -> "config"
                old?.has("_endpoint") == true -> "endpoint"
                else -> "outbound"
            }
        )
    }
    var title by remember(previous?.id, previousNode?.id) {
        mutableStateOf(configEditName(previousNode, previous))
    }
    var data by remember { mutableStateOf(original ?: JSONObject()) }
    var raw by remember { mutableStateOf(data.toString(2)) }
    var code by remember { mutableStateOf(kind == "config") }
    var showAll by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    /*
     * Universal chain, default Alone. Editing pre-fills the saved
     * _chain; a native config and the Psiphon/Tor/Aether raw types
     * (which carry their own direction) show no chain picker.
     */
    var chain by remember(previous, previousNode) {
        mutableStateOf(
            (previousNode ?: previous?.nodes?.firstOrNull())
                ?.let { Chain.of(it) } ?: ChainSettings()
        )
    }
    val invalid = remember { mutableStateMapOf<String, String>() }
    val scroll = rememberScrollState()
    fun reset(k: String, type: String) {
        kind = k
        invalid.clear()
        error = ""
        data =
            when {
                k == "config" -> JSONObject().put("outbounds", JSONArray())
                k == "smartdns" ->
                    JSONObject().put("type", "smartdns").put("transport", "https")
                type.isBlank() -> JSONObject()
                else -> JSONObject().put("type", type)
            }
        raw = data.toString(2)
        code = k == "config"
    }
    Dialog(
        onDismissRequest = { if (!busy) dismiss() },
        properties =
            DialogProperties(
                usePlatformDefaultWidth = false,
            ),
    ) {
        Column(
            Modifier.fillMaxSize()
                .background(Ink)
                .safeDrawingPadding()
                .imePadding()
                .padding(horizontal = 18.dp)
        ) {
            Row(
                Modifier.fillMaxWidth().padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = dismiss, enabled = !busy) {
                    Icon(Icons.Outlined.Close, tr(LocalLang.current, "Close"))
                }
                Text(
                    tr(
                        LocalLang.current,
                        if (previous == null) "Add manually" else "Edit profile",
                    ),
                    fontSize = 22.sp,
                    modifier = Modifier.weight(1f),
                )
                if (busy) CircularProgressIndicator(Modifier.size(24.dp))
            }
            /*
             * Type select box (no preselection when adding). Until a
             * type is chosen, only this selector and Close are shown.
             */
            run {
                var typeOpen by remember { mutableStateOf(false) }
                val labels = listOf("Server", "Endpoint", "Config", "Smart DNS")
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        tr(LocalLang.current, "Type"),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Box {
                        OutlinedButton(
                            onClick = { typeOpen = true },
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(15.dp),
                        ) {
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    tr(
                                        LocalLang.current,
                                        kind?.let { labels[kinds.indexOf(it)] }
                                            ?: "Select type",
                                    ),
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    fontSize = 14.sp,
                                    color = if (kind == null) Mist else Ice,
                                )
                                Icon(Icons.Outlined.ArrowDropDown, null)
                            }
                        }
                        DropdownMenu(
                            expanded = typeOpen,
                            onDismissRequest = { typeOpen = false },
                        ) {
                            labels.forEachIndexed { index, label ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            tr(LocalLang.current, label),
                                            color =
                                                if (kinds[index] == kind) tint else Ice,
                                        )
                                    },
                                    onClick = {
                                        typeOpen = false
                                        if (kinds[index] != kind)
                                            reset(kinds[index], "")
                                    },
                                )
                            }
                        }
                    }
                }
            }
            val cat = catalog
            val protocol = data.optString("type")
            val schema = kind?.let { cat?.protocol(it, protocol) }
            val useJson =
                kind != "smartdns" &&
                    (code || kind == "config" || (loaded && cat == null) ||
                        (schema == null && protocol.isNotBlank()))
            val activeKind = kind
            if (activeKind != null) {
            Column(
                Modifier.weight(1f).verticalScroll(scroll).padding(vertical = 15.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Input(title, { title = it.take(80) }, "Display name (optional)")
                if (previous == null)
                    LocalSubscriptionPicker(
                        profile,
                        localId,
                        newLocalName,
                        enabled = !busy,
                        onSelect = { localId = it },
                        onNewName = { newLocalName = it },
                    )
                if (previous != null && previous.url.isNotBlank())
                    Text(
                        tr(
                            LocalLang.current,
                            "Editing a subscription server keeps it in this subscription; the next refresh may overwrite your changes.",
                        ),
                        color = Violet,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                    )
                if (!loaded) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (loaded && cat == null)
                    Text(
                        tr(
                            LocalLang.current,
                            "The form schema could not load. Enter a JSON object.",
                        ),
                        color = Violet,
                    )
                if (kind != "config" && kind != "smartdns" && cat != null) {
                    val displayNames =
                        mapOf(
                            "wireguard" to "WireGuard",
                            "openconnect" to "OpenConnect",
                            "openvpn-client" to "OpenVPN",
                            "ikev2-client" to "IKEv2",
                            "sstp-client" to "SSTP",
                            "masque-client" to "MASQUE",
                            "tailscale" to "Tailscale",
                            "awg" to "AmneziaWG",
                            "warp" to "WARP",
                            "tunnel_client" to "Tunnel",
                            "juicity" to "Juicity",
                            "mieru" to "Mieru",
                            "shadowquic" to "ShadowQUIC",
                            "sudoku" to "Sudoku",
                            "trusttunnel" to "TrustTunnel",
                            "dnstt" to "DNSTT",
                            "masterdns" to "MasterDNS",
                            "soar" to "Soar",
                            "gooserelay" to "GooseRelay",
                            "call" to "Call",
                            "bond" to "Bond",
                            "masque" to "MASQUE (WARP)",
                            "wireguard_legacy" to "WireGuard (legacy)",
                            "xray" to "Xray",
                            "ssh" to "SSH",
                            "snell" to "Snell",
                            "shadowtls" to "ShadowTLS",
                            "naive" to "Naive",
                            "socks" to "SOCKS",
                            "http" to "HTTP",
                            "hysteria" to "Hysteria",
                            "anytls" to "AnyTLS",
                            "shadowsocks" to "Shadowsocks",
                            "hysteria2" to "Hysteria 2",
                            "vmess" to "VMess",
                            "vless" to "VLESS",
                            "trojan" to "Trojan",
                            "tuic" to "TUIC",
                            "psiphon" to "Psiphon",
                            "tor" to "Tor",
                            "tailcat" to "Tailcat",
                        )
                    Pick(
                        "Protocol",
                        displayNames[protocol] ?: protocol.uppercase(),
                        cat.names(activeKind).map { displayNames[it] ?: it.uppercase() },
                        emptyLabel = "Select type",
                    ) { picked ->
                        val newType =
                            displayNames.entries.find { it.value == picked }?.key
                                ?: picked.lowercase()
                        if (newType != protocol) reset(activeKind, newType)
                    }
                    if (kind == "endpoint")
                        Text(
                            tr(
                                LocalLang.current,
                                "WireGuard, OpenConnect, OpenVPN, IKEv2, SSTP, MASQUE, Tailscale, AmneziaWG, WARP and Tunnel can all be created manually here, field by field.",
                            ),
                            color = Mist,
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                        )
                    if (schema != null)
                        Choices(listOf("Form", "JSON"), if (code) 1 else 0) { destination ->
                            if (destination == 1 && !code) {
                                if (invalid.isEmpty()) {
                                    raw = data.toString(2)
                                    code = true
                                    error = ""
                                } else error = "Fix the highlighted fields first."
                            } else if (destination == 0 && code) {
                                val v = runCatching { JSONObject(raw) }.getOrNull()
                                if (v != null && cat.protocol(activeKind, v.optString("type")) != null) {
                                    data = v
                                    code = false
                                    invalid.clear()
                                    error = ""
                                } else error = "Enter a JSON object with a supported type."
                            }
                        }
                }
                if (kind == "smartdns") {
                    // Same fields as Veloce Desktop: name (above),
                    // DNS type, server, port, private DoH path.
                    val transport = data.optString("transport", "https")
                    val isDoh = transport in setOf("https", "h3")
                    val defaultPort = when {
                        isDoh -> 443
                        transport in setOf("tls", "quic") -> 853
                        else -> 53
                    }
                    val typeLabels = mapOf(
                        "https" to "DoH (HTTPS)", "udp" to "Normal DNS (UDP)",
                        "h3" to "DoH3 (HTTP/3)", "tls" to "DoT (TLS)",
                        "quic" to "DoQ (QUIC)", "tcp" to "TCP DNS",
                    )
                    Pick(
                        "DNS type",
                        typeLabels[transport] ?: transport,
                        typeLabels.values.toList(),
                    ) { picked ->
                        val value = typeLabels.entries.find { it.value == picked }?.key ?: "https"
                        data = JSONObject(data.toString()).put("transport", value); error = ""
                    }
                    Input(
                        data.optString("server"),
                        { data = JSONObject(data.toString()).put("server", it.trim()); error = "" },
                        if (isDoh) "Server (dns.example.com)" else "Server (203.0.113.10)",
                    )
                    Input(
                        data.optInt("server_port", 0).takeIf { it > 0 }?.toString().orEmpty(),
                        { input ->
                            val next = JSONObject(data.toString())
                            input.filter(Char::isDigit).toIntOrNull()
                                ?.takeIf { it in 1..65535 }
                                ?.let { next.put("server_port", it) }
                                ?: next.remove("server_port")
                            data = next; error = ""
                        },
                        "Port (default $defaultPort)",
                    )
                    if (isDoh) {
                        var showPath by remember { mutableStateOf(false) }
                        OutlinedTextField(
                            data.optString("path"),
                            { data = JSONObject(data.toString()).put("path", it.trim()); error = "" },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            shape = RoundedCornerShape(18.dp),
                            label = { Text(tr(LocalLang.current, "Path")) },
                            placeholder = { Text("/q/<id>/<token>") },
                            visualTransformation =
                                if (showPath) VisualTransformation.None
                                else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { showPath = !showPath }) {
                                    Icon(
                                        if (showPath) Icons.Outlined.VisibilityOff
                                        else Icons.Outlined.Visibility,
                                        tr(LocalLang.current, if (showPath) "Hide path" else "Show path"),
                                    )
                                }
                            },
                        )
                        Text(
                            tr(LocalLang.current, "Keep this path private — it acts as a subscription credential."),
                            color = Violet, fontSize = 13.sp, lineHeight = 19.sp,
                        )
                    }
                    Text(
                        tr(
                            LocalLang.current,
                            if (isDoh)
                                "Authenticated DoH with a personal path usually registers your IP automatically on DNS queries. If your provider does not use a personal path, you may still need to verify your IP on their website."
                            else
                                "Normal DNS does not carry account credentials, so you may need to verify or register your current public IP on the provider's website (and update it again when your IP or network changes).",
                        ),
                        color = Mist, fontSize = 13.sp, lineHeight = 19.sp,
                    )
                }
                if (kind == "config")
                    Text(
                        tr(
                            LocalLang.current,
                            "Paste a trusted JSON configuration with tagged outbounds or endpoints. The core imports the server and its dependencies; Veloce manages the tunnel, DNS, routing, LAN sharing and logs.",
                        ),
                        color = Violet,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                    )
                if (loaded && useJson) {
                    OutlinedTextField(
                        raw,
                        {
                            raw = it
                            error = ""
                        },
                        label = { Text("JSON") },
                        minLines = 12,
                        maxLines = 22,
                        modifier = Modifier.fillMaxWidth(),
                        textStyle =
                            LocalTextStyle.current.copy(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 13.sp,
                                textDirection = androidx.compose.ui.text.style.TextDirection.Ltr,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Left,
                            ),
                        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                    )
                    TextButton(
                        onClick = {
                            runCatching {
                                    raw = JSONObject(raw).toString(2)
                                    error = ""
                                }
                                .onFailure { error = "Invalid JSON object." }
                        }
                    ) {
                        Text(tr(LocalLang.current, "Format JSON"))
                    }
                } else if (loaded && cat != null && schema != null) {
                    Text(
                        tr(
                            LocalLang.current,
                            "Blank fields keep the core default. * marks schema requirements. Use JSON for maps, lists or a custom transport.",
                        ),
                        color = Mist,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                    )
                    key(kind, protocol) {
                        SchemaFields(cat, schema, data, 0, showAll, invalid, "root") {
                            data = it
                            error = ""
                        }
                    }
                    OutlinedButton(
                        onClick = { showAll = !showAll },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            tr(
                                LocalLang.current,
                                if (showAll) "Hide optional fields"
                                else "Show all optional fields",
                            )
                        )
                    }
                }
                if (protocol == "ssh")
                    Text(tr(LocalLang.current, "Pin the host key to verify the server identity."), color = Violet)
                if (protocol == "naive")
                    Text(tr(LocalLang.current, "NaiveProxy requires a Cronet-enabled build."), color = Violet)
                if (kind != "config" && kind != "smartdns" &&
                    protocol !in setOf("psiphon", "tor", "aether", "")
                )
                    ChainPick(
                        chain,
                        profile,
                        (previousNode ?: previous?.nodes?.firstOrNull())
                            ?.id.orEmpty(),
                        enabled = !busy,
                    ) { chain = it; error = "" }
                if (protocol in setOf("bond", "tunnel_client", "xray"))
                    Text(
                        tr(
                            LocalLang.current,
                            "The nested outbound (Bond, Tunnel) and the Xray xconfig are edited as JSON objects, exactly as the core reads them.",
                        ),
                        color = Violet,
                    )
            }
            if (error.isNotBlank() || invalid.isNotEmpty())
                Text(
                    trMessage(
                        LocalLang.current,
                        error.ifBlank { invalid.values.firstOrNull().orEmpty() },
                    ),
                    color = Coral,
                )
            Button(
                modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp).height(52.dp),
                enabled = loaded && !busy && invalid.isEmpty() && localReady,
                onClick = {
                    val doc = if (useJson) runCatching { JSONObject(raw) }.getOrNull() else data
                    when {
                        doc == null -> error = "Check your JSON."
                        kind != "config" && doc.optString("type").isBlank() ->
                            error = "Choose a protocol."
                        else ->
                            vm.saveManual(
                                title,
                                doc.toString(),
                                activeKind,
                                previous,
                                previousNode,
                                localId,
                                newLocalName,
                                if (activeKind == "config" || activeKind == "smartdns" ||
                                    doc.optString("type") in
                                        setOf("psiphon", "tor", "aether", "smartdns")
                                )
                                    ChainSettings()
                                else chain,
                            )
                    }
                },
            ) {
                Text(
                    tr(LocalLang.current, if (busy) "Checking…" else "Validate and save")
                )
            }
            /**
             * Editing an existing config can also delete it (with
             * confirmation); adding a new one has nothing to delete.
             */
            val editingNode = previousNode ?: previous?.nodes?.singleOrNull()
            if (previous != null && editingNode != null)
                DeleteConfigButton(editingNode.name, enabled = !busy) {
                    vm.removeNode(previous, editingNode)
                    dismiss()
                }
            }
        }
    }
}
