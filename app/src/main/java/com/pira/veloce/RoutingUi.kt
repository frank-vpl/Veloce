/**
 * Custom routing rules editor and the LAN sharing card, shown on
 * the Routing screen.
 */
package com.pira.veloce

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter

/** Editor card for the custom routing rules. */
@Composable
fun CustomRulesCard(policy: Policy, onChange: (Policy) -> Unit) {
    var editing by remember { mutableStateOf<CustomRule?>(null) }
    var creating by remember { mutableStateOf(false) }
    CardBox {
        Label("Custom routing rules")
        Text(
            tr(
                LocalLang.current,
                "Your rules run top to bottom before region routing. The first matching rule wins: proxy, direct or block.",
            ),
            color = Mist,
            fontSize = 13.sp,
            lineHeight = 19.sp,
        )
        policy.customRules.forEachIndexed { index, rule ->
            if (index > 0) HorizontalDivider(color = Line)
            Row(
                Modifier.fillMaxWidth().padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Switch(
                    checked = rule.enabled,
                    onCheckedChange = { enabled ->
                        onChange(
                            policy.copy(
                                customRules =
                                    policy.customRules.map {
                                        if (it.id == rule.id) it.copy(enabled = enabled)
                                        else it
                                    }
                            )
                        )
                    },
                )
                TwoLines(
                    rule.name.ifBlank { "Rule" },
                    tr(LocalLang.current, rule.action.replaceFirstChar { it.uppercase() }) +
                        " · " + rule.summary,
                    Modifier.weight(1f).padding(horizontal = 8.dp),
                )
                IconButton(
                    onClick = {
                        if (index > 0) {
                            val list = policy.customRules.toMutableList()
                            list[index] = list[index - 1]
                            list[index - 1] = rule
                            onChange(policy.copy(customRules = list))
                        }
                    },
                    enabled = index > 0,
                ) {
                    Icon(
                        Icons.Outlined.ArrowUpward,
                        tr(LocalLang.current, "Move rule up"),
                        tint = Mist,
                    )
                }
                IconButton(
                    onClick = {
                        if (index < policy.customRules.lastIndex) {
                            val list = policy.customRules.toMutableList()
                            list[index] = list[index + 1]
                            list[index + 1] = rule
                            onChange(policy.copy(customRules = list))
                        }
                    },
                    enabled = index < policy.customRules.lastIndex,
                ) {
                    Icon(
                        Icons.Outlined.ArrowDownward,
                        tr(LocalLang.current, "Move rule down"),
                        tint = Mist,
                    )
                }
                IconButton(onClick = { editing = rule }) {
                    Icon(
                        Icons.Outlined.Edit,
                        tr(LocalLang.current, "Edit rule"),
                        tint = tint,
                    )
                }
                IconButton(
                    onClick = {
                        onChange(
                            policy.copy(
                                customRules =
                                    policy.customRules.filter { it.id != rule.id }
                            )
                        )
                    }
                ) {
                    Icon(
                        Icons.Outlined.Delete,
                        tr(LocalLang.current, "Delete rule"),
                        tint = Coral,
                    )
                }
            }
        }
        TextButton(onClick = { creating = true }) {
            Icon(Icons.Outlined.Add, null, tint = tint)
            Text(tr(LocalLang.current, "Add rule"), color = tint)
        }
    }
    if (creating)
        RuleDialog(
            CustomRule(),
            dismiss = { creating = false },
        ) { rule ->
            creating = false
            onChange(policy.copy(customRules = policy.customRules + rule))
        }
    editing?.let { rule ->
        RuleDialog(rule, dismiss = { editing = null }) { updated ->
            editing = null
            onChange(
                policy.copy(
                    customRules =
                        policy.customRules.map {
                            if (it.id == updated.id) updated else it
                        }
                )
            )
        }
    }
}

@Composable
private fun RuleDialog(
    initial: CustomRule,
    dismiss: () -> Unit,
    save: (CustomRule) -> Unit,
) {
    var rule by remember(initial.id) { mutableStateOf(initial) }
    var error by remember { mutableStateOf("") }
    val actions = listOf("proxy", "direct", "block")
    val networks = listOf("", "tcp", "udp")
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(tr(LocalLang.current, "Routing rule")) },
        text = {
            Column(
                Modifier.heightIn(max = 560.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Input(rule.name, { rule = rule.copy(name = it.take(80)) }, "Rule name")
                Choices(
                    listOf("Proxy", "Direct", "Block"),
                    actions.indexOf(rule.action).coerceAtLeast(0),
                ) { rule = rule.copy(action = actions[it]) }
                Text(
                    tr(
                        LocalLang.current,
                        "Conditions are comma-separated. A rule matches when any filled condition matches.",
                    ),
                    color = Mist,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                )
                Input(
                    rule.domainSuffixes,
                    { rule = rule.copy(domainSuffixes = it.take(1000)) },
                    "Domain suffixes · example.com, site.org",
                )
                Input(
                    rule.domainKeywords,
                    { rule = rule.copy(domainKeywords = it.take(1000)) },
                    "Domain keywords",
                )
                Input(
                    rule.ipCidrs,
                    { rule = rule.copy(ipCidrs = it.take(1000)) },
                    "IP / CIDR · 1.2.3.0/24",
                )
                Input(
                    rule.ports,
                    { rule = rule.copy(ports = it.take(300)) },
                    "Ports · 443, 8000:9000",
                )
                Input(
                    rule.packageNames,
                    { rule = rule.copy(packageNames = it.take(1000)) },
                    "Android package names",
                )
                Input(
                    rule.processNames,
                    { rule = rule.copy(processNames = it.take(1000)) },
                    "Process names (where supported)",
                )
                Choices(
                    listOf("Any network", "TCP", "UDP"),
                    networks.indexOf(rule.network).coerceAtLeast(0),
                ) { rule = rule.copy(network = networks[it]) }
                if (error.isNotEmpty())
                    Text(tr(LocalLang.current, error), color = Coral, fontSize = 13.sp)
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val problem = RoutingRules.error(rule)
                    if (problem.isNotEmpty()) error = problem else save(rule)
                }
            ) { Text(tr(LocalLang.current, "Save")) }
        },
        dismissButton = {
            TextButton(onClick = dismiss) { Text(tr(LocalLang.current, "Cancel")) }
        },
    )
}

/** LAN/Wi-Fi sharing settings card. */
@Composable
fun LanShareCard(policy: Policy, onChange: (Policy) -> Unit) {
    val ctx = LocalContext.current
    var reveal by remember { mutableStateOf(false) }
    CardBox {
        Label("LAN sharing")
        Toggle(
            "Share proxy on LAN",
            "Share the proxy with other devices on your Wi-Fi or Ethernet network",
            policy.shareLan,
        ) { onChange(policy.copy(shareLan = it)) }
        if (policy.shareLan) {
            var addr by remember { mutableStateOf<String?>(null) }
            LaunchedEffect(policy.shareLan) {
                while (true) {
                    addr = runCatching { lanAddress(ctx) }.getOrNull()
                    kotlinx.coroutines.delay(2000)
                }
            }
            val protocols = listOf("mixed", "socks", "http")
            Choices(
                listOf("Mixed", "SOCKS", "HTTP"),
                protocols.indexOf(policy.lanProtocol).coerceAtLeast(0),
            ) { onChange(policy.copy(lanProtocol = protocols[it])) }
            Text(
                tr(
                    LocalLang.current,
                    when (policy.lanProtocol) {
                        "socks" -> "SOCKS5 only."
                        "http" -> "HTTP proxy only."
                        else -> "SOCKS5 and HTTP on the same port."
                    },
                ),
                color = Mist,
                fontSize = 12.sp,
            )
            val binds = listOf("all", "lan")
            Choices(
                listOf("All interfaces", "LAN address only"),
                binds.indexOf(policy.lanBind).coerceAtLeast(0),
            ) { onChange(policy.copy(lanBind = binds[it])) }
            Numeric(policy.lanPort, "LAN port · 1024–65535") {
                onChange(policy.copy(lanPort = it))
            }
            Toggle(
                "Require authentication",
                "Other devices must sign in with a username and password",
                policy.lanAuth,
            ) { onChange(policy.copy(lanAuth = it)) }
            if (policy.lanAuth) {
                Input(policy.lanUsername, {
                    onChange(policy.copy(lanUsername = it.take(64)))
                }, "Username")
                OutlinedTextField(
                    policy.lanPassword,
                    { onChange(policy.copy(lanPassword = it.take(128))) },
                    singleLine = true,
                    label = { Text(tr(LocalLang.current, "Password · 4–128 characters")) },
                    modifier = Modifier.fillMaxWidth(),
                    visualTransformation =
                        if (reveal) VisualTransformation.None
                        else PasswordVisualTransformation(),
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
            }
            val copiedText = tr(LocalLang.current, "Copied")
            Text(
                tr(LocalLang.current, "Use this address on other devices"),
                color = Mist,
                fontSize = 12.sp,
            )
            val endpoint = addr?.let { "$it:${policy.lanPort}" }
            val scheme = if (policy.lanProtocol == "http") "http" else "socks5"
            val link = addr?.let { LanShare.link(policy, it, scheme) }
            TwoLines(
                endpoint ?: "Connect to private Wi-Fi",
                when {
                    endpoint == null -> ""
                    policy.lanProtocol == "socks" -> "SOCKS5"
                    policy.lanProtocol == "http" -> "HTTP"
                    else -> "HTTP · SOCKS5"
                } +
                    if (policy.lanAuth) " · " + policy.lanUsername else "",
                Modifier.clickable(enabled = link != null) {
                    val cm =
                        ctx.getSystemService(android.content.ClipboardManager::class.java)
                    cm?.setPrimaryClip(
                        android.content.ClipData.newPlainText("Veloce LAN", link)
                    )
                    android.widget.Toast.makeText(
                            ctx,
                            copiedText,
                            android.widget.Toast.LENGTH_SHORT,
                        )
                        .show()
                },
            )
            if (link != null) {
                Text(
                    tr(LocalLang.current, "Tap to copy") + " · " + link,
                    color = Mist,
                    fontSize = 12.sp,
                )
                val qr =
                    remember(link) {
                        runCatching {
                                val matrix = QRCodeWriter().encode(link, BarcodeFormat.QR_CODE, 512, 512)
                                Bitmap.createBitmap(512, 512, Bitmap.Config.RGB_565).apply {
                                    for (x in 0 until 512)
                                        for (y in 0 until 512)
                                            setPixel(
                                                x,
                                                y,
                                                if (matrix[x, y]) android.graphics.Color.BLACK
                                                else android.graphics.Color.WHITE,
                                            )
                                }
                            }
                            .getOrNull()
                    }
                if (qr != null) {
                    Spacer(Modifier.height(4.dp))
                    Image(
                        qr.asImageBitmap(),
                        tr(LocalLang.current, "LAN sharing QR code"),
                        Modifier.size(180.dp).align(Alignment.CenterHorizontally),
                    )
                    Text(
                        tr(
                            LocalLang.current,
                            "Scan to configure another device. The QR code contains the password when authentication is on.",
                        ),
                        color = Mist,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                    )
                }
            }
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
}
