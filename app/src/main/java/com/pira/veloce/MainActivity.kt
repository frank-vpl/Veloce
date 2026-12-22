// App entry point and navigation host.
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

val Ink = Color(0xff080a14)
val Panel = Color(0xff141826)
val Line = Color(0xff2a3043)
val Mist = Color(0xffabb2c8)
val Ice = Color(0xfff5f7ff)
val Violet = Color(0xffaa99ff)
val Coral = Color(0xffff8c9d)
val swatches = listOf(Color(0xff80f4da), Color(0xff9ec7ff), Color(0xffffb3ce))
val tint: Color
    @Composable get() = MaterialTheme.colorScheme.primary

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

@Composable
fun Veloce(vm: VeloceModel) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val session by Tunnel.live.collectAsStateWithLifecycle()
    val c = LocalContext.current
    val accent = swatches.getOrElse(ui.profile.policy.accent) { swatches[0] }
    val chosen = ui.profile.current
    val link by vm.incoming.collectAsStateWithLifecycle()
    var manual by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Source?>(null) }
    var editingAether by remember { mutableStateOf<Pair<Source, Node>?>(null) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var importing by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(link, ui.loading) {
        if (link != null && !ui.loading) {
            importing = true
            manual = false
            editing = null
            editingAether = null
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
    fun add() {
        importing = true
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
            editingAether = null
            vm.clearLink()
            tab = 1
        }
        lastImport = ui.imports
    }
    BackHandler(enabled = tab != 0 || showApps) { if (showApps) showApps = false else tab = 0 }
    MaterialTheme(
        typography =
            if (langOf(ui.profile.policy.language).rtl)
                Typography(
                    bodyLarge =
                        MaterialTheme.typography.bodyLarge.copy(
                            fontFamily =
                                vazirmatn(androidx.compose.ui.platform.LocalContext.current)
                        ),
                    bodyMedium =
                        MaterialTheme.typography.bodyMedium.copy(
                            fontFamily =
                                vazirmatn(androidx.compose.ui.platform.LocalContext.current)
                        ),
                    titleLarge =
                        MaterialTheme.typography.titleLarge.copy(
                            fontFamily =
                                vazirmatn(androidx.compose.ui.platform.LocalContext.current)
                        ),
                    labelLarge =
                        MaterialTheme.typography.labelLarge.copy(
                            fontFamily =
                                vazirmatn(androidx.compose.ui.platform.LocalContext.current)
                        ),
                )
            else Typography(),
        colorScheme =
            darkColorScheme(
                primary = accent,
                onPrimary = Ink,
                secondary = Violet,
                background = Ink,
                surface = Panel,
                surfaceVariant = Line,
                onBackground = Ice,
                onSurface = Ice,
                onSurfaceVariant = Mist,
                outline = Line,
                error = Coral,
            ),
    ) {
        CompositionLocalProvider(
            LocalContentColor provides Ice,
            LocalLayoutDirection provides directionOf(ui.profile.policy.language),
            LocalLang provides ui.profile.policy.language,
            // Paragraph direction follows the app language, so Persian/Arabic
            // helper texts stay right-aligned even when they start with a
            // Latin word (HTTP, sing-box, ...). Technical fields opt out
            // with an explicit LTR text style.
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
                        Brush.verticalGradient(listOf(Color(0xff101426), Ink, Color(0xff0a0c17)))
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
                                        onPower = {
                                            when (session.phase) {
                                                Phase.ON,
                                                Phase.STARTING -> Tunnel.stop(c)
                                                Phase.OFF ->
                                                    when {
                                                        chosen == null ->
                                                            if (ui.profile.nodes.isEmpty()) add()
                                                            else tab = 1
                                                        chosen.plain -> plainDialog = true
                                                        else -> connect()
                                                    }
                                                else -> Unit
                                            }
                                        },
                                    )
                                1 ->
                                    Servers(
                                        ui,
                                        vm,
                                        onImport = { add() },
                                        onChosen = { tab = 0 },
                                        onEdit = { src ->
                                            val node =
                                                src?.nodes?.singleOrNull()
                                                    ?.takeIf { it.kind == "aether" }
                                            if (src != null && node != null)
                                                editingAether = src to node
                                            else {
                                                editing = src
                                                manual = true
                                            }
                                        },
                                        onEditAether = { src, node ->
                                            editingAether = src to node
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
                key(link) {
                    ImportDialog(
                        ui.busy,
                        vm,
                        link,
                        onManual = {
                            importing = false
                            vm.clearLink()
                            editing = null
                            editingAether = null
                            manual = true
                        },
                    ) {
                        importing = false
                        vm.clearLink()
                    }
                }
            if (manual)
                ManualDialog(ui.busy, editing, vm) {
                    manual = false
                    editing = null
                }
            editingAether?.let { (src, node) ->
                AetherDialog(ui.busy, src, node, vm) { editingAether = null }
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
