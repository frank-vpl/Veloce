/**
 * Aether profile form: no server, link or config file — the bundled
 * Aether core registers a free Cloudflare WARP identity and scans for a
 * gateway itself. The same form adds a profile (Add servers → Aether)
 * and edits an existing one (the pencil on its server row), prefilled
 * with every setting. Field order mirrors Veloce Desktop.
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
private fun AetherPick(
    label: String,
    desc: String,
    value: String,
    options: List<Pair<String, String>>,
    enabled: Boolean,
    select: (String) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(tr(LocalLang.current, label), fontSize = 15.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium)
        if (desc.isNotBlank())
            Text(tr(LocalLang.current, desc), color = Mist, fontSize = 12.sp, lineHeight = 17.sp)
        Box {
            OutlinedButton(
                onClick = { open = true },
                enabled = enabled,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(15.dp),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "⁦" +
                            tr(
                                LocalLang.current,
                                options.firstOrNull { it.first == value }?.second
                                    ?: value.ifBlank { "Default" },
                            ) +
                            "⁩",
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        fontSize = 14.sp,
                    )
                    Icon(Icons.Outlined.ArrowDropDown, null)
                }
            }
            DropdownMenu(
                expanded = open,
                onDismissRequest = { open = false },
                modifier = Modifier.heightIn(max = 360.dp),
            ) {
                options.forEach { (v, text) ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                tr(LocalLang.current, text),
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
}

@Composable
private fun AetherText(
    label: String,
    desc: String,
    placeholder: String,
    value: String,
    enabled: Boolean,
    numeric: Boolean = false,
    change: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        OutlinedTextField(
            value,
            change,
            label = { Text(tr(LocalLang.current, label)) },
            placeholder = { Text(placeholder) },
            enabled = enabled,
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            keyboardOptions =
                KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false,
                    keyboardType = if (numeric) KeyboardType.Number else KeyboardType.Text,
                ),
            textStyle =
                LocalTextStyle.current.copy(
                    textDirection = androidx.compose.ui.text.style.TextDirection.Ltr,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Left,
                ),
        )
        if (desc.isNotBlank())
            Text(tr(LocalLang.current, desc), color = Mist, fontSize = 12.sp, lineHeight = 17.sp)
    }
}

@Composable
private fun AetherToggle(
    label: String,
    desc: String,
    value: Boolean,
    enabled: Boolean,
    set: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth()
            .clickable(enabled = enabled) { set(!value) }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(tr(LocalLang.current, label), fontWeight = androidx.compose.ui.text.font.FontWeight.Medium, fontSize = 15.sp)
            Text(tr(LocalLang.current, desc), color = Mist, fontSize = 12.sp, lineHeight = 17.sp)
        }
        Switch(value, onCheckedChange = null, enabled = enabled)
    }
}

/** The Aether profile form fields (see the file header). */
@Composable
fun AetherForm(
    value: AetherSettings,
    set: (AetherSettings) -> Unit,
    enabled: Boolean = true,
    profile: Profile? = null,
    selfId: String = "",
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val unavailable = remember { Aether.unavailableReason(ctx) }
    val usable = enabled && unavailable.isEmpty()
    var op by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    val masqueFamily = value.protocol in setOf("masque", "gool", "mim")
    val protocolOptions =
        listOf(
            "masque" to "MASQUE (recommended)",
            "wg" to "WireGuard",
            "gool" to "Gool · WireGuard in MASQUE",
            "gool-classic" to "Gool classic · WireGuard in WireGuard",
            "mim" to "MASQUE-in-MASQUE",
        )

    /**
     * Endpoint scan and WARP key generation, like PattNG's Aether
     * editor: scan runs the core with these settings and fills the
     * manual peer with the gateway it finds; key generation registers
     * fresh WireGuard/MASQUE identities. Both stay cancellable, and
     * neither runs while an Aether session is connected.
     */
    fun runOp(which: String) {
        note = ""
        error = ""
        if (which == "scan") {
            val problem = Aether.error(value.copy(peer = ""))
            if (problem.isNotEmpty()) {
                error = problem
                return
            }
        }
        if (Tunnel.live.value.phase == Phase.STARTING ||
            Tunnel.live.value.phase == Phase.STOPPING
        ) {
            error = "Please disconnect first"
            return
        }
        op = which
        AetherRuntime.resetOpCancel()
        scope.launch {
            try {
                if (which == "scan") {
                    val peer =
                        withContext(Dispatchers.IO) { AetherRuntime.scan(ctx, value) }
                    set(value.copy(peer = peer))
                    note = "Endpoint found and filled in. Save to keep it."
                } else {
                    withContext(Dispatchers.IO) {
                        AetherRuntime.registerKeys(
                            ctx,
                            kind.ifBlank { value.protocol },
                            value.fragment,
                            value.ech,
                        )
                    }
                    note = "WARP keys generated. They apply on the next connection."
                }
            } catch (_: AetherCancelled) {
                note = Aether.CANCELLED
            } catch (e: Exception) {
                val message = e.message.orEmpty()
                if (Aether.CANCELLED in message) note = Aether.CANCELLED
                else error = message.ifBlank { "Failed" }
            } finally {
                op = ""
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(
            tr(
                LocalLang.current,
                "Aether connects through Cloudflare WARP with no server or config file. It registers a free identity and finds a working gateway automatically; the first connection can take a while.",
            ),
            color = Mist,
            fontSize = 13.sp,
            lineHeight = 19.sp,
        )
        if (unavailable.isNotEmpty())
            Text(tr(LocalLang.current, unavailable), color = Coral, fontSize = 13.sp, lineHeight = 19.sp)
        AetherPick("Aether protocol", "", value.protocol, protocolOptions, usable) {
            set(value.copy(protocol = it))
        }
        AetherPick(
            "Gateway scan",
            "How Aether searches for a reachable Cloudflare gateway.",
            value.scan,
            listOf(
                "turbo" to "Turbo · first answer",
                "balanced" to "Balanced (default)",
                "thorough" to "Thorough · sweep ranges",
                "verified" to "Verified edges only",
                "ironclad" to "Ironclad · real traffic check",
            ),
            usable,
        ) { set(value.copy(scan = it)) }
        AetherPick(
            "IP version",
            "",
            value.ip,
            listOf(
                "v4" to "IPv4 only",
                "v6" to "IPv6 only",
                "both" to "IPv4 and IPv6",
            ),
            usable,
        ) { set(value.copy(ip = it)) }
        if (masqueFamily)
            AetherPick(
                "MASQUE transport",
                "",
                value.transport,
                listOf(
                    "h3" to "HTTP/3 · QUIC (default)",
                    "h2" to "HTTP/2 · TCP",
                ),
                usable,
            ) { set(value.copy(transport = it)) }
        AetherPick(
            "Obfuscation (noize)",
            "",
            value.noize,
            listOf(
                "" to "Default",
                "off" to "Off",
                "light" to "Light",
                "firewall" to "Firewall",
                "balanced" to "Balanced",
                "gfw" to "GFW",
                "aggressive" to "Aggressive",
            ),
            usable,
        ) { set(value.copy(noize = it)) }
        AetherToggle(
            "Encrypted Client Hello (ECH)",
            "Hide the MASQUE server name; the key is looked up over DNS.",
            value.ech,
            usable,
        ) { set(value.copy(ech = it)) }
        AetherToggle(
            "Fragment ClientHello",
            "Split the TLS ClientHello on HTTP/2 and WARP API calls, for networks that reset it.",
            value.fragment,
            usable,
        ) { set(value.copy(fragment = it)) }
        AetherText(
            "Manual peer (optional)",
            if (value.protocol in setOf("gool-classic", "mim"))
                "Empty scans automatically. One peer, or outer,inner for both hops."
            else "Empty scans automatically. A fixed ip:port skips scanning.",
            "162.159.198.1:443",
            value.peer,
            usable,
        ) { set(value.copy(peer = it)) }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(
                onClick = { runOp("scan") },
                enabled = usable && op.isEmpty(),
            ) {
                if (op == "scan") CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                else Icon(Icons.Outlined.Radar, null, Modifier.size(16.dp))
                Spacer(Modifier.width(7.dp))
                Text(
                    tr(
                        LocalLang.current,
                        if (op == "scan") "Scanning endpoint…" else "Scan endpoint",
                    )
                )
            }
            if (op.isNotEmpty())
                OutlinedButton(onClick = { AetherRuntime.cancelOp() }) {
                    Text(tr(LocalLang.current, "Cancel"))
                }
        }
        Text(
            tr(
                LocalLang.current,
                "Scan runs Aether with your current settings and fills the manual peer with the gateway it finds.",
            ),
            color = Mist,
            fontSize = 12.sp,
            lineHeight = 17.sp,
        )
        AetherText(
            "Exit location (optional)",
            "Refuse exits outside these countries, or block listed ones with !.",
            "!IR  ·  DE,SE",
            value.exitLoc,
            usable,
        ) { set(value.copy(exitLoc = it)) }
        if (value.protocol == "gool")
            AetherText(
                "NAT64 (Gool)",
                "auto, off, a country list such as NL,GB, or your own /96 prefix.",
                "auto",
                value.nat64,
                usable,
            ) { set(value.copy(nat64 = it)) }
        AetherText(
            "Tunnel DNS (optional)",
            "Resolvers Aether uses inside the tunnel.",
            "1.1.1.1,1.0.0.1",
            value.dns,
            usable,
        ) { set(value.copy(dns = it)) }
        AetherText(
            "WireGuard keepalive (seconds)",
            "",
            "5",
            if (value.keepalive < 0) "" else value.keepalive.toString(),
            usable,
            numeric = true,
        ) { set(value.copy(keepalive = it.trim().toIntOrNull() ?: -1)) }
        AetherPick(
            "WARP keys",
            "Register fresh WARP identities (WireGuard / MASQUE keys). Existing keys stay in place until the new ones are ready.",
            kind.ifBlank { value.protocol },
            listOf("all" to "All keys") + protocolOptions,
            usable && op.isEmpty(),
        ) { kind = it }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(
                onClick = { runOp("keys") },
                enabled = usable && op.isEmpty(),
            ) {
                if (op == "keys") CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                else Icon(Icons.Outlined.VpnKey, null, Modifier.size(16.dp))
                Spacer(Modifier.width(7.dp))
                Text(
                    tr(
                        LocalLang.current,
                        if (op == "keys") "Generating WARP keys…" else "Generate WARP keys",
                    )
                )
            }
            if (op.isNotEmpty())
                OutlinedButton(onClick = { AetherRuntime.cancelOp() }) {
                    Text(tr(LocalLang.current, "Cancel"))
                }
        }
        if (note.isNotEmpty())
            Text(trMessage(LocalLang.current, note), color = tint, fontSize = 13.sp)
        if (error.isNotEmpty())
            Text(trMessage(LocalLang.current, error), color = Coral, fontSize = 13.sp)
        if (profile != null)
            ChainPick(
                ChainSettings(
                    value.chainMode,
                    value.chainPartnerId,
                    value.chainPartnerName,
                ),
                profile,
                selfId,
                enabled = usable,
                selfIsAether = true,
                selfAetherProtocol = value.protocol,
            ) { picked ->
                set(
                    value.copy(
                        chainMode = picked.mode,
                        chainPartnerId = picked.partnerId,
                        chainPartnerName = picked.partnerName,
                    )
                )
            }
        Text(
            tr(LocalLang.current, "Settings apply on reconnect."),
            color = Mist,
            fontSize = 12.sp,
        )
    }
}

/**
 * Edit dialog opened by the pencil on an Aether server row: every
 * setting prefilled, id and selection preserved on save.
 */
@Composable
fun AetherDialog(
    busy: Boolean,
    source: Source,
    node: Node,
    profile: Profile,
    vm: VeloceModel,
    dismiss: () -> Unit,
) {
    val ctx = LocalContext.current
    var name by remember(source.id, node.id) { mutableStateOf(configEditName(node, source)) }
    var settings by remember(source.id, node.id) { mutableStateOf(Aether.settingsOf(node)) }
    var error by remember { mutableStateOf("") }
    val unavailable = remember { Aether.unavailableReason(ctx) }
    Dialog(
        onDismissRequest = { if (!busy) dismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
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
                    tr(LocalLang.current, "Edit Aether settings"),
                    fontSize = 22.sp,
                    modifier = Modifier.weight(1f),
                )
                if (busy) CircularProgressIndicator(Modifier.size(24.dp))
            }
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Input(name, { name = it.take(60) }, "Name (optional)")
                AetherForm(
                    settings, { settings = it; error = "" },
                    enabled = !busy, profile = profile, selfId = node.id,
                )
            }
            if (error.isNotEmpty())
                Text(trMessage(LocalLang.current, error), color = Coral)
            Button(
                modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp).height(52.dp),
                enabled = !busy && unavailable.isEmpty(),
                onClick = {
                    val problem = Aether.error(settings)
                    if (problem.isNotEmpty()) error = problem
                    else vm.saveAether(name, settings, source, node)
                },
            ) {
                Text(tr(LocalLang.current, if (busy) "Checking…" else "Save changes"))
            }
            DeleteConfigButton(node.name, enabled = !busy) {
                vm.removeNode(source, node)
                dismiss()
            }
        }
    }
}
