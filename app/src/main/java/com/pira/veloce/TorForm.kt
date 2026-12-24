// Tor profile form. The same form adds a profile (Add servers →
// Tor) and edits one (the pencil on its server row). The chain
// direction is chosen here, in the saved profile only — connecting
// never asks.
package com.pira.veloce

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

val TorModeLabels =
    listOf(
        "alone" to "Tor alone",
        "server-after" to "Server after Tor",
        "tor-after" to "Tor after server",
        "tor-aether" to "Tor after Aether",
    )

fun torModeDesc(mode: String): String =
    when (mode) {
        "alone" ->
            "Traffic exits through the free Tor network. No server of your own is needed; the first connection can take a while."
        "server-after" ->
            "Tor carries you to your chosen server (any protocol); traffic exits through that server. Use it when your server is filtered but Tor still works."
        "tor-after" ->
            "Your chosen server carries Tor; traffic exits through Tor. Use it when Tor itself is filtered but your server still works."
        "tor-aether" ->
            "Aether (WARP) carries Tor; traffic exits through Tor."
        else -> ""
    }

@Composable
fun TorForm(
    value: TorSettings,
    profile: Profile,
    change: (TorSettings) -> Unit,
    enabled: Boolean,
) {
    Column(verticalArrangement = Arrangement.spacedBy(13.dp)) {
        Text(
            tr(
                LocalLang.current,
                "Tor is a free anonymity network, embedded in the sing-box (Hiddify) core. Chain it with your own server or Aether when one of them is filtered.",
            ),
            color = Mist,
            fontSize = 13.sp,
            lineHeight = 19.sp,
        )
        PsiphonPick("Chain direction", value.mode, TorModeLabels, enabled) { mode ->
            change(value.copy(mode = mode, partnerId = "", partnerName = ""))
        }
        Text(
            tr(LocalLang.current, torModeDesc(value.mode)),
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
                            "Add an Aether profile first, then chain Tor with it."
                        else
                            "Add a server first (any protocol), then chain Tor with it.",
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
        PsiphonCountryPick(value.exitCountry, enabled) {
            change(value.copy(exitCountry = it))
        }
        OutlinedTextField(
            value.bridges,
            { change(value.copy(bridges = it.take(4000))) },
            label = { Text(tr(LocalLang.current, "Bridges (optional, one per line)")) },
            enabled = enabled,
            minLines = 2,
            maxLines = 5,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            textStyle =
                LocalTextStyle.current.copy(
                    textDirection = androidx.compose.ui.text.style.TextDirection.Ltr,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Left,
                ),
        )
        Text(
            tr(
                LocalLang.current,
                "Bridge lines from bridges.torproject.org help when Tor is blocked. Pluggable transports such as obfs4 need their transport program, which is not bundled.",
            ),
            color = Mist,
            fontSize = 13.sp,
            lineHeight = 19.sp,
        )
    }
}

// Edit dialog opened by the pencil on a Tor server row.
@Composable
fun TorDialog(
    busy: Boolean,
    source: Source,
    node: Node,
    profile: Profile,
    vm: VeloceModel,
    dismiss: () -> Unit,
) {
    var name by remember(source.id, node.id) { mutableStateOf(node.name) }
    var settings by remember(source.id, node.id) {
        mutableStateOf(Tor.settingsOf(node))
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
                    tr(LocalLang.current, "Edit Tor profile"),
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
                TorForm(settings, profile, { settings = it; error = "" }, !busy)
            }
            if (error.isNotEmpty())
                Text(trMessage(LocalLang.current, error), color = Coral)
            Button(
                modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp).height(52.dp),
                enabled = !busy,
                onClick = {
                    val problem = Tor.error(settings)
                    if (problem.isNotEmpty()) error = problem
                    else vm.saveTor(name, settings, source, node, null, "")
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
