/**
 * App entry point and navigation host.
 * The shared theme colours and small UI primitives (Title,
 * CardBox, Label, ...) used by every screen live here too.
 */
package com.pira.veloce

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.LocalTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/**
 * App theme: dark by default, light when the user picks it in
 * Settings → Appearance (Policy.theme, persisted). The palette names
 * keep their dark-theme meanings (Ink = background, Ice = main text)
 * and flip values, so every screen follows the choice app-wide.
 * darkTheme is snapshot state: reading it in composition or in a
 * Canvas draw block re-runs that block when the theme changes.
 */
var darkTheme by mutableStateOf(true)
val Ink: Color get() = if (darkTheme) Color(0xff080a14) else Color(0xfff4f6fb)
val Panel: Color get() = if (darkTheme) Color(0xff141826) else Color(0xffffffff)
val Line: Color get() = if (darkTheme) Color(0xff2a3043) else Color(0xffd8deeb)
val Mist: Color get() = if (darkTheme) Color(0xffabb2c8) else Color(0xff4f586c)
val Ice: Color get() = if (darkTheme) Color(0xfff5f7ff) else Color(0xff141826)
val Violet: Color get() = if (darkTheme) Color(0xffaa99ff) else Color(0xff5b4bd6)
val Coral: Color get() = if (darkTheme) Color(0xffff8c9d) else Color(0xffc81e3a)
// Text/icons drawn on a pastel accent swatch stay dark in both themes.
val OnAccent = Color(0xff080a14)
val swatches = listOf(Color(0xff80f4da), Color(0xff9ec7ff), Color(0xffffb3ce))

/**
 * The pastel accents are readable as text/icons on the dark theme
 * (contrast > 10:1) but not on white (mint is ~1.3:1), so the light
 * theme uses deep variants of the same hues as the foreground accent
 * (tint / primary): teal, blue and pink, each > 5:1 on white and on
 * the light background, with white text on filled accent surfaces.
 */
val lightAccents = listOf(Color(0xff0f766e), Color(0xff1d4ed8), Color(0xffbe185d))
fun accentFor(index: Int): Color =
    if (darkTheme) swatches.getOrElse(index) { swatches[0] }
    else lightAccents.getOrElse(index) { lightAccents[0] }

/**
 * Foreground on a filled accent (buttons, power icon): dark on the
 * pastel dark-theme accent, white on the deep light-theme accent.
 */
val OnTint: Color get() = if (darkTheme) OnAccent else Color.White
val tint: Color
    @Composable get() = MaterialTheme.colorScheme.primary

/** The single activity; hosts the whole Compose UI. */
class MainActivity : ComponentActivity() {
    private val vm by viewModels<VeloceModel>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) acceptLink(intent)
        setContent { Veloce(vm) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        acceptLink(intent)
    }

    private fun acceptLink(source: Intent?) {
        if (source?.action != Intent.ACTION_VIEW) return
        val value = source.dataString.orEmpty()
        source.data = null
        vm.offerLink(value)
    }
}

/** App root: theme, language direction and tab navigation. */
@Composable
fun Veloce(vm: VeloceModel) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val session by Tunnel.live.collectAsStateWithLifecycle()
    val c = LocalContext.current
    val accent = accentFor(ui.profile.policy.accent)
    val pastel = swatches.getOrElse(ui.profile.policy.accent) { swatches[0] }
    SideEffect { darkTheme = ui.profile.policy.theme != "light" }
    val chosen = ui.profile.current
    val link by vm.incoming.collectAsStateWithLifecycle()
    var manual by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Source?>(null) }
    var editingAether by remember { mutableStateOf<Pair<Source, Node>?>(null) }
    var editingVpn by remember { mutableStateOf<Pair<Source, Node>?>(null) }
    var editingPsiphon by remember { mutableStateOf<Pair<Source, Node>?>(null) }
    var editingTor by remember { mutableStateOf<Pair<Source, Node>?>(null) }
    var credentialPrompt by remember { mutableStateOf<Node?>(null) }
    var editingNode by remember { mutableStateOf<Node?>(null) }
    var importLocalId by remember { mutableStateOf<String?>(null) }
    var importPresetMode by remember { mutableStateOf<Int?>(null) }
    var manualLocalId by remember { mutableStateOf<String?>(null) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var importing by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(link, ui.loading) {
        if (link != null && !ui.loading) {
            importPresetMode = null
            importing = true
            manual = false
            editing = null
            editingAether = null
            editingVpn = null
            editingPsiphon = null
            editingTor = null
        }
    }
    var showApps by rememberSaveable { mutableStateOf(false) }
    var plainDialog by remember { mutableStateOf(false) }
    var permissionPending by rememberSaveable { mutableStateOf(false) }
    val consent =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            permissionPending = false
            if (it.resultCode == android.app.Activity.RESULT_OK && VpnService.prepare(c) == null)
                Tunnel.launch(c)
            else vm.message("VPN permission was not granted.")
        }
    fun prepare() {
        // Proxy mode creates no TUN and needs no VPN permission.
        if (ui.profile.policy.serviceMode == "proxy") {
            permissionPending = false
            Tunnel.launch(c)
            return
        }
        val intent = VpnService.prepare(c)
        if (intent == null) {
            permissionPending = false
            Tunnel.launch(c)
        } else consent.launch(intent)
    }
    val lanAccess =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
            if (allowed) prepare()
            else {
                permissionPending = false
                vm.message(
                    "Local network access was denied. Disable LAN bypass or grant access to continue."
                )
            }
        }
    fun afterNotification() {
        val lan = "android.permission.ACCESS_LOCAL_NETWORK"
        if (
            Build.VERSION.SDK_INT >= 37 &&
                (ui.profile.policy.bypassLan || ui.profile.policy.shareLan) &&
                c.checkSelfPermission(lan) != PackageManager.PERMISSION_GRANTED
        )
            lanAccess.launch(lan)
        else prepare()
    }
    val notifications =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            afterNotification()
        }
    fun connect() {
        if (permissionPending || ui.busy) return
        if (ui.testing) vm.stopTesting()
        permissionPending = true
        if (
            Build.VERSION.SDK_INT >= 33 &&
                c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
                    PackageManager.PERMISSION_GRANTED
        )
            notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        else afterNotification()
    }
    fun add(localId: String? = null, presetMode: Int? = null) {
        importLocalId = localId
        importPresetMode = presetMode
        importing = true
    }
    /**
     * The connect flow after any credential prompt: plain-link
     * warning, or straight to connecting. There is no Psiphon chain
     * question at connect time; the chain direction lives only in
     * the saved Psiphon profile.
     */
    fun proceedConnect() {
        when {
            chosen == null ->
                if (ui.profile.nodes.isEmpty()) add() else tab = 1
            chosen.plain -> plainDialog = true
            else -> connect()
        }
    }
    LaunchedEffect(ui.message) {
        ui.message?.let {
            Toast.makeText(c, trMessage(ui.profile.policy.language, it), Toast.LENGTH_LONG)
                .show()
            vm.message(null)
        }
    }
    var lastImport by rememberSaveable { mutableIntStateOf(ui.imports) }
    LaunchedEffect(ui.imports) {
        if (ui.imports > lastImport) {
            importing = false
            manual = false
            editing = null
            editingNode = null
            editingAether = null
            editingVpn = null
            editingPsiphon = null
            editingTor = null
            vm.clearLink()
            tab = 1
        }
        lastImport = ui.imports
    }
    BackHandler(enabled = tab != 0 || showApps) { if (showApps) showApps = false else tab = 0 }
    val rtlFont = if (langOf(ui.profile.policy.language).rtl) vazirmatn(c) else null
    MaterialTheme(
        typography =
            if (rtlFont != null)
                Typography(
                    bodyLarge =
                        MaterialTheme.typography.bodyLarge.copy(
                            fontFamily =
                                rtlFont
                        ),
                    bodyMedium =
                        MaterialTheme.typography.bodyMedium.copy(
                            fontFamily =
                                rtlFont
                        ),
                    titleLarge =
                        MaterialTheme.typography.titleLarge.copy(
                            fontFamily =
                                rtlFont
                        ),
                    labelLarge =
                        MaterialTheme.typography.labelLarge.copy(
                            fontFamily =
                                rtlFont
                        ),
                )
            else Typography(),
        colorScheme =
            if (darkTheme)
                darkColorScheme(
                    primary = accent,
                    onPrimary = OnAccent,
                    primaryContainer = accent.copy(alpha = .22f),
                    onPrimaryContainer = Ice,
                    secondary = Violet,
                    onSecondary = OnAccent,
                    secondaryContainer = Violet.copy(alpha = .22f),
                    onSecondaryContainer = Ice,
                    tertiary = Coral,
                    onTertiary = OnAccent,
                    background = Ink,
                    surface = Panel,
                    surfaceVariant = Line,
                    surfaceContainer = Panel,
                    surfaceContainerHigh = Panel,
                    surfaceContainerHighest = Panel,
                    onBackground = Ice,
                    onSurface = Ice,
                    onSurfaceVariant = Mist,
                    outline = Line,
                    outlineVariant = Line,
                    error = Coral,
                    onError = OnAccent,
                )
            else
                lightColorScheme(
                    primary = accent,
                    onPrimary = Color.White,
                    primaryContainer = pastel,
                    onPrimaryContainer = Ice,
                    secondary = Violet,
                    onSecondary = Color.White,
                    secondaryContainer = Color(0xffe3deff),
                    onSecondaryContainer = Ice,
                    tertiary = Coral,
                    onTertiary = Color.White,
                    background = Ink,
                    surface = Panel,
                    surfaceVariant = Line,
                    surfaceContainer = Panel,
                    surfaceContainerHigh = Panel,
                    surfaceContainerHighest = Panel,
                    onBackground = Ice,
                    onSurface = Ice,
                    onSurfaceVariant = Mist,
                    outline = Line,
                    outlineVariant = Line,
                    error = Coral,
                    onError = Color.White,
                ),
    ) {
        CompositionLocalProvider(
            LocalContentColor provides Ice,
            LocalLayoutDirection provides directionOf(ui.profile.policy.language),
            LocalLang provides ui.profile.policy.language,
            /*
             * Paragraph direction follows the app language, so Persian/Arabic
             * helper texts stay right-aligned even when they start with a
             * Latin word (HTTP, sing-box, ...). Technical fields opt out
             * with an explicit LTR text style.
             */
            LocalTextStyle provides
                LocalTextStyle.current.copy(
                    textDirection =
                        if (langOf(ui.profile.policy.language).rtl) TextDirection.Rtl
                        else TextDirection.Ltr,
                    textAlign = TextAlign.Start,
                ),
        ) {
            Box(
                Modifier.fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            if (darkTheme)
                                listOf(Color(0xff101426), Ink, Color(0xff0a0c17))
                            else listOf(Color(0xffeef2fa), Ink, Color(0xffe6ebf5))
                        )
                    )
            ) {
                if (ui.loading) {
                    CircularProgressIndicator(Modifier.align(Alignment.Center))
                    return@Box
                }
                if (ui.locked) {
                    Text(
                        tr(
                            LocalLang.current,
                            "Unable to unlock your profiles. Check the device lock and restart Veloce.",
                        ),
                        Modifier.align(Alignment.Center).padding(28.dp),
                    )
                    return@Box
                }
                Column(
                    Modifier.fillMaxSize().safeDrawingPadding().imePadding(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.weight(1f).widthIn(max = 680.dp).fillMaxWidth()) {
                        AnimatedContent(
                            targetState = if (showApps) 4 else tab,
                            transitionSpec = { fadeIn() togetherWith fadeOut() },
                            label = "Screen",
                        ) { index ->
                            when (index) {
                                0 ->
                                    Home(
                                        ui.profile,
                                        session,
                                        ui.busy || permissionPending,
                                        onAdd = { add() },
                                        onServers = { tab = 1 },
                                        onRouting = { tab = 2 },
                                        ping =
                                            chosen?.takeIf {
                                                it.id == session.id &&
                                                    !VpnProfiles.hasNoDelayTest(it)
                                            }?.let { ui.ping[it.id] },
                                        onPing = {
                                            chosen?.let { vm.measure(listOf(it)) }
                                        },
                                        onPower = {
                                            when (session.phase) {
                                                Phase.ON,
                                                Phase.STARTING -> Tunnel.stop(c)
                                                Phase.OFF ->
                                                    /*
                                                     * An OpenVPN profile
                                                     * without saved
                                                     * credentials (an
                                                     * auth-user-pass .ovpn)
                                                     * asks for them first,
                                                     * then connects.
                                                     */
                                                    if (chosen != null &&
                                                        VpnProfiles.needsCredentials(chosen)
                                                    )
                                                        credentialPrompt = chosen
                                                    else proceedConnect()
                                                else -> Unit
                                            }
                                        },
                                    )
                                1 ->
                                    Servers(
                                        ui,
                                        vm,
                                        onImport = { localId -> add(localId) },
                                        // External link presets URL (type 0).
                                        onImportUrl = { add(null, 0) },
                                        onChosen = { tab = 0 },
                                        onEdit = { src ->
                                            val node = src?.nodes?.singleOrNull()
                                            when {
                                                src != null && node?.kind == "aether" ->
                                                    editingAether = src to node
                                                src != null && node?.kind == "psiphon" ->
                                                    editingPsiphon = src to node
                                                src != null && node?.kind == "tor" ->
                                                    editingTor = src to node
                                                src != null && node != null &&
                                                    VpnProfiles.editableInVpnForm(node) ->
                                                    editingVpn = src to node
                                                else -> {
                                                    editing = src
                                                    editingNode = node
                                                    manualLocalId = null
                                                    manual = true
                                                }
                                            }
                                        },
                                        onEditNode = { src, node ->
                                            when {
                                                node.kind == "aether" ->
                                                    editingAether = src to node
                                                node.kind == "psiphon" ->
                                                    editingPsiphon = src to node
                                                node.kind == "tor" ->
                                                    editingTor = src to node
                                                VpnProfiles.editableInVpnForm(node) ->
                                                    editingVpn = src to node
                                                else -> {
                                                    editing = src
                                                    editingNode = node
                                                    manual = true
                                                }
                                            }
                                        },
                                    )
                                2 ->
                                    Routing(ui, vm) {
                                        vm.readApps()
                                        showApps = true
                                    }
                                3 -> Settings(ui, vm)
                                4 -> Apps(ui, vm) { showApps = false }
                            }
                        }
                        if (ui.busy)
                            LinearProgressIndicator(
                                Modifier.fillMaxWidth().align(Alignment.TopCenter)
                            )
                    }
                    if (!showApps) Navigation(tab) { tab = it }
                }
            }
            if (importing)
                key(link, importPresetMode) {
                    ImportDialog(
                        ui.busy,
                        vm,
                        link,
                        ui.profile,
                        presetLocalId = importLocalId,
                        presetMode = importPresetMode,
                        onManual = { localId ->
                            importing = false
                            vm.clearLink()
                            editing = null
                            editingNode = null
                            editingAether = null
                            editingVpn = null
                            editingPsiphon = null
                            editingTor = null
                            manualLocalId = localId
                            manual = true
                        },
                    ) {
                        importing = false
                        vm.clearLink()
                    }
                }
            if (manual)
                ManualDialog(
                    ui.busy,
                    editing,
                    vm,
                    profile = ui.profile,
                    previousNode = editingNode,
                    presetLocalId = manualLocalId,
                ) {
                    manual = false
                    editing = null
                    editingNode = null
                }
            editingAether?.let { (src, node) ->
                AetherDialog(ui.busy, src, node, vm) { editingAether = null }
            }
            editingVpn?.let { (src, node) ->
                VpnDialog(ui.busy, src, node, vm) { editingVpn = null }
            }
            editingPsiphon?.let { (src, node) ->
                PsiphonDialog(ui.busy, src, node, ui.profile, vm) {
                    editingPsiphon = null
                }
            }
            editingTor?.let { (src, node) ->
                TorDialog(ui.busy, src, node, ui.profile, vm) {
                    editingTor = null
                }
            }
            credentialPrompt?.let { node ->
                OpenVpnCredentialsDialog(
                    node,
                    enabled = !ui.busy,
                    dismiss = { credentialPrompt = null },
                ) { username, password ->
                    credentialPrompt = null
                    vm.saveOpenVpnCredentials(node, username, password) {
                        proceedConnect()
                    }
                }
            }
            if (plainDialog)
                AlertDialog(
                    onDismissRequest = { plainDialog = false },
                    title = {
                        Text(
                            tr(
                                LocalLang.current,
                                if (chosen?.kind == "native") "Use native routing?"
                                else "Unencrypted server link",
                            )
                        )
                    },
                    text = {
                        Text(
                            tr(
                                LocalLang.current,
                                if (chosen?.kind == "native")
                                    "This profile can override Veloce routing and DNS and send traffic directly. Only continue if you reviewed it."
                                else
                                    "This server link does not encrypt its transport. Use only a trusted provider.",
                            )
                        )
                    },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                plainDialog = false
                                connect()
                            }
                        ) {
                            Text(tr(LocalLang.current, "Continue"))
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { plainDialog = false }) {
                            Text(tr(LocalLang.current, "Cancel"))
                        }
                    },
                )
        }
    }
}

/** The bottom navigation bar. */
@Composable
private fun Navigation(tab: Int, change: (Int) -> Unit) {
    val lang = LocalLang.current
    val items =
        listOf(
            "Home" to Icons.Outlined.PowerSettingsNew,
            "Servers" to Icons.Outlined.Dns,
            "Routing" to Icons.Outlined.AltRoute,
            "Settings" to Icons.Outlined.Tune,
        )
    Row(
        Modifier.widthIn(max = 540.dp)
            .fillMaxWidth()
            .padding(16.dp, 8.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(Panel)
            .border(1.dp, Line, RoundedCornerShape(28.dp))
            .padding(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEachIndexed { index, item ->
            val selected = index == tab
            val color = if (selected) tint else Mist
            Column(
                Modifier.weight(1f)
                    .clip(RoundedCornerShape(22.dp))
                    .background(if (selected) tint.copy(alpha = .11f) else Color.Transparent)
                    .clickable(role = Role.Tab) { change(index) }
                    .padding(vertical = 9.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(item.second, null, tint = color, modifier = Modifier.size(21.dp))
                Spacer(Modifier.height(3.dp))
                Text(
                    tr(lang, item.first),
                    color = color,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                )
            }
        }
    }
}

/** Screen title with a description and an optional trailing slot. */
@Composable
fun Title(text: String, description: String, trailing: @Composable () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                tr(LocalLang.current, text),
                fontSize = 30.sp,
                lineHeight = 36.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = if (langOf(LocalLang.current).rtl) 0.sp else (-1).sp,
                maxLines = 1,
            )
            Text(
                trMessage(LocalLang.current, description),
                color = Mist,
                fontSize = 13.sp,
                lineHeight = 18.sp,
            )
        }
        trailing()
    }
}

/** The rounded card container used across screens. */
@Composable
fun CardBox(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(23.dp))
            .background(Panel)
            .border(1.dp, Line, RoundedCornerShape(23.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

/** A small section label above a card or field. */
@Composable
fun Label(name: String) {
    Text(
        tr(LocalLang.current, name).uppercase(),
        color = tint,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = if (langOf(LocalLang.current).rtl) 0.sp else 1.6.sp,
        modifier = Modifier.padding(top = 6.dp, bottom = 2.dp),
    )
}

/** A round icon button with a content description. */
@Composable
fun RoundIcon(image: ImageVector, description: String, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        modifier =
            Modifier.size(48.dp).clip(CircleShape).background(Panel).border(1.dp, Line, CircleShape),
    ) {
        Icon(image, tr(LocalLang.current, description), tint = Ice)
    }
}

/** A title line over a muted detail line. */
@Composable
fun TwoLines(name: String, detail: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(
            trMessage(LocalLang.current, name),
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            trMessage(LocalLang.current, detail),
            fontSize = 12.sp,
            lineHeight = 17.sp,
            color = Mist,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
