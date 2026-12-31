/**
 * Server list screen with groups and delay results.
 * Adding servers (subscription, file/text, QR, manual and the
 * profile forms) starts from here.
 */
package com.pira.veloce

import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.text.format.DateUtils
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext



/** Labeled source-card action: full-height touch target, icon over label. */
@Composable
private fun SourceActionButton(
    label: String,
    icon: ImageVector,
    tint: androidx.compose.ui.graphics.Color,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = 52.dp),
        contentPadding = PaddingValues(horizontal = 2.dp, vertical = 6.dp),
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, label, tint = tint, modifier = Modifier.size(22.dp))
            Text(
                label, color = tint, fontSize = 11.sp, maxLines = 1,
                softWrap = false, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Which local subscription a new local config goes into: an existing
 * one, or a new one the user names here. Remote subscriptions never
 * show this; they are their own source.
 */
@Composable
fun LocalSubscriptionPicker(
    profile: Profile,
    selectedId: String?,
    newName: String,
    enabled: Boolean = true,
    onSelect: (String?) -> Unit,
    onNewName: (String) -> Unit,
) {
    val locals = profile.localSubscriptions
    var open by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            tr(LocalLang.current, "Local subscription"),
            fontSize = 15.sp,
            fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
        )
        Text(
            tr(
                LocalLang.current,
                "Local configs live in a named group with no URL. Pick one, or create a new local subscription.",
            ),
            color = Mist,
            fontSize = 13.sp,
            lineHeight = 19.sp,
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
                        locals.find { it.id == selectedId }?.name
                            ?: tr(LocalLang.current, "New local subscription"),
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
                locals.forEach { local ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                local.name + " · " + local.nodes.size,
                                color = if (local.id == selectedId) tint else Ice,
                            )
                        },
                        onClick = {
                            open = false
                            onSelect(local.id)
                        },
                    )
                }
                DropdownMenuItem(
                    text = {
                        Text(
                            tr(LocalLang.current, "New local subscription"),
                            color = if (selectedId == null) tint else Ice,
                        )
                    },
                    onClick = {
                        open = false
                        onSelect(null)
                    },
                )
            }
        }
        if (selectedId == null)
            Input(newName, { onNewName(it.take(60)) }, "New local subscription name")
    }
}

@Composable
private fun AddTypePick(mode: Int?, enabled: Boolean, select: (Int) -> Unit) {
    val options = listOf("URL", "Text", "File", "Aether", "VPN", "Psiphon", "Tor")
    var open by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            tr(LocalLang.current, "Type"),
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
                        tr(
                            LocalLang.current,
                            mode?.let { options[it] } ?: "Select type",
                        ),
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        fontSize = 14.sp,
                        color = if (mode == null) Mist else Ice,
                    )
                    Icon(Icons.Outlined.ArrowDropDown, null)
                }
            }
            DropdownMenu(
                expanded = open,
                onDismissRequest = { open = false },
                modifier = Modifier.heightIn(max = 380.dp),
            ) {
                options.forEachIndexed { index, label ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                tr(LocalLang.current, label),
                                color = if (index == mode) tint else Ice,
                            )
                        },
                        onClick = {
                            open = false
                            select(index)
                        },
                    )
                }
            }
        }
    }
}

/** Paste/file/QR import dialog for adding servers. */
@Composable
fun ImportDialog(
    busy: Boolean,
    vm: VeloceModel,
    link: Incoming?,
    profile: Profile,
    presetLocalId: String? = null,
    /*
     * Preset add type (0 = URL, from Sources -> New subscription ->
     * External link); null keeps the empty select box.
     */
    presetMode: Int? = null,
    onManual: (String?) -> Unit,
    dismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(link?.name.orEmpty()) }
    /**
     * No type is preselected: the user first picks one from the
     * select box, and only then does the rest of the form appear.
     * The one exception is a preset from the caller (External link
     * presets the URL type); the select box can still change it.
     */
    var mode by remember { mutableStateOf(presetMode) }
    var value by remember { mutableStateOf(link?.url.orEmpty()) }
    var consent by remember(value) { mutableStateOf(false) }
    val remote =
        remember(value, mode) {
            if (mode == 0) runCatching { Subscriptions.checked(value) }.getOrNull() else null
        }
    var uri by remember { mutableStateOf<Uri?>(null) }
    var uriName by remember { mutableStateOf("") }
    var aether by remember { mutableStateOf(AetherSettings()) }
    var aetherError by remember { mutableStateOf("") }
    var vpn by remember { mutableStateOf(VpnSettings()) }
    var vpnChain by remember { mutableStateOf(ChainSettings()) }
    var vpnError by remember { mutableStateOf("") }
    var psiphon by remember { mutableStateOf(PsiphonSettings()) }
    var psiphonError by remember { mutableStateOf("") }
    var tor by remember { mutableStateOf(TorSettings()) }
    var torError by remember { mutableStateOf("") }
    /**
     * Local imports ask which local subscription they belong to; the
     * preset (adding from inside a local subscription) wins, then the
     * first existing one, otherwise a new one is named in the picker.
     */
    var localId by remember {
        mutableStateOf(presetLocalId ?: profile.localSubscriptions.firstOrNull()?.id)
    }
    var newLocalName by remember { mutableStateOf("") }
    val localReady = localId != null || newLocalName.isNotBlank()
    val ctx = LocalContext.current
    val chooser =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { picked ->
            if (picked != null) {
                uri = picked
                // Show exactly which file was picked, not just that one was.
                uriName =
                    runCatching {
                        ctx.contentResolver
                            .query(
                                picked,
                                arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
                                null,
                                null,
                                null,
                            )
                            ?.use { cursor ->
                                if (cursor.moveToFirst()) cursor.getString(0) else null
                            }
                    }.getOrNull()?.takeIf { it.isNotBlank() }
                        ?: picked.lastPathSegment.orEmpty()
                Toast.makeText(
                        ctx,
                        tr(vm.ui.value.profile.policy.language, "File selected") +
                            if (uriName.isBlank()) "" else ": " + uriName,
                        Toast.LENGTH_SHORT,
                    )
                    .show()
            }
        }
    var scanning by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    // Clipboard and QR share this: fill the form for review, never auto-import.
    fun applyText(raw: String) {
        val text = raw.trim()
        if (text.isBlank()) return
        val deep = Subscriptions.read(text)
        if (deep != null) {
            name = deep.name
            value = deep.url
            mode = 0
        } else {
            value = text
            mode =
                if (
                    (text.startsWith("http://", true) ||
                        text.startsWith("https://", true)) &&
                        !text.contains('\n')
                )
                    0
                else 1
        }
    }
    val qrImage =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { picked ->
            if (picked != null) {
                scope.launch {
                    val text =
                        withContext(Dispatchers.Default) { decodeQrImage(ctx, picked) }
                    if (text.isNullOrBlank())
                        vm.message("No QR code found in this image.")
                    else applyText(text)
                }
            }
        }
    Dialog(
        onDismissRequest = { if (!busy) dismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            Modifier.widthIn(max = 510.dp)
                .fillMaxWidth()
                .padding(16.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(Panel)
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tr(LocalLang.current, "Add servers"), fontSize = 24.sp, modifier = Modifier.weight(1f))
                IconButton(onClick = dismiss, enabled = !busy) {
                    Icon(Icons.Outlined.Close, tr(LocalLang.current, "Close"))
                }
            }
            AddTypePick(mode, enabled = !busy) {
                if (mode != null && mode != it) value = ""
                mode = it
            }
            if (mode != null) {
            if (link != null)
                Text(
                    tr(
                        LocalLang.current,
                        "Review the link before importing. Nothing is downloaded until you confirm.",
                    ),
                    color = tint,
                )
            if (link == null && mode != 3 && mode != 4 && mode != 5 && mode != 6) {
                OutlinedButton(
                    onClick = { onManual(localId) },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !busy,
                ) {
                    Icon(Icons.Outlined.Edit, null)
                    Spacer(Modifier.width(8.dp))
                    Text(tr(LocalLang.current, "Add manually"))
                }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = { scanning = true },
                        modifier = Modifier.weight(1f),
                        enabled = !busy,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    ) {
                        Icon(Icons.Outlined.QrCodeScanner, null)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            tr(LocalLang.current, "Scan QR code"),
                            fontSize = 13.sp,
                            maxLines = 1,
                        )
                    }
                    OutlinedButton(
                        onClick = { qrImage.launch(arrayOf("image/*")) },
                        modifier = Modifier.weight(1f),
                        enabled = !busy,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    ) {
                        Icon(Icons.Outlined.PhotoLibrary, null)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            tr(LocalLang.current, "QR from image"),
                            fontSize = 13.sp,
                            maxLines = 1,
                        )
                    }
                }
            }
            Input(name, { name = it.take(60) }, "Name (optional)")
            if (mode != 0)
                LocalSubscriptionPicker(
                    profile,
                    localId,
                    newLocalName,
                    enabled = !busy,
                    onSelect = { localId = it },
                    onNewName = { newLocalName = it },
                )
            if (mode == 3) {
                AetherForm(
                    aether, { aether = it; aetherError = "" },
                    enabled = !busy, profile = profile,
                )
                if (aetherError.isNotEmpty())
                    Text(trMessage(LocalLang.current, aetherError), color = Coral)
            }
            if (mode == 4) {
                VpnForm(
                    vpn, { vpn = it; vpnError = "" }, enabled = !busy,
                    profile = profile, chain = vpnChain,
                    setChain = { vpnChain = it; vpnError = "" },
                )
                if (vpnError.isNotEmpty())
                    Text(trMessage(LocalLang.current, vpnError), color = Coral)
            }
            if (mode == 5) {
                PsiphonForm(
                    psiphon, profile,
                    { psiphon = it; psiphonError = "" },
                    enabled = !busy,
                )
                if (psiphonError.isNotEmpty())
                    Text(trMessage(LocalLang.current, psiphonError), color = Coral)
            }
            if (mode == 6) {
                TorForm(
                    tor, profile,
                    { tor = it; torError = "" },
                    enabled = !busy,
                )
                if (torError.isNotEmpty())
                    Text(trMessage(LocalLang.current, torError), color = Coral)
            }
            if (mode == 1)
                VpnProfiles.detectedLabel(value)?.let { label ->
                    Text(
                        tr(LocalLang.current, label),
                        color = tint,
                        fontSize = 13.sp,
                    )
                }
            if (mode == 3 || mode == 4 || mode == 5 || mode == 6) {
                // The form above is the whole tab.
            } else if (mode == 2) {
                OutlinedButton(
                    onClick = { chooser.launch(arrayOf("*/*")) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Outlined.FolderOpen, null)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        tr(
                            LocalLang.current,
                            if (uri == null) "Choose file" else "File selected · Change",
                        )
                    )
                }
                if (uri != null && uriName.isNotBlank())
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Outlined.CheckCircle,
                            null,
                            tint = tint,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(7.dp))
                        Text(
                            uriName,
                            fontSize = 13.sp,
                            color = tint,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
            } else {
                OutlinedTextField(
                    value,
                    { value = it },
                    label = {
                        Text(
                            tr(
                                LocalLang.current,
                                if (mode == 0) "HTTP or HTTPS · hostname or IP"
                                else "Paste configuration",
                            )
                        )
                    },
                    singleLine = mode == 0,
                    /*
                     * The paste box follows its content: it grows
                     * as lines are pasted and shrinks back to one
                     * line when the text is deleted. A fixed
                     * minLines = 4 kept the empty box four lines
                     * tall forever after a multiline paste.
                     */
                    minLines =
                        if (mode == 1)
                            (value.count { it == '\n' } + 1).coerceIn(1, 4)
                        else 1,
                    maxLines = if (mode == 1) 7 else 1,
                    keyboardOptions =
                        KeyboardOptions(
                            capitalization = KeyboardCapitalization.None,
                            autoCorrectEnabled = false,
                            keyboardType = if (mode == 0) KeyboardType.Uri else KeyboardType.Text,
                        ),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    textStyle =
                        LocalTextStyle.current.copy(
                            textDirection = androidx.compose.ui.text.style.TextDirection.Ltr,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Left,
                        ),
                )
                TextButton(
                    onClick = {
                        val clip = ctx.getSystemService(ClipboardManager::class.java)?.primaryClip
                        val text =
                            if (clip != null && clip.itemCount > 0)
                                clip.getItemAt(0).text?.toString()?.trim().orEmpty()
                            else ""
                        if (text.isBlank()) vm.message("No text on clipboard.")
                        else if (text.length > 4194304) vm.message("Clipboard text exceeds 4 MiB.")
                        else applyText(text)
                    }
                ) {
                    Icon(Icons.Outlined.ContentPaste, null)
                    Spacer(Modifier.width(7.dp))
                    Text(tr(LocalLang.current, "Paste from clipboard"))
                }
            }
            if (mode == 0 && remote != null) {
                Text(tr(LocalLang.current, "Provider  ·  ") + remote.host + "  ·  " + remote.port, color = tint)
                if (!remote.isHttps) {
                    Text(
                        tr(
                            LocalLang.current,
                            "HTTP exposes your subscription token and lets others change this list in transit. Refreshes will also use HTTP.",
                        ),
                        color = Coral,
                        fontSize = 13.sp,
                    )
                    Row(
                        Modifier.clickable { consent = !consent },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(consent, { consent = it })
                        Text(tr(LocalLang.current, "Allow HTTP for this subscription"))
                    }
                }
            }
            if (mode != 3 && mode != 4 && mode != 5 && mode != 6)
            Text(
                tr(
                    LocalLang.current,
                    "Share links, Base64, JSON, SIP008, Clash YAML, WireGuard .conf, OpenVPN .ovpn and OpenConnect/IKEv2 profile files are detected automatically by content. Use Add manually for a full native configuration.",
                ),
                fontSize = 13.sp,
                lineHeight = 19.sp,
                color = Mist,
            )
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            Button(
                enabled =
                    !busy &&
                        when (mode) {
                            0 -> remote != null && (remote.isHttps || consent)
                            2 -> uri != null && localReady
                            3 -> Aether.unavailableReason(ctx).isEmpty() && localReady
                            4 -> localReady
                            5 -> localReady
                            6 -> localReady
                            else -> value.isNotBlank() && localReady
                        },
                onClick = {
                    when (mode) {
                        3 -> {
                            val problem = Aether.error(aether)
                            if (problem.isNotEmpty()) aetherError = problem
                            else vm.saveAether(name, aether, null, null, localId, newLocalName)
                        }
                        4 -> {
                            val problem = VpnProfiles.error(vpn)
                            if (problem.isNotEmpty()) vpnError = problem
                            else vm.saveVpn(name, vpn, null, null, localId, newLocalName, vpnChain)
                        }
                        5 -> {
                            val problem = Psiphon.error(psiphon)
                            if (problem.isNotEmpty()) psiphonError = problem
                            else vm.savePsiphon(name, psiphon, null, null, localId, newLocalName)
                        }
                        6 -> {
                            val problem = Tor.error(tor)
                            if (problem.isNotEmpty()) torError = problem
                            else vm.saveTor(name, tor, null, null, localId, newLocalName)
                        }
                        else ->
                            vm.add(
                                name,
                                value,
                                if (mode == 2) uri else null,
                                mode == 0,
                                consent,
                                localId,
                                newLocalName,
                            )
                    }
                },
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) {
                Text(
                    tr(LocalLang.current, if (busy) "Importing…" else "Import servers")
                )
            }
            }
        }
    }
    if (scanning)
        QrScannerDialog(
            onResult = {
                scanning = false
                applyText(it)
            },
            onDismiss = { scanning = false },
            onError = {
                scanning = false
                vm.message("Camera is not available on this device.")
            },
        )
}

/** The server list screen (see the file header). */
@Composable
fun Servers(
    ui: ScreenState,
    vm: VeloceModel,
    onImport: (String?) -> Unit,
    /*
     * Sources -> New subscription -> External link: the Add servers
     * modal with the URL type already selected.
     */
    onImportUrl: () -> Unit = {},
    onChosen: () -> Unit,
    onEdit: (Source?) -> Unit,
    onEditNode: (Source, Node) -> Unit = { _, _ -> },
) {
    val p = ui.profile
    /*
     * Opening Servers lands on the subscription of the currently
     * selected config (its local/manual group when it has one,
     * else All). Plain remember, not rememberSaveable: this is
     * only the initial filter for this visit, so switching chips
     * (or to Sources) is never fought by a recomposition, and the
     * next visit starts from the then-selected config again.
     */
    var source by remember { mutableStateOf(p.initialServerSourceId) }
    var manage by remember { mutableStateOf(false) }
    var fastFirst by rememberSaveable { mutableStateOf(false) }
    var copying by remember { mutableStateOf<Source?>(null) }
    var creatingLocal by remember { mutableStateOf(false) }
    var choosingSubscription by remember { mutableStateOf(false) }
    val context = LocalContext.current
    var deleting by remember { mutableStateOf<Source?>(null) }
    var editing by remember { mutableStateOf<Source?>(null) }
    // A filter whose source was deleted (in Sources) falls back to All.
    val activeSource = if (p.sources.any { it.id == source }) source else ""
    val filtered =
        remember(p, activeSource) {
            p.sources.find { it.id == activeSource }?.nodes ?: p.nodes
        }
    /*
     * Warm the delay-test core for the group on screen as
     * soon as Servers opens (and on every group change), so
     * tapping Real Delay fires its asks at a core that is
     * already running instead of cold-starting one and
     * waiting seconds for the first result. No-op while
     * connected or already warm; see Core.prewarmTestCore.
     */
    val appContext = LocalContext.current.applicationContext
    LaunchedEffect(filtered, p.policy, manage, ui.testing) {
        if (!manage && !ui.testing)
            withContext(Dispatchers.IO) {
                Core.prewarmTestCore(appContext, filtered, p.policy)
            }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        Title("Servers", p.nodes.size.toString() + " servers in " + p.sources.size + " sources") {
            RoundIcon(Icons.Outlined.Add, "Add servers") { onImport(null) }
        }
        Choices(listOf("Servers", "Sources"), if (manage) 1 else 0) { manage = it == 1 }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { onEdit(null) }) { Text(tr(LocalLang.current, "Add manually")) }
            Spacer(Modifier.weight(1f))
            /*
             * VPN endpoint profiles have no
             * delay test, so a list of only those shows no Real
             * Delay or sort control.
             */
            if (!manage && filtered.any { !VpnProfiles.hasNoDelayTest(it) }) {
                IconButton(onClick = { fastFirst = !fastFirst }) {
                    Icon(
                        Icons.Outlined.Sort,
                        tr(LocalLang.current, "Sort by Real Delay"),
                        tint = if (fastFirst) tint else Mist,
                    )
                }
                TextButton(
                    onClick = {
                        if (ui.testing) vm.stopTesting() else vm.measure(filtered.toList())
                    }
                ) {
                    Text(
                        tr(LocalLang.current, if (ui.testing) "Stop" else "Real Delay")
                    )
                }
            }
        }
        if (p.sources.isEmpty()) {
            CardBox {
                Icon(
                    Icons.Outlined.CloudDownload,
                    null,
                    tint = tint,
                    modifier = Modifier.size(34.dp),
                )
                Text(tr(LocalLang.current, "Bring your own server"), fontSize = 20.sp)
                Text(tr(LocalLang.current, "Add a subscription or a configuration file from your provider."), color = Mist)
                Button(onClick = { choosingSubscription = true }) {
                    Text(tr(LocalLang.current, "New subscription"))
                }
            }
        } else if (manage) {
            val remote = p.sources.filter { it.url.isNotEmpty() }
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 20.dp),
            ) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (remote.isNotEmpty())
                            TextButton(
                                onClick = { vm.refresh(remote) },
                                enabled = !ui.busy,
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                            ) {
                                Text(
                                    tr(LocalLang.current, "Refresh all subscriptions"),
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                            }
                        TextButton(
                            onClick = { choosingSubscription = true },
                            enabled = !ui.busy,
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        ) {
                            Icon(Icons.Outlined.Add, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                tr(LocalLang.current, "New subscription"),
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                items(p.sources, key = { it.id }) { s ->
                    CardBox {
                        val age =
                            DateUtils.getRelativeTimeSpanString(
                                s.updated,
                                System.currentTimeMillis(),
                                DateUtils.MINUTE_IN_MILLIS,
                            )
                        TwoLines(
                            s.name,
                            tr(
                                LocalLang.current,
                                when {
                                    s.local -> "Local subscription"
                                    s.manual -> "Manual"
                                    s.url.isEmpty() -> "Local"
                                    s.url.startsWith("http:") -> "HTTP"
                                    else -> "HTTPS"
                                },
                            ) +
                                " · " +
                                s.nodes.size +
                                tr(LocalLang.current, " servers · ") +
                                age,
                        )
                        s.info?.takeUnless { it.isEmpty }?.let { info ->
                            if (info.hasUsage) {
                                LinearProgressIndicator(
                                    progress = { info.fraction },
                                    modifier = Modifier.fillMaxWidth(),
                                    drawStopIndicator = {},
                                )
                                Row(Modifier.fillMaxWidth()) {
                                    Text(
                                        SubscriptionInfo.formatBytes(info.used) + " " +
                                            tr(LocalLang.current, "of") + " " +
                                            SubscriptionInfo.formatBytes(info.total) + " " +
                                            tr(LocalLang.current, "used"),
                                        color = Mist, fontSize = 13.sp,
                                        modifier = Modifier.weight(1f),
                                    )
                                    info.daysLeft()?.let { days ->
                                        Text(
                                            days.toString() + " " +
                                                tr(LocalLang.current, "days left"),
                                            color = Mist, fontSize = 13.sp,
                                        )
                                    }
                                }
                            } else info.daysLeft()?.let { days ->
                                Text(
                                    days.toString() + " " + tr(LocalLang.current, "days left"),
                                    color = Mist, fontSize = 13.sp,
                                )
                            }
                            if (info.announce.isNotBlank())
                                Text(info.announce, color = Mist, fontSize = 13.sp)
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                fun open(url: String) {
                                    val target = if (url.startsWith("t.me/")) "https://$url" else url
                                    runCatching {
                                        context.startActivity(
                                            Intent(Intent.ACTION_VIEW, Uri.parse(target))
                                        )
                                    }
                                }
                                if (info.supportUrl.isUsableLink())
                                    OutlinedButton(
                                        onClick = { open(info.supportUrl) },
                                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
                                    ) {
                                        Text(
                                            tr(LocalLang.current, "Support"),
                                            fontSize = 12.sp, maxLines = 1, softWrap = false,
                                        )
                                    }
                                if (info.webPageUrl.isUsableLink())
                                    OutlinedButton(
                                        onClick = { open(info.webPageUrl) },
                                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
                                    ) {
                                        Text(
                                            tr(LocalLang.current, "Website"),
                                            fontSize = 12.sp, maxLines = 1, softWrap = false,
                                        )
                                    }
                                if (s.url.isUsableLink())
                                    OutlinedButton(
                                        onClick = { open(s.url) },
                                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
                                    ) {
                                        Text(
                                            tr(LocalLang.current, "Subscriptions"),
                                            fontSize = 12.sp, maxLines = 1, softWrap = false,
                                        )
                                    }
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(
                                onClick = {
                                    source = s.id
                                    manage = false
                                },
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Text(tr(LocalLang.current, "View servers"))
                            }
                            Spacer(Modifier.weight(1f))
                            IconButton(
                                onClick = { vm.moveSource(s, -1) },
                                enabled = !ui.busy && p.sources.firstOrNull()?.id != s.id,
                                modifier = Modifier.size(48.dp),
                            ) {
                                Icon(
                                    Icons.Outlined.KeyboardArrowUp,
                                    tr(LocalLang.current, "Move group up"),
                                    tint = tint, modifier = Modifier.size(26.dp),
                                )
                            }
                            IconButton(
                                onClick = { vm.moveSource(s, 1) },
                                enabled = !ui.busy && p.sources.lastOrNull()?.id != s.id,
                                modifier = Modifier.size(48.dp),
                            ) {
                                Icon(
                                    Icons.Outlined.KeyboardArrowDown,
                                    tr(LocalLang.current, "Move group down"),
                                    tint = tint, modifier = Modifier.size(26.dp),
                                )
                            }
                        }
                        // Second row: every action gets an equal share of the
                        // card width with a label, so Refresh and Delete stay
                        // visible and tappable (>=48dp) on narrow phones and
                        // simply stretch on tablets. Previously one row of
                        // icon buttons overflowed and pushed Delete off-card.
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (s.local)
                                SourceActionButton(
                                    tr(LocalLang.current, "Add configs"),
                                    Icons.Outlined.Add, tint, !ui.busy,
                                    Modifier.weight(1f),
                                ) { onImport(s.id) }
                            SourceActionButton(
                                tr(LocalLang.current, "Edit"),
                                Icons.Outlined.Edit, tint, !ui.busy,
                                Modifier.weight(1f),
                            ) { if (s.manual) onEdit(s) else editing = s }
                            if (s.url.isNotEmpty())
                                SourceActionButton(
                                    tr(LocalLang.current, "Copy"),
                                    Icons.Outlined.Link, tint, true,
                                    Modifier.weight(1f),
                                ) { copying = s }
                            if (s.url.isNotEmpty())
                                SourceActionButton(
                                    tr(LocalLang.current, "Refresh"),
                                    Icons.Outlined.Refresh, tint, !ui.busy,
                                    Modifier.weight(1f),
                                ) { vm.refresh(listOf(s)) }
                            SourceActionButton(
                                tr(LocalLang.current, "Delete"),
                                Icons.Outlined.DeleteOutline, Coral, !ui.busy,
                                Modifier.weight(1f),
                            ) { deleting = s }
                        }
                    }
                }
            }
        } else {
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = activeSource == "",
                    onClick = { source = "" },
                    label = { Text(tr(LocalLang.current, "All")) },
                )
                p.sources.forEach { s ->
                    FilterChip(
                        selected = activeSource == s.id,
                        onClick = { source = s.id },
                        label = { Text(s.name) },
                    )
                }
            }
            val selectedLocal = p.sources.find { it.id == activeSource && it.local }
            if (selectedLocal != null)
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        selectedLocal.name,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    TextButton(onClick = { onImport(selectedLocal.id) }, enabled = !ui.busy) {
                        Icon(Icons.Outlined.Add, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(tr(LocalLang.current, "Add configs"))
                    }
                }
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                if (filtered.isEmpty())
                    item {
                        Text(
                            tr(
                                LocalLang.current,
                                if (selectedLocal != null)
                                    "This local subscription is empty. Add configs one by one or as a list."
                                else "No matches. Try a different filter.",
                            ),
                            color = Mist,
                        )
                    }
                items(
                    if (fastFirst) filtered.sortedBy { ui.ping[it.id]?.median ?: Int.MAX_VALUE }
                    else filtered,
                    key = { it.id },
                ) { n ->
                    val chosen = p.selected == n.id
                    // VPN endpoints and Tor have no ping/Test in any mode.
                    val ms = if (VpnProfiles.hasNoDelayTest(n)) null else ui.ping[n.id]
                    Row(
                        Modifier.fillMaxWidth()
                            .shadow(
                                if (chosen) 10.dp else 4.dp,
                                RoundedCornerShape(21.dp),
                                clip = false,
                            )
                            .clip(RoundedCornerShape(21.dp))
                            .background(
                                if (chosen)
                                    /*
                                     * Opaque soft accent gradient. The old
                                     * translucent wash let this row's shadow
                                     * and the page glow show through its
                                     * middle, so in the light theme the
                                     * selected config looked like glass.
                                     */
                                    Brush.horizontalGradient(
                                        listOf(
                                            panelBlend(tint, .15f),
                                            panelBlend(Violet, .11f),
                                        )
                                    )
                                else
                                    Brush.horizontalGradient(listOf(Panel, Panel))
                            )
                            .border(
                                1.dp,
                                if (chosen) tint.copy(.6f) else Line,
                                RoundedCornerShape(21.dp),
                            )
                            .clickable { vm.select(n.id, onChosen) }
                            .padding(start = 13.dp, end = 13.dp, top = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier.size(22.dp)
                                .background(
                                    if (chosen) tint.copy(.18f) else Ink.copy(.8f),
                                    CircleShape,
                                )
                                .border(
                                    1.dp,
                                    if (chosen) tint.copy(.55f) else Line,
                                    CircleShape,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                Modifier.size(8.dp)
                                    .background(if (chosen) tint else Mist.copy(.6f), CircleShape)
                            )
                        }
                        val results =
                            if (ms?.median != null && ms.success > 1) " · " + ms.range else ""
                        TwoLines(
                            n.name,
                            n.displayKind +
                                (if (n.port > 0) " · " + n.port else "") +
                                (if (n.plain && n.kind != "native")
                                    tr(LocalLang.current, " · Plain")
                                else "") +
                                results,
                            Modifier.weight(1f).padding(horizontal = 10.dp),
                        )
                        /**
                         * Every config is editable from its row, whatever
                         * the protocol (VLESS, WireGuard, Aether, VPN, …)
                         * and whichever subscription it belongs to; the
                         * edit preserves its id, selection and source.
                         */
                        val owner =
                            p.sources.find { src -> src.nodes.any { it.id == n.id } }
                        if (owner != null)
                            IconButton(
                                onClick = { owner?.let { src -> onEditNode(src, n) } },
                                enabled = !ui.busy,
                            ) {
                                Icon(
                                    Icons.Outlined.Edit,
                                    tr(
                                        LocalLang.current,
                                        when {
                                            n.kind == "aether" -> "Edit Aether settings"
                                            VpnProfiles.editableInVpnForm(n) ->
                                                "Edit VPN profile"
                                            else -> "Edit server"
                                        },
                                    ),
                                    tint = tint,
                                )
                            }
                        if (!VpnProfiles.hasNoDelayTest(n))
                        TextButton(
                            onClick = { vm.measure(listOf(n)) },
                            modifier =
                                Modifier.clip(RoundedCornerShape(999.dp))
                                    .background(panelBlend(tint, .10f))
                                    .border(1.dp, tint.copy(.35f), RoundedCornerShape(999.dp)),
                        ) {
                            Text(
                                ms?.label?.let { trMessage(LocalLang.current, it) }
                                    ?: tr(LocalLang.current, "Test"),
                                fontSize = 12.sp,
                                maxLines = 1,
                                color =
                                    when {
                                        ms?.problem != null -> Coral
                                        ms?.median != null && ms.median > 500 -> Violet
                                        else -> tint
                                    },
                            )
                        }
                    }
                }
            }
        }
    }
    copying?.let { s ->
        AlertDialog(
            onDismissRequest = { copying = null },
            title = { Text(tr(LocalLang.current, "Copy subscription link?")) },
            text = {
                Text(
                    tr(
                        LocalLang.current,
                        "The link includes the subscription URL and any token it contains. Other apps may read the clipboard.",
                    )
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val data =
                            android.content.ClipData.newPlainText(
                                "Veloce",
                                s.url,
                            )
                        if (android.os.Build.VERSION.SDK_INT >= 33)
                            data.description.extras =
                                android.os.PersistableBundle().apply {
                                    putBoolean(
                                        android.content.ClipDescription.EXTRA_IS_SENSITIVE,
                                        true,
                                    )
                                }
                        context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(data)
                        copying = null
                    }
                ) {
                    Text(tr(LocalLang.current, "Copy link"))
                }
            },
            dismissButton = { TextButton(onClick = { copying = null }) { Text(tr(LocalLang.current, "Cancel")) } },
        )
    }
    if (choosingSubscription) {
        /*
         * New subscription asks first: a local group, or an external
         * subscription link (the Add servers modal preset to URL).
         */
        AlertDialog(
            onDismissRequest = { choosingSubscription = false },
            title = { Text(tr(LocalLang.current, "New subscription")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = {
                            choosingSubscription = false
                            creatingLocal = true
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Outlined.Folder, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(tr(LocalLang.current, "Local"))
                    }
                    Text(
                        tr(
                            LocalLang.current,
                            "A named group with no URL. Add configs into it one by one or as a list.",
                        ),
                        color = Mist,
                        fontSize = 13.sp,
                    )
                    OutlinedButton(
                        onClick = {
                            choosingSubscription = false
                            onImportUrl()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Outlined.Link, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(tr(LocalLang.current, "External link"))
                    }
                    Text(
                        tr(
                            LocalLang.current,
                            "Add a subscription from an HTTP or HTTPS link.",
                        ),
                        color = Mist,
                        fontSize = 13.sp,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { choosingSubscription = false }) {
                    Text(tr(LocalLang.current, "Cancel"))
                }
            },
        )
    }
    if (creatingLocal) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { creatingLocal = false },
            title = { Text(tr(LocalLang.current, "New local subscription")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        tr(
                            LocalLang.current,
                            "A named group with no URL. Add configs into it one by one or as a list.",
                        ),
                        color = Mist,
                        fontSize = 13.sp,
                    )
                    Input(name, { name = it.take(60) }, "Name")
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.createLocalSubscription(name)
                        creatingLocal = false
                    },
                    enabled = name.isNotBlank(),
                ) {
                    Text(tr(LocalLang.current, "Create"))
                }
            },
            dismissButton = {
                TextButton(onClick = { creatingLocal = false }) {
                    Text(tr(LocalLang.current, "Cancel"))
                }
            },
        )
    }
    editing?.let { s ->
        var name by remember(s.id) { mutableStateOf(s.name) }
        var url by remember(s.id) { mutableStateOf(s.url) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = {
                Text(
                    tr(
                        LocalLang.current,
                        if (s.local) "Edit local subscription" else "Edit subscription",
                    )
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Input(name, { name = it }, tr(LocalLang.current, "Name"))
                    if (!s.local) {
                        Input(url, { url = it }, tr(LocalLang.current, "Subscription URL"))
                        Text(
                            tr(
                                LocalLang.current,
                                "Changing the URL keeps saved servers until the next refresh.",
                            ),
                            color = Mist,
                            fontSize = 13.sp,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.editSource(s, name, url)
                        editing = null
                    },
                    enabled = if (s.local) name.isNotBlank() else url.isNotBlank(),
                ) {
                    Text(tr(LocalLang.current, "Save"))
                }
            },
            dismissButton = {
                TextButton(onClick = { editing = null }) { Text(tr(LocalLang.current, "Cancel")) }
            },
        )
    }
    deleting?.let { s ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(tr(LocalLang.current, "Remove ") + s.name + "?") },
            text = { Text(tr(LocalLang.current, "This removes the source and its saved servers from this device.")) },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.remove(s)
                        deleting = null
                        source = ""
                    }
                ) {
                    Text(tr(LocalLang.current, "Remove"), color = Coral)
                }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(tr(LocalLang.current, "Cancel")) } },
        )
    }
}

/** Support/Website/Subscriptions buttons only for real links. */
private fun String.isUsableLink(): Boolean {
    val v = trim()
    return v.startsWith("https://") || v.startsWith("http://") || v.startsWith("t.me/")
}
