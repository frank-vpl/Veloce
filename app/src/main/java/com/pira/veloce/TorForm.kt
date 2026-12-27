/**
 * Tor profile form. The same form adds a profile (Add servers →
 * Tor) and edits one (the pencil on its server row). The chain
 * direction is chosen here, in the saved profile only — connecting
 * never asks.
 */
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

val TorModeLabels =
    listOf(
        "alone" to "Tor alone",
        "server-after" to "Server after Tor",
        "tor-after" to "Tor after server",
        "psiphon-after-tor" to "Psiphon after Tor",
        "tor-after-psiphon" to "Tor after Psiphon",
        "aether-after-tor" to "Aether after Tor",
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
        "psiphon-after-tor" ->
            "Tor carries Psiphon; traffic exits through Psiphon. Use it when Psiphon itself is filtered but Tor still works."
        "tor-after-psiphon" ->
            "Psiphon carries Tor; traffic exits through Tor. Use it when Tor itself is filtered but Psiphon still works."
        "aether-after-tor" ->
            "Tor carries the Aether (WARP) tunnel; traffic exits through Cloudflare WARP."
        "tor-aether" ->
            "Aether (WARP) carries Tor; traffic exits through Tor."
        else -> ""
    }

/** The Tor profile form fields (see the file header). */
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
                "Tor is a free anonymity network. Chain it with your own server, Psiphon or Aether when one of them is filtered.",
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
        if (value.needsPartner) {
            val partners =
                profile.nodes.filter {
                    when {
                        value.needsAether -> Aether.isAether(it)
                        value.needsPsiphon -> Psiphon.isPsiphon(it)
                        // Server-after Tor also accepts Psiphon
                        // and Aether as the exit; Tor-after also
                        // accepts Psiphon as the first hop. A
                        // partner with its own chain is listed too
                        // and runs alone as one hop here.
                        value.mode == "server-after" ->
                            Psiphon.isServerPartner(it) ||
                                Psiphon.isPsiphon(it) ||
                                Aether.isAether(it)
                        else ->
                            Psiphon.isServerPartner(it) ||
                                Psiphon.isPsiphon(it)
                    }
                }
            if (partners.isEmpty())
                Text(
                    tr(
                        LocalLang.current,
                        when {
                            value.needsAether ->
                                "Add an Aether profile first, then chain Tor with it."
                            value.needsPsiphon ->
                                "Add a Psiphon profile first, then chain Tor with it."
                            else ->
                                "Add a server first (any protocol), a Psiphon or an Aether profile, then chain Tor with it."
                        },
                    ),
                    color = Coral,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                )
            else
                PsiphonPick(
                    when {
                        value.needsAether -> "Aether profile"
                        value.needsPsiphon -> "Psiphon profile"
                        else -> "Other config"
                    },
                    value.partnerId,
                    partners.map {
                        it.id to chainPartnerLabel(it, LocalLang.current)
                    },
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
            val chosen = profile.nodes.find { it.id == value.partnerId }
            if (chosen != null && Chain.isChained(chosen))
                Text(
                    tr(LocalLang.current, ChainPartnerAloneNote),
                    color = Mist,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                )
        }
        PsiphonCountryPick(value.exitCountry, enabled) {
            change(value.copy(exitCountry = it))
        }
        TorBridgeFetch(value, change, enabled)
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
                "Bridge lines from bridges.torproject.org help when Tor is blocked. obfs4, WebTunnel and Snowflake bridges are supported.",
            ),
            color = Mist,
            fontSize = 13.sp,
            lineHeight = 19.sp,
        )
    }
}

/**
 * Automatic bridge fetch, mirroring bridges.torproject.org/options:
 * pick a bridge type, tick IPv6 for IPv6 bridges, fetch. Fetched
 * lines are added to the bridges field below (manual paste keeps
 * working and is never overwritten). If BridgeDB asks for a
 * captcha, Veloce does not bypass it: it uses Tor's public default
 * bridges and says so, or asks the user to solve the captcha on
 * the options page in a browser and paste the lines.
 */
@Composable
fun TorBridgeFetch(
    value: TorSettings,
    change: (TorSettings) -> Unit,
    enabled: Boolean,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var type by remember { mutableStateOf("obfs4") }
    var ipv6 by remember { mutableStateOf(false) }
    var fetching by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var statusError by remember { mutableStateOf(false) }
    val ipv6Applies = type !in setOf("snowflake", "meek-azure")
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PsiphonPick(
            "Bridge type",
            type,
            TorBridges.TYPES,
            enabled && !fetching,
        ) {
            type = it
            status = ""
        }
        Row(
            Modifier.fillMaxWidth()
                .clickable(enabled = enabled && !fetching && ipv6Applies) {
                    ipv6 = !ipv6
                },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(
                checked = ipv6 && ipv6Applies,
                onCheckedChange = null,
                enabled = enabled && !fetching && ipv6Applies,
            )
            Text(
                tr(LocalLang.current, "IPv6 bridges only"),
                fontSize = 15.sp,
                modifier = Modifier.weight(1f),
            )
        }
        if (!ipv6Applies)
            Text(
                tr(
                    LocalLang.current,
                    "IPv6 does not apply to Snowflake and meek-azure built-in bridges.",
                ),
                color = Mist,
                fontSize = 12.sp,
                lineHeight = 17.sp,
            )
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = {
                    fetching = true
                    status = ""
                    statusError = false
                    val bridgesAtStart = value.bridges
                    scope.launch {
                        try {
                            val result =
                                withContext(Dispatchers.IO) {
                                    TorBridges.fetch(type, ipv6 && ipv6Applies)
                                }
                            val existing =
                                bridgesAtStart.lines()
                                    .map { it.trim() }
                                    .filter { it.isNotEmpty() }
                            val merged =
                                (existing + result.lines).distinct()
                                    .joinToString("\n")
                            change(
                                value.copy(
                                    bridges =
                                        if (merged.length <= 4000) merged
                                        else result.lines.joinToString("\n")
                                )
                            )
                            status =
                                when {
                                    result.captcha ->
                                        "The options page asked for a captcha, so Tor's public default bridges were fetched and added below instead. For fresh bridges, open bridges.torproject.org/options, solve the captcha there, and paste the lines."
                                    result.builtIn ->
                                        "Built-in bridges fetched and added below. Review them, then save."
                                    else ->
                                        "Bridges fetched and added below. Review them, then save."
                                }
                        } catch (_: TorBridges.CaptchaException) {
                            statusError = true
                            status =
                                "The options page asked for a captcha, so no bridges were fetched. Open bridges.torproject.org/options in your browser, solve the captcha there, and paste the bridge lines here. Veloce does not bypass the captcha."
                        } catch (_: Exception) {
                            statusError = true
                            status =
                                "Could not fetch bridges. Check your connection, or open bridges.torproject.org/options and paste the bridge lines here."
                        } finally {
                            fetching = false
                        }
                    }
                },
                enabled = enabled && !fetching,
                modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
            ) {
                if (fetching) {
                    CircularProgressIndicator(Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                }
                Text(
                    tr(
                        LocalLang.current,
                        if (fetching) "Fetching bridges…"
                        else "Fetch bridges automatically",
                    ),
                    textAlign = TextAlign.Center,
                )
            }
            OutlinedButton(
                onClick = {
                    runCatching {
                        context.startActivity(
                            Intent(
                                Intent.ACTION_VIEW,
                                Uri.parse(TorBridges.OPTIONS_PAGE),
                            )
                        )
                    }
                },
                enabled = enabled,
                modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                shape = RoundedCornerShape(15.dp),
            ) {
                Text(
                    tr(
                        LocalLang.current,
                        "Open bridges.torproject.org/options",
                    ),
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                    textAlign = TextAlign.Center,
                )
            }
            OutlinedButton(
                onClick = {
                    runCatching {
                        context.startActivity(
                            Intent(
                                Intent.ACTION_VIEW,
                                Uri.parse("https://t.me/GetBridgesBot"),
                            )
                        )
                    }
                },
                enabled = enabled,
                modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                shape = RoundedCornerShape(15.dp),
            ) {
                Text(
                    tr(
                        LocalLang.current,
                        "Open @GetBridgesBot on Telegram",
                    ),
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                    textAlign = TextAlign.Center,
                )
            }
        }
        if (status.isNotEmpty())
            Text(
                tr(LocalLang.current, status),
                color = if (statusError) Coral else Mist,
                fontSize = 13.sp,
                lineHeight = 19.sp,
            )
        Text(
            tr(
                LocalLang.current,
                "Automatic fetch asks bridges.torproject.org directly (not through Tor), like opening its options page: choose a type, tick IPv6 if you need IPv6 bridges, then fetch. obfs4, WebTunnel and vanilla come from the options result; Snowflake and meek-azure are Tor's public built-in bridges. If the site asks for a captcha, Veloce stops and you can solve it in the browser and paste the lines instead.",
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
    var name by remember(source.id, node.id) { mutableStateOf(configEditName(node, source)) }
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
