// Psiphon profile form and the connect-time chain picker. The same
// form adds a profile (Add servers → Psiphon) and edits one (the
// pencil on its server row). At connect time the picker asks which
// direction the selected server/Aether profile chains with Psiphon,
// through Psiphon's local SOCKS5 port and sing-box detours.
package com.pira.veloce

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.util.Locale

// Mode value -> label shown in pickers. Wording names the hop order,
// never only VLESS: any sing-box server protocol can be the partner.
val PsiphonModeLabels =
    listOf(
        "alone" to "Psiphon alone",
        "server-after" to "Server after Psiphon",
        "psiphon-after" to "Psiphon after server",
        "aether-after" to "Aether after Psiphon",
        "psiphon-aether" to "Psiphon after Aether",
    )

fun psiphonModeDesc(mode: String): String =
    when (mode) {
        "alone" -> "Traffic exits through the free Psiphon network. No server of your own is needed."
        "server-after" ->
            "Psiphon carries you to your chosen server (any protocol: VLESS, VMess, Trojan, Shadowsocks, Hysteria2, TUIC, WireGuard, …); traffic exits through that server. Use it when your server is filtered but Psiphon still works."
        "psiphon-after" ->
            "Your chosen server carries Psiphon; traffic exits through Psiphon. Use it when Psiphon itself is filtered but your server still works."
        "aether-after" ->
            "Psiphon carries the Aether (WARP) tunnel; traffic exits through Cloudflare WARP."
        "psiphon-aether" ->
            "Aether (WARP) carries Psiphon; traffic exits through Psiphon."
        else -> ""
    }

@Composable
private fun PsiphonPick(
    label: String,
    value: String,
    options: List<Pair<String, String>>,
    enabled: Boolean,
    select: (String) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            tr(LocalLang.current, label),
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
        )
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
                                options.firstOrNull { it.first == value }?.second ?: value,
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
                modifier = Modifier.heightIn(max = 380.dp),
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
fun PsiphonCountryPick(
    region: String,
    enabled: Boolean,
    select: (String) -> Unit,
) {
    val lang = LocalLang.current
    val codes =
        (Psiphon.EGRESS_COUNTRIES +
                region.trim().uppercase().takeIf { it.length == 2 }
                    ?.let { listOf(it) }.orEmpty())
            .distinct()
    val options =
        listOf("" to "Automatic") +
            codes
                .map { code ->
                    val name =
                        Locale("", code).getDisplayCountry(Locale(lang))
                            .ifBlank { code }
                    code to (name + " (" + code + ")")
                }
                .sortedBy { it.second }
    PsiphonPick("Exit country", region.trim().uppercase(), options, enabled, select)
}

@Composable
fun PsiphonForm(
    value: PsiphonSettings,
    profile: Profile,
    change: (PsiphonSettings) -> Unit,
    enabled: Boolean,
) {
    val ctx = LocalContext.current
    val unavailable = Psiphon.unavailableReason(ctx, value)
    Column(verticalArrangement = Arrangement.spacedBy(13.dp)) {
        Text(
            tr(
                LocalLang.current,
                "Psiphon is a free censorship-circumvention network. Chain it with your own server or Aether when one of them is filtered.",
            ),
            color = Mist,
            fontSize = 13.sp,
            lineHeight = 19.sp,
        )
        PsiphonPick("Chain direction", value.mode, PsiphonModeLabels, enabled) { mode ->
            change(value.copy(mode = mode, partnerId = "", partnerName = ""))
        }
        Text(
            tr(LocalLang.current, psiphonModeDesc(value.mode)),
            color = Mist,
            fontSize = 13.sp,
            lineHeight = 19.sp,
        )
        if (value.needsServer || value.needsAether) {
            val partners =
                profile.nodes.filter {
                    if (value.needsAether) Aether.isAether(it)
                    else Psiphon.isServerPartner(it)
                }
            if (partners.isEmpty())
                Text(
                    tr(
                        LocalLang.current,
                        if (value.needsAether)
                            "Add an Aether profile first, then chain Psiphon with it."
                        else
                            "Add a server first (any protocol), then chain Psiphon with it.",
                    ),
                    color = Coral,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                )
            else
                PsiphonPick(
                    if (value.needsAether) "Aether profile" else "Server",
                    value.partnerId,
                    partners.map { it.id to (it.name + " · " + it.displayKind) },
                    enabled,
                ) { id ->
                    val partner = partners.find { it.id == id }
                    change(
                        value.copy(
                            partnerId = id,
                            partnerName = partner?.name.orEmpty(),
                        )
                    )
                }
        }
        PsiphonCountryPick(value.region, enabled) {
            change(value.copy(region = it))
        }
        if (value.mode != "psiphon-after")
            PsiphonPick(
                "Psiphon transport",
                value.transport,
                listOf(
                    "auto" to "Automatic",
                    "cdn" to "CDN fronting only",
                    "direct" to "Direct only",
                ),
                enabled,
            ) { change(value.copy(transport = it)) }
        if (unavailable.isNotEmpty())
            Text(
                tr(LocalLang.current, unavailable),
                color = Coral,
                fontSize = 13.sp,
                lineHeight = 19.sp,
            )
    }
}

// Edit dialog opened by the pencil on a Psiphon server row.
@Composable
fun PsiphonDialog(
    busy: Boolean,
    source: Source,
    node: Node,
    profile: Profile,
    vm: VeloceModel,
    dismiss: () -> Unit,
) {
    var name by remember(source.id, node.id) { mutableStateOf(node.name) }
    var settings by remember(source.id, node.id) {
        mutableStateOf(Psiphon.settingsOf(node))
    }
    var error by remember { mutableStateOf("") }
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
                    tr(LocalLang.current, "Edit Psiphon profile"),
                    fontSize = 22.sp,
                    modifier = Modifier.weight(1f),
                )
                if (busy) CircularProgressIndicator(Modifier.size(24.dp))
            }
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState())
                    .padding(vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Input(name, { name = it.take(60) }, "Name (optional)")
                PsiphonForm(settings, profile, { settings = it; error = "" }, !busy)
            }
            if (error.isNotEmpty())
                Text(trMessage(LocalLang.current, error), color = Coral)
            Button(
                modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp).height(52.dp),
                enabled = !busy,
                onClick = {
                    val problem = Psiphon.error(settings)
                    if (problem.isNotEmpty()) error = problem
                    else vm.savePsiphon(name, settings, source, node, null, "")
                },
            ) {
                Text(tr(LocalLang.current, if (busy) "Checking…" else "Save changes"))
            }
        }
    }
}

// Connect-time picker: which config goes behind/before Psiphon, or
// none. The last choice is preselected and persisted by the caller.
@Composable
fun ChainPickerDialog(
    selected: Node,
    policy: Policy,
    onPick: (mode: String, region: String) -> Unit,
    dismiss: () -> Unit,
) {
    val options =
        listOf("off" to "No Psiphon chain") +
            when {
                Aether.isAether(selected) ->
                    listOf(
                        "aether-after" to "Aether after Psiphon",
                        "psiphon-aether" to "Psiphon after Aether",
                        "alone" to "Psiphon alone",
                    )
                else ->
                    listOf(
                        "server-after" to "Server after Psiphon",
                        "psiphon-after" to "Psiphon after server",
                        "alone" to "Psiphon alone",
                    )
            }
    var mode by remember(selected.id) {
        mutableStateOf(
            policy.chainMode.takeIf { last -> options.any { it.first == last } } ?: "off"
        )
    }
    var region by remember(selected.id) { mutableStateOf(policy.chainRegion) }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(tr(LocalLang.current, "Connect with Psiphon?")) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    tr(LocalLang.current, "Selected:") + " " + selected.name +
                        " · " + selected.displayKind,
                    color = Mist,
                    fontSize = 13.sp,
                )
                options.forEach { (value, label) ->
                    Row(
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                if (mode == value) tint.copy(.20f) else Panel
                            )
                            .clickable { mode = value }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(mode == value, { mode = value })
                        Column(Modifier.weight(1f)) {
                            Text(tr(LocalLang.current, label), fontSize = 15.sp)
                            if (value != "off")
                                Text(
                                    tr(LocalLang.current, psiphonModeDesc(value)),
                                    color = Mist,
                                    fontSize = 12.sp,
                                    lineHeight = 17.sp,
                                )
                        }
                    }
                }
                if (mode != "off")
                    PsiphonCountryPick(region, enabled = true) { region = it }
            }
        },
        confirmButton = {
            TextButton(onClick = { onPick(mode, region) }) {
                Text(tr(LocalLang.current, "Connect"))
            }
        },
        dismissButton = {
            TextButton(onClick = dismiss) {
                Text(tr(LocalLang.current, "Cancel"))
            }
        },
    )
}
