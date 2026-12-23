// WireGuard / OpenConnect / OpenVPN / IKEv2 profile form. The same
// form adds a profile (Add servers → VPN) and edits one (the pencil
// on its server row), prefilled with every setting. All four
// protocols run as endpoints in the bundled sing-box (Hiddify) core.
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
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

@Composable
private fun VpnPick(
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
            fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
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
private fun VpnText(
    label: String,
    value: String,
    enabled: Boolean,
    numeric: Boolean = false,
    secret: Boolean = false,
    multiline: Boolean = false,
    change: (String) -> Unit,
) {
    var show by remember { mutableStateOf(false) }
    OutlinedTextField(
        value,
        change,
        label = { Text(tr(LocalLang.current, label)) },
        enabled = enabled,
        singleLine = !multiline,
        minLines = if (multiline) 3 else 1,
        maxLines = if (multiline) 6 else 1,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        keyboardOptions =
            KeyboardOptions(
                capitalization = KeyboardCapitalization.None,
                autoCorrectEnabled = false,
                keyboardType =
                    when {
                        numeric -> KeyboardType.Number
                        secret -> KeyboardType.Password
                        else -> KeyboardType.Text
                    },
            ),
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
        textStyle =
            LocalTextStyle.current.copy(
                textDirection = androidx.compose.ui.text.style.TextDirection.Ltr,
                textAlign = androidx.compose.ui.text.style.TextAlign.Left,
            ),
    )
}

@Composable
fun VpnForm(value: VpnSettings, set: (VpnSettings) -> Unit, enabled: Boolean = true) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            tr(
                LocalLang.current,
                "WireGuard, OpenConnect, OpenVPN and IKEv2 run inside the sing-box (Hiddify) core. Credentials stay in the encrypted profile storage on this device.",
            ),
            color = Mist,
            fontSize = 13.sp,
            lineHeight = 19.sp,
        )
        VpnPick(
            "VPN protocol",
            value.protocol,
            listOf(
                "wireguard" to "WireGuard",
                "openconnect" to "OpenConnect",
                "openvpn-client" to "OpenVPN",
                "ikev2-client" to "IKEv2",
            ),
            enabled,
        ) {
            set(value.copy(protocol = it))
        }
        VpnText(
            when (value.protocol) {
                "openconnect" -> "Server (host or https:// URL)"
                else -> "Server"
            },
            value.server,
            enabled,
        ) {
            set(value.copy(server = it))
        }
        if (value.protocol != "openconnect")
            VpnText(
                when (value.protocol) {
                    "wireguard" -> "Port (default 51820)"
                    "openvpn-client" -> "Port (default 1194)"
                    else -> "Port (default 500)"
                },
                value.port,
                enabled,
                numeric = true,
            ) {
                set(value.copy(port = it.filter(Char::isDigit).take(5)))
            }
        when (value.protocol) {
            "wireguard" -> {
                VpnText("Private key", value.privateKey, enabled, secret = true) {
                    set(value.copy(privateKey = it))
                }
                VpnText(
                    "Interface addresses (comma-separated)",
                    value.addresses,
                    enabled,
                ) {
                    set(value.copy(addresses = it))
                }
                VpnText("Peer public key", value.peerPublicKey, enabled) {
                    set(value.copy(peerPublicKey = it))
                }
                VpnText("Pre-shared key (optional)", value.preSharedKey, enabled, secret = true) {
                    set(value.copy(preSharedKey = it))
                }
                VpnText(
                    "Allowed IPs (comma-separated)",
                    value.allowedIps,
                    enabled,
                ) {
                    set(value.copy(allowedIps = it))
                }
                VpnText("MTU (optional)", value.mtu, enabled, numeric = true) {
                    set(value.copy(mtu = it.filter(Char::isDigit).take(4)))
                }
                VpnText(
                    "Persistent keepalive seconds (optional)",
                    value.keepalive,
                    enabled,
                    numeric = true,
                ) {
                    set(value.copy(keepalive = it.filter(Char::isDigit).take(5)))
                }
                Text(
                    tr(
                        LocalLang.current,
                        "Tip: a .conf file imports directly from the File tab.",
                    ),
                    color = Mist,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                )
            }
            "openconnect" -> {
                VpnPick(
                    "OpenConnect flavor",
                    value.flavor,
                    listOf(
                        "anyconnect" to "AnyConnect",
                        "gp" to "GlobalProtect",
                        "fortinet" to "Fortinet",
                        "f5" to "F5",
                        "pulse" to "Pulse",
                        "nc" to "Network Connect",
                    ),
                    enabled,
                ) {
                    set(value.copy(flavor = it))
                }
                VpnText("Auth group (optional)", value.authGroup, enabled) {
                    set(value.copy(authGroup = it))
                }
            }
            "openvpn-client" -> {
                VpnPick(
                    "Transport",
                    value.network,
                    listOf("udp" to "UDP", "tcp" to "TCP"),
                    enabled,
                ) {
                    set(value.copy(network = it))
                }
                Text(
                    tr(
                        LocalLang.current,
                        "Tip: an .ovpn file imports directly from the File tab, certificates included.",
                    ),
                    color = Mist,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                )
            }
            "ikev2-client" -> {
                VpnText("Server identity (optional)", value.remoteId, enabled) {
                    set(value.copy(remoteId = it))
                }
                VpnText("Client identity (optional)", value.localId, enabled) {
                    set(value.copy(localId = it))
                }
                VpnText("Pre-shared key (optional)", value.preSharedKey, enabled, secret = true) {
                    set(value.copy(preSharedKey = it))
                }
            }
        }
        if (value.protocol != "wireguard") {
            VpnText("Username", value.username, enabled) { set(value.copy(username = it)) }
            VpnText("Password", value.password, enabled, secret = true) {
                set(value.copy(password = it))
            }
        }
        if (value.protocol == "openvpn-client") {
            VpnText(
                "Data ciphers (optional, colon-separated)",
                value.cipher,
                enabled,
            ) {
                set(value.copy(cipher = it))
            }
            VpnText(
                "Data cipher fallback (optional)",
                value.cipherFallback,
                enabled,
            ) {
                set(value.copy(cipherFallback = it))
            }
            VpnText("Auth digest (optional)", value.auth, enabled) {
                set(value.copy(auth = it))
            }
            VpnPick(
                "TLS key type",
                value.tlsKeyType,
                listOf(
                    "tls_crypt" to "tls-crypt",
                    "tls_auth" to "tls-auth",
                    "tls_crypt_v2" to "tls-crypt-v2",
                ),
                enabled,
            ) {
                set(value.copy(tlsKeyType = it))
            }
            VpnText("TLS key (optional, PEM)", value.tlsKey, enabled, multiline = true) {
                set(value.copy(tlsKey = it))
            }
        }
        if (value.protocol != "wireguard") {
        VpnText("CA certificate (optional, PEM)", value.ca, enabled, multiline = true) {
            set(value.copy(ca = it))
        }
        VpnText(
            "Client certificate (optional, PEM)",
            value.clientCert,
            enabled,
            multiline = true,
        ) {
            set(value.copy(clientCert = it))
        }
        VpnText(
            "Client private key (optional, PEM)",
            value.clientKey,
            enabled,
            secret = true,
            multiline = true,
        ) {
            set(value.copy(clientKey = it))
        }
        }
        if (value.protocol == "openconnect")
            Row(
                Modifier.fillMaxWidth().clickable(enabled = enabled) {
                    set(value.copy(insecure = !value.insecure))
                },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        tr(LocalLang.current, "Skip server certificate check"),
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
                        fontSize = 15.sp,
                    )
                    Text(
                        tr(
                            LocalLang.current,
                            "Only for servers with a self-signed certificate you trust.",
                        ),
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = Mist,
                    )
                }
                Switch(value.insecure, onCheckedChange = null, enabled = enabled)
            }
    }
}

// Edit dialog opened by the pencil on a WireGuard/OpenConnect/OpenVPN/IKEv2
// server row: every setting prefilled, id and selection preserved.
@Composable
fun VpnDialog(
    busy: Boolean,
    source: Source,
    node: Node,
    vm: VeloceModel,
    dismiss: () -> Unit,
) {
    var name by remember(source.id, node.id) { mutableStateOf(node.name) }
    var settings by remember(source.id, node.id) {
        mutableStateOf(VpnProfiles.settingsOf(node))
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
                    tr(LocalLang.current, "Edit VPN profile"),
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
                VpnForm(settings, { settings = it; error = "" }, enabled = !busy)
            }
            if (error.isNotEmpty())
                Text(trMessage(LocalLang.current, error), color = Coral)
            Button(
                modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp).height(52.dp),
                enabled = !busy,
                onClick = {
                    val problem = VpnProfiles.error(settings)
                    if (problem.isNotEmpty()) error = problem
                    else vm.saveVpn(name, settings, source, node, null, "")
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

// Connect-time prompt for an OpenVPN profile that has no saved
// username/password yet (the usual auth-user-pass .ovpn import).
// Saving keeps every other imported field; the credentials stay
// editable later from the pencil on the server row.
@Composable
fun OpenVpnCredentialsDialog(
    node: Node,
    enabled: Boolean,
    dismiss: () -> Unit,
    confirm: (String, String) -> Unit,
) {
    var username by remember(node.id) {
        mutableStateOf(VpnProfiles.usernameOf(node))
    }
    var password by remember(node.id) {
        mutableStateOf(VpnProfiles.passwordOf(node))
    }
    AlertDialog(
        onDismissRequest = dismiss,
        title = {
            Text(tr(LocalLang.current, "OpenVPN username and password"))
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    tr(
                        LocalLang.current,
                        "This OpenVPN profile needs a username and password to connect. They are saved in the encrypted profile storage on this device, and you can change them later with the pencil on its server row.",
                    ),
                    color = Mist,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                )
                VpnText("Username", username, enabled) { username = it }
                VpnText("Password", password, enabled, secret = true) {
                    password = it
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = enabled && username.isNotBlank() &&
                    password.isNotEmpty(),
                onClick = { confirm(username, password) },
            ) {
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
