/**
 * Home screen: connection button, status and selected server.
 * Also holds the small formatting helpers (clock, byte counts)
 * shared by the status cards.
 */
package com.pira.veloce

import android.net.TrafficStats
import android.os.Process
import android.os.SystemClock
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.*
import kotlinx.coroutines.delay

/** The Home screen (see the file header). */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Home(
    p: Profile,
    session: Session,
    busy: Boolean,
    onAdd: () -> Unit,
    onServers: () -> Unit,
    onRouting: () -> Unit,
    onPower: () -> Unit,
    ping: Delay? = null,
    onPing: () -> Unit = {},
    onLogs: () -> Unit = {},
) {
    val lang = LocalLang.current
    val node = p.current
    val phase = session.phase
    val active = phase == Phase.ON
    var duration by remember(session.started, session.phase) { mutableLongStateOf(0L) }
    var down by remember(session.started, session.phase) { mutableLongStateOf(0L) }
    var up by remember(session.started, session.phase) { mutableLongStateOf(0L) }
    LaunchedEffect(session.started, session.phase) {
        while (active) {
            duration = (SystemClock.elapsedRealtime() - session.started) / 1000L
            val uid = Process.myUid()
            // UID counters include the 127.0.0.1 hop(s) between
            // sing-box and child cores (Psiphon/Aether/Tor), which
            // would count downloads as Sent and uploads as Received.
            // Subtracting the loopback interface delta leaves the
            // traffic that actually left/entered the device. The
            // loopback counter is device-wide, so unrelated local
            // traffic can briefly undercount; keep the display
            // monotonic instead of letting it run backwards.
            val nextDown =
                sessionDelta(
                    TrafficStats.getUidRxBytes(uid),
                    session.rx,
                    TrafficStats.getRxBytes("lo"),
                    session.loRx,
                )
            if (nextDown >= 0) down = max(down, nextDown)
            val nextUp =
                sessionDelta(
                    TrafficStats.getUidTxBytes(uid),
                    session.tx,
                    TrafficStats.getTxBytes("lo"),
                    session.loTx,
                )
            if (nextUp >= 0) up = max(up, nextUp)
            delay(1000)
        }
    }
    /**
     * Exit location of the live connection, shown as flag +
     * city/country on the selected-server card. It lives in the
     * session state (Tunnel.live), filled in once per connection
     * by the tunnel service, so it stays put across tab switches,
     * the server list and background/foreground with no refetch
     * and no globe flash; it clears on disconnect and on
     * server/profile/chain/mode changes, which reconnect. The id
     * check is a last guard against showing a previous server's
     * exit. Until the lookup answers (or if all tries fail) only
     * the globe icon shows.
     */
    val exit = session.exit?.takeIf { active && session.id == node?.id }
    val status =
        when (phase) {
            Phase.ON ->
                if (p.policy.serviceMode == "proxy") "Proxy active"
                else "Tunnel active"
            Phase.STARTING ->
                if (node?.kind == "aether") "Aether is scanning for a gateway…"
                else "Connecting"
            Phase.STOPPING -> "Disconnecting"
            else -> "Disconnected"
        }
    val action =
        when (phase) {
            Phase.ON -> "Tap to disconnect"
            Phase.STARTING -> "Tap to cancel"
            Phase.STOPPING -> "Closing tunnel"
            Phase.OFF ->
                if (node != null) "Tap to connect"
                else if (p.nodes.isEmpty()) "Import a server to begin" else "Choose a server"
        }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val portalSize = (maxHeight * .39f).coerceIn(208.dp, 330.dp)
        Column(
            Modifier.fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .heightIn(min = maxHeight)
                .padding(bottom = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                Modifier.fillMaxWidth().padding(22.dp, 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    Modifier.weight(1f).combinedClickable(
                        onClick = {},
                        onDoubleClick = onLogs,
                        onLongClick = onLogs,
                        onLongClickLabel = tr(lang, "Connection logs"),
                    ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                val ac = tint
                Canvas(Modifier.size(35.dp)) {
                    val w = size.width
                    drawPath(
                        Path().apply {
                            moveTo(0f, w * .16f)
                            lineTo(w * .27f, w * .22f)
                            lineTo(w * .50f, w * .65f)
                            lineTo(w * .76f, w * .18f)
                            lineTo(w, w * .10f)
                            lineTo(w * .56f, w * .94f)
                            lineTo(w * .44f, w * .94f)
                            close()
                        },
                        Brush.linearGradient(listOf(ac, Violet)),
                    )
                    drawPath(
                        Path().apply {
                            moveTo(.38f * w, .18f * w)
                            lineTo(.63f * w, .13f * w)
                            lineTo(.5f * w, .41f * w)
                            close()
                        },
                        Violet,
                    )
                }
                Text(
                    tr(lang, "Veloce"),
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = if (langOf(lang).rtl) 0.sp else (-.8).sp,
                    modifier = Modifier.padding(start = 9.dp),
                )
                }
                RoundIcon(Icons.Outlined.Add, "Import subscription", onAdd)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Row(
                    Modifier.clip(RoundedCornerShape(999.dp))
                        .background(
                            if (active) tint.copy(.12f) else Panel.copy(.75f)
                        )
                        .border(
                            1.dp,
                            if (active) tint.copy(.40f) else Line,
                            RoundedCornerShape(999.dp),
                        )
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        Modifier.size(7.dp)
                            .background(
                                when {
                                    active -> tint
                                    phase == Phase.STARTING -> Violet
                                    else -> Mist
                                },
                                CircleShape,
                            )
                    )
                    Text(
                        tr(lang, status).uppercase(),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (active) tint else Mist,
                        letterSpacing = if (langOf(lang).rtl) 0.sp else 2.sp,
                    )
                }
                Text(
                    clock(duration),
                    fontSize = 44.sp,
                    lineHeight = 54.sp,
                    fontWeight = FontWeight.Light,
                    letterSpacing = 1.sp,
                    style =
                        androidx.compose.ui.text.TextStyle(
                            fontFeatureSettings = "tnum"
                        ),
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier.fillMaxWidth().height(portalSize),
                    contentAlignment = Alignment.Center,
                ) {
                    Halo(active, phase == Phase.STARTING, p.policy.motion)
                    Box(
                        Modifier.size(portalSize * .52f)
                            .clip(CircleShape)
                            .clickable(
                                enabled = !busy && phase != Phase.STOPPING,
                                onClickLabel = tr(lang, action),
                                role = Role.Button,
                                onClick = onPower,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (phase == Phase.STARTING || phase == Phase.STOPPING) {
                            ConnectingSpinner(p.policy.motion, Modifier.fillMaxSize(.58f))
                        } else {
                            Icon(
                                Icons.Outlined.PowerSettingsNew,
                                tr(lang, action),
                                tint = if (active) OnTint else tint,
                                modifier = Modifier.fillMaxSize(.46f),
                            )
                        }
                    }
                }
                /**
                 * Ping of the connected config, measured once
                 * after connecting (see VeloceModel.watchHomePing)
                 * and shown only when this config has a delay
                 * test at all. Tapping it re-tests this config.
                 * While the ping button is shown it replaces the
                 * "Tap to disconnect" text under the power
                 * button; profiles with no delay test keep that
                 * text. The power button itself still
                 * disconnects, with the same accessibility label.
                 */
                val showPing =
                    active && node != null && session.id == node.id &&
                        !VpnProfiles.hasNoDelayTest(node)
                if (!showPing)
                    Text(
                        tr(lang, action),
                        color = if (active) tint else Ice,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                    )
                if (showPing) {
                    val label =
                        ping?.label?.let { trMessage(lang, it) }
                            ?: tr(lang, "Testing…")
                    Row(
                        Modifier.shadow(8.dp, RoundedCornerShape(999.dp), clip = false)
                            .clip(RoundedCornerShape(999.dp))
                            .background(panelBlend(tint, .12f))
                            .border(1.dp, tint.copy(.45f), RoundedCornerShape(999.dp))
                            .clickable(
                                enabled = !busy && ping?.busy != true,
                                role = Role.Button,
                                onClickLabel =
                                    tr(lang, "Tap to test ping again"),
                                onClick = onPing,
                            )
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            Icons.Outlined.Speed,
                            null,
                            tint = if (ping?.problem != null) Coral else tint,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            tr(lang, "Ping") + " · " + label,
                            color =
                                when {
                                    ping?.problem != null -> Coral
                                    ping?.median != null && ping.median > 500 ->
                                        Violet
                                    else -> tint
                                },
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
                if (session.problem != null)
                    Text(
                        trMessage(lang, session.problem),
                        color = Coral,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp),
                    )
            }
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 21.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(15.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Counter(
                        Icons.Outlined.South,
                        "Received",
                        bytes(down),
                        tint,
                        Modifier.weight(1f),
                    )
                    Counter(
                        Icons.Outlined.North,
                        "Sent",
                        bytes(up),
                        Violet,
                        Modifier.weight(1f),
                    )
                }
                Row(
                    Modifier.fillMaxWidth()
                        .shadow(12.dp, RoundedCornerShape(26.dp), clip = false)
                        .clip(RoundedCornerShape(26.dp))
                        .background(
                            Brush.linearGradient(if (darkTheme) listOf(Color(0xff1a2032), Color(0xff141626)) else listOf(Color(0xffffffff), Color(0xffe9eef8)))
                        )
                        .border(1.dp, Line, RoundedCornerShape(26.dp))
                        .clickable { if (p.nodes.isEmpty()) onAdd() else onServers() }
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(13.dp),
                ) {
                    Box(
                        Modifier.size(48.dp)
                            .background(
                                Brush.linearGradient(
                                    listOf(tint.copy(.18f), Violet.copy(.14f))
                                ),
                                CircleShape,
                            )
                            .border(1.dp, tint.copy(.35f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        val flag = exit?.flag.orEmpty()
                        if (active && flag.isNotEmpty())
                            Text(
                                flag,
                                fontSize = 26.sp,
                                fontFamily =
                                    flagFont(
                                        androidx.compose.ui.platform.LocalContext
                                            .current
                                    ),
                            )
                        else
                            Icon(
                                if (node == null) Icons.Outlined.Add
                                else Icons.Outlined.Public,
                                null,
                                tint = tint,
                            )
                    }
                    TwoLines(
                        node?.name
                            ?: if (p.nodes.isEmpty()) "Add subscription" else "Select a server",
                        node?.let {
                            it.displayKind +
                                "  ·  " +
                                (if (p.policy.serviceMode == "proxy")
                                    "SOCKS/HTTP 127.0.0.1:" + p.policy.proxyPort
                                else trMessage(lang, p.policy.appSummary)) +
                                (exit?.takeIf { active && it.label.isNotBlank() }
                                    ?.let {
                                        "  ·  " + tr(lang, "Exit") + ": " + it.label
                                    } ?: "")
                        }
                            ?: "Link, clipboard or file",
                        Modifier.weight(1f),
                    )
                    Icon(
                        Icons.Outlined.ChevronRight,
                        tr(lang, "Open servers"),
                        tint = Mist,
                    )
                }
                Row(
                    Modifier.fillMaxWidth()
                        .shadow(8.dp, RoundedCornerShape(20.dp), clip = false)
                        .clip(RoundedCornerShape(20.dp))
                        .background(Panel)
                        .border(1.dp, Line, RoundedCornerShape(20.dp))
                        .clickable(onClick = onRouting)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Outlined.AltRoute,
                        null,
                        tint = Mist,
                        modifier = Modifier.size(17.dp),
                    )
                    Text(
                        tr(lang, "Routing region"),
                        color = Mist,
                        fontSize = 13.sp,
                        modifier = Modifier.weight(1f).padding(start = 8.dp),
                    )
                    if (p.policy.regionRoutingMode != "off")
                        Text(
                            p.policy.regionFlag,
                            fontSize = 16.sp,
                            fontFamily =
                                flagFont(androidx.compose.ui.platform.LocalContext.current),
                        )
                    Text(
                        if (p.policy.regionRoutingMode == "off") trMessage(lang, p.policy.regionRoutingSummary) else " " + tr(lang, p.policy.regionName) + " · " + trMessage(lang, p.policy.regionRoutingSummary),
                        color = if (p.policy.regionRoutingMode != "off") tint else Mist,
                        fontSize = 13.sp,
                    )
                    Icon(
                        Icons.Outlined.ChevronRight,
                        null,
                        tint = Mist,
                        modifier = Modifier.size(17.dp),
                    )
                }
            }
        }
    }
}


/**
 * Connecting indicator inside the power button, like the desktop app:
 * a rotating arc (plus a counter-rotating inner arc and a pulsing centre)
 * so it is obvious the tunnel is still connecting. The button stays
 * tappable to cancel. With Motion off the arcs are drawn statically.
 */
@Composable
private fun ConnectingSpinner(motion: Boolean, modifier: Modifier = Modifier) {
    val phaseState =
        if (motion) {
            val transition = rememberInfiniteTransition(label = "Connecting")
            transition.animateFloat(
                    0f,
                    1f,
                    infiniteRepeatable(tween(1100, easing = LinearEasing)),
                    label = "ConnectingPhase",
                )
        } else null
    val accent = tint
    Canvas(modifier) {
        val t = phaseState?.value ?: .125f
        val stroke = size.minDimension * .075f
        val inset = stroke / 2f
        val arcSize = Size(size.width - stroke, size.height - stroke)
        val topLeft = Offset(inset, inset)
        drawArc(
            color = Mist.copy(.28f),
            startAngle = 0f,
            sweepAngle = 360f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(stroke, cap = StrokeCap.Round),
        )
        drawArc(
            brush = Brush.sweepGradient(listOf(accent, Violet, accent)),
            startAngle = t * 360f - 90f,
            sweepAngle = 265f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(stroke, cap = StrokeCap.Round),
        )
        val innerInset = size.minDimension * .20f
        drawArc(
            color = Ice.copy(.85f),
            startAngle = -t * 360f,
            sweepAngle = 110f,
            useCenter = false,
            topLeft = Offset(innerInset, innerInset),
            size = Size(size.width - innerInset * 2, size.height - innerInset * 2),
            style = Stroke(stroke * .7f, cap = StrokeCap.Round),
        )
        val pulse = .5f + .5f * sin(t * 2f * PI.toFloat())
        drawCircle(
            color = accent.copy(.55f + .45f * pulse),
            radius = size.minDimension * (.045f + .02f * pulse),
            center = center,
        )
    }
}

@Composable
private fun Halo(active: Boolean, starting: Boolean, motion: Boolean) {
    val colorState = animateColorAsState(if (active) tint else Violet, tween(520), label = "Glow")
    val mint = tint
    val phaseState =
        if (motion) {
            val transition = rememberInfiniteTransition(label = "Pulse")
            transition.animateFloat(
                    0f,
                    1f,
                    infiniteRepeatable(
                        tween(
                            if (starting) 1600 else if (active) 7000 else 16000,
                            easing = LinearEasing,
                        )
                    ),
                    label = "Phase",
                )
        } else null
    val strands = remember { List(28) { Path() } }
    val tickDirections = remember { List(72) { i ->
        val a = i * PI.toFloat() / 36f
        Offset(cos(a), sin(a))
    } }
    Canvas(Modifier.fillMaxSize()) {
        val color = colorState.value
        val t = phaseState?.value ?: .125f
        val r = size.minDimension * .265f
        val x = center.x
        val y = center.y
        val spin = t * 2f * PI.toFloat()
        val pulse = sin(spin)
        drawCircle(
            Brush.radialGradient(
                listOf(color.copy(.42f), color.copy(.10f), Color.Transparent),
                center,
                r * 2.35f,
            ),
            r * 2.35f,
        )
        // Continuous strands bend around the power switch and fade at the edges.
        val strandBrush = Brush.horizontalGradient(listOf(
            Color.Transparent, Violet.copy(.22f), color.copy(.09f), mint.copy(.23f), Color.Transparent,
        ))
        val strandStroke = Stroke(.72.dp.toPx())
        for (k in 0..27) {
            val j = k / 27f
            val path = strands[k]
            path.reset()
            for (i in 0..96) {
                val h = i / 96f
                val dx = (h - .5f) * size.width
                val z = dx / r
                val bend = (.19f + .41f * j) * sin(z * 2.4f + spin + j * 2.1f)
                val dy = r * (bend + (j - .5f) * .49f + .14f * cos(z * 4.6f - spin))
                if (i == 0) path.moveTo(0f, y + dy) else path.lineTo(h * size.width, y + dy)
            }
            drawPath(
                path,
                strandBrush,
                style = strandStroke,
            )
        }
        fun arc(scale: Float, start: Float, sweep: Float, paint: Brush, w: Float) {
            val q = r * scale
            drawArc(
                paint,
                start,
                sweep,
                false,
                Offset(x - q, y - q),
                Size(q * 2, q * 2),
                style = Stroke(w, cap = StrokeCap.Round),
            )
        }
        for (k in 0..2) drawCircle(
            color.copy(.14f - .035f * k),
            r * (1.22f + .24f * k + .03f * pulse),
            style = Stroke(1.dp.toPx()),
        )
        for (i in 0..71) {
            val dir = tickDirections[i]
            drawLine(
                if (i % 6 == 0) color.copy(.7f) else Mist.copy(.24f),
                center + dir * (r * 1.35f),
                center + dir * (r * if (i % 6 == 0) 1.42f else 1.38f),
                1.dp.toPx(),
            )
        }
        val glow = Brush.sweepGradient(listOf(mint, Violet, mint))
        arc(1.13f, t * 360, if (starting) 100f else 255f, glow, 2.dp.toPx())
        arc(1.13f, t * 360 + 275, 58f, glow, 1.dp.toPx())
        for (i in 1..4) {
            val a = spin + i * 1.86f
            val point = center + Offset(cos(a), sin(a)) * (r * (1.4f + i * .064f))
            drawCircle(
                Brush.radialGradient(listOf(color, Color.Transparent), point, 8.dp.toPx()),
                8.dp.toPx(),
                point,
            )
            drawCircle(Ice, 1.3.dp.toPx(), point)
        }
        val fills =
            if (active) listOf(Ice, mint, mint.copy(.86f))
            else if (darkTheme) listOf(Color(0xff313550), Color(0xff191e35), Color(0xff0f1221)) else listOf(Color(0xffdfe6f5), Color(0xffcdd8ee), Color(0xffb9c8e4))
        drawCircle(Brush.radialGradient(fills, Offset(x - r * .32f, y - r * .61f), r * 1.7f), r)
        drawCircle(glow, r, style = Stroke(1.8.dp.toPx()))
        drawCircle(Ice.copy(.12f), r * .93f, style = Stroke(1.dp.toPx()))
    }
}

@Composable
private fun Counter(
    icon: ImageVector,
    label: String,
    amount: String,
    col: Color,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier
            .shadow(8.dp, RoundedCornerShape(20.dp), clip = false)
            .clip(RoundedCornerShape(20.dp))
            .background(Panel)
            .border(1.dp, Line, RoundedCornerShape(20.dp))
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        Box(
            Modifier.size(36.dp).background(col.copy(.13f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = col, modifier = Modifier.size(18.dp))
        }
        Column {
            Text(tr(LocalLang.current, label), color = Mist, fontSize = 12.sp)
            Text(
                amount,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"),
            )
        }
    }
}

/** Format a duration in seconds as HH:MM:SS. */
fun clock(s: Long) = String.format(Locale.US, "%02d:%02d:%02d", s / 3600, (s / 60) % 60, s % 60)

/** Counter increase since [before], or -1 when unknown. */
fun delta(now: Long, before: Long) = if (now < 0 || before < 0) -1L else max(0L, now - before)

/**
 * Session traffic in one direction, corrected for loopback hops.
 *
 * Android UID counters count every interface. When sing-box dials a
 * child core (Psiphon/Aether/Tor) over 127.0.0.1, each downloaded
 * byte is received from the network, sent over loopback to sing-box
 * and received again, so the raw UID totals inflate both directions
 * and cross-count them. The loopback interface delta contains
 * exactly those local copies (one per hop, in both directions), so
 * UID delta minus loopback delta is the off-device traffic for any
 * number of hops, and is unchanged for direct profiles with no
 * local hop.
 *
 * Falls back to the raw UID delta when the loopback counter is
 * unsupported (-1 at baseline or now). Returns -1 when the UID
 * counter is unknown/reset or the loopback counter reset, so the
 * caller keeps the last known total instead of jumping. Clamps at
 * zero when unrelated device-wide loopback traffic exceeds this
 * session's UID delta.
 */
fun sessionDelta(uidNow: Long, uidBefore: Long, loNow: Long, loBefore: Long): Long {
    if (uidNow < 0 || uidBefore < 0 || uidNow < uidBefore) return -1L
    val uidDelta = uidNow - uidBefore
    if (loNow < 0 || loBefore < 0) return uidDelta
    if (loNow < loBefore) return -1L
    return max(0L, uidDelta - (loNow - loBefore))
}

/** Human-readable byte count (B/KB/MB/GB). */
fun bytes(n: Long): String {
    if (n < 0) return "—"
    val i =
        when {
            n >= 1073741824L -> 3
            n >= 1048576L -> 2
            n >= 1024L -> 1
            else -> 0
        }
    return if (i == 0) "$n B"
    else
        String.format(
            Locale.US,
            "%.1f %s",
            n.toDouble() / 1024.0.pow(i),
            listOf("B", "KB", "MB", "GB")[i],
        )
}

@Preview(showBackground = true, backgroundColor = 0xff080a14, widthDp = 393, heightDp = 760)
@Composable
private fun HomePreview() {
    MaterialTheme(colorScheme = if (darkTheme) darkColorScheme(primary = accentFor(0), onBackground = Ice) else lightColorScheme(primary = accentFor(0), onBackground = Ice)) {
        CompositionLocalProvider(LocalContentColor provides Ice) {
            Home(Profile(policy = Policy(motion = false)), Session(), false, {}, {}, {}, {})
        }
    }
}
