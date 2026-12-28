/**
 * Android service that owns the connection lifecycle. In VPN mode
 * it is the VpnService TUN owner; in Proxy mode the same foreground
 * service runs the core with the TUN off and only the local
 * SOCKS/HTTP mixed inbound on the user's port — no VpnService
 * interface is established and no VPN permission is needed.
 */
package com.pira.veloce

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.TrafficStats
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.content.pm.PackageManager
import android.net.IpPrefix
import com.hiddify.core.DNSModeDisabled
import com.hiddify.core.Notification as CoreNotification
import com.hiddify.core.TunOptions
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.MutableStateFlow

/** The device LAN IPv4 address, for LAN sharing; null if none. */
@Suppress("DEPRECATION")
fun lanAddress(c: Context): String? {
    val cm = c.getSystemService(ConnectivityManager::class.java) ?: return null
    return cm.allNetworks
        .asSequence()
        .mapNotNull { n ->
            val caps = cm.getNetworkCapabilities(n) ?: return@mapNotNull null
            if (
                !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN) ||
                    !(caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                        caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))
            )
                return@mapNotNull null
            cm.getLinkProperties(n)
                ?.linkAddresses
                ?.map { it.address }
                ?.firstOrNull { it is java.net.Inet4Address && it.isSiteLocalAddress }
                ?.hostAddress
        }
        .firstOrNull()
}

/** Connection lifecycle phase shown across the app. */
enum class Phase {
    OFF,
    STARTING,
    ON,
    STOPPING,
}

/** Live connection state: phase, counters, exit location. */
data class Session(
    val phase: Phase = Phase.OFF,
    val started: Long = 0,
    val rx: Long = 0,
    val tx: Long = 0,
    val id: String = "",
    val problem: String? = null,
    /**
     * Exit location of this connection, filled in once by the
     * service-level lookup (ExitLocations.startFor) and kept for
     * the whole session: Tunnel.live outlives every screen, so
     * the flag survives tab switches, the server list and
     * background/foreground without refetching. Every new Session
     * (STARTING/STOPPING/OFF, and each fresh ON) starts without
     * one, so disconnect and server/profile/chain/mode changes
     * (which reconnect) clear it automatically.
     */
    val exit: ExitLocation? = null,
    val vpn: Boolean = true,
    /**
     * Loopback ("lo") interface counters at session start, paired
     * with [rx]/[tx]. Home subtracts their delta from the UID
     * delta so traffic between sing-box and child cores over
     * 127.0.0.1 is not counted as internet upload/download.
     * -1 when the platform does not report them.
     */
    val loRx: Long = -1,
    val loTx: Long = -1,
)

/** Starts/stops the tunnel service and publishes Session state. */
object Tunnel {
    val live = MutableStateFlow(Session())
    const val STOP = "com.pira.veloce.DISCONNECT"

    const val CONNECT = "com.pira.veloce.CONNECT"
    const val RECONNECT = "com.pira.veloce.RECONNECT"

    @Synchronized
    fun launch(c: Context) {
        if (live.value.phase != Phase.OFF) return
        ExitLocations.clearLookup()
        live.value = Session(Phase.STARTING)
        QuickToggle.refresh(c)
        val i = Intent(c, TunnelService::class.java).setAction(CONNECT)
        runCatching {
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i) else c.startService(i)
        }.onFailure {
            TunnelLogs.event("error", "Android could not start the VPN service.")
            live.value = Session(problem = "Android could not start the VPN service.")
            QuickToggle.refresh(c)
        }
    }

    @Synchronized
    fun stop(c: Context) {
        val previous = live.value
        if (previous.phase == Phase.OFF || previous.phase == Phase.STOPPING) return
        ExitLocations.clearLookup()
        /*
         * Publish STOPPING before asking the service to stop, so
         * every surface that reads the phase right after the tap
         * (the Quick Settings tile, the home widget, Home itself)
         * already shows the disconnect instead of the stale ON
         * state. The service publishes the same phase again in
         * finishSession() and then OFF when teardown completes.
         */
        live.value =
            previous.copy(phase = Phase.STOPPING, exit = null)
        QuickToggle.refresh(c)
        runCatching { c.startService(Intent(c, TunnelService::class.java).setAction(STOP)) }
            .onFailure {
                TunnelLogs.event("error", "Android rejected the disconnect request.")
                if (live.value.phase == Phase.STOPPING) {
                    live.value = previous
                    QuickToggle.refresh(c)
                }
            }
    }

    // Reconnect on the existing foreground service, without racing stopSelf/onDestroy.
    @Synchronized
    fun reconnect(c: Context) {
        if (live.value.phase !in listOf(Phase.ON, Phase.STARTING)) return
        runCatching { c.startService(Intent(c, TunnelService::class.java).setAction(RECONNECT)) }
            .onFailure { TunnelLogs.event("error", "Android rejected the reconnect request.") }
    }

}

/** Foreground service owning the connection (file header). */
class TunnelService : VpnService(), CorePlatform {
    override val appContext: Context get() = this
    private val worker =
        ScheduledThreadPoolExecutor(1).apply {
            setExecuteExistingDelayedTasksAfterShutdownPolicy(false)
            removeOnCancelPolicy = true
        }
    @Volatile private var descriptor: ParcelFileDescriptor? = null
    private var policy = Policy()
    @Volatile private var running = false
    @Volatile private var ending = false
    @Volatile private var cancelled = false
    @Volatile private var connecting = false
    @Volatile private var destroyed = false
    @Volatile private var restartRequested = false
    @Volatile private var foreground = false
    @Volatile private var startId = 0
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var attempt = 0L
    private var protectionWarning = false

    private fun notifyState(message: String) {
        val mgr = getSystemService(NotificationManager::class.java)!!
        val id = "connection"
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), flags)
        val stop =
            PendingIntent.getService(
                this,
                1,
                Intent(this, TunnelService::class.java).setAction(Tunnel.STOP),
                flags,
            )
        val builder =
            if (Build.VERSION.SDK_INT >= 26) {
                mgr.createNotificationChannel(
                    NotificationChannel(
                        id,
                        tr(policy.language, "VPN connection"),
                        NotificationManager.IMPORTANCE_LOW,
                    )
                )
                Notification.Builder(this, id)
            } else @Suppress("DEPRECATION") Notification.Builder(this)
        if (Build.VERSION.SDK_INT >= 31)
            builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        val notification = builder
                .setSmallIcon(R.drawable.status)
                .setContentTitle(tr(policy.language, "Veloce"))
                .setContentText(trMessage(policy.language, message))
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(open)
                .addAction(
                    Notification.Action.Builder(
                            android.R.drawable.ic_menu_close_clear_cancel,
                            tr(policy.language, "Disconnect"),
                            stop,
                        )
                        .build()
                )
                .setVisibility(Notification.VISIBILITY_PRIVATE)
                .build()
        if (!foreground) {
            startForeground(23, notification)
            foreground = true
        } else mgr.notify(23, notification)
    }

    override fun onCreate() {
        super.onCreate()
        GpsSpoofing.attachService(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        this.startId = startId
        when (intent?.action) {
            Tunnel.STOP, null -> {
                restartRequested = false
                cancelStartup()
                finishSession()
            }
            Tunnel.RECONNECT -> {
                if (!ending && (connecting || running)) {
                    restartRequested = true
                    cancelStartup()
                    finishSession()
                }
            }
            Tunnel.CONNECT -> {
                if (ending && !destroyed) restartRequested = true
                else if (!running && !connecting) beginConnection()
            }
        }
        // Never silently restart after revocation, force-stop or process death.
        return START_NOT_STICKY
    }

    private fun cancelStartup() {
        if (connecting) {
            cancelled = true
            AetherRuntime.cancelConnect()
        }
    }

    @Synchronized
    private fun beginConnection() {
        if (destroyed || ending || connecting || running) return
        val token = ++attempt
        connecting = true
        cancelled = false
        protectionWarning = false
        ExitLocations.clearLookup()
        AetherRuntime.resetConnectCancel()
        Tunnel.live.value = Session(Phase.STARTING)
        QuickToggle.refresh(this)
        // Android requires the foreground promotion promptly, before any
        // Keystore, profile parsing, native loading or connectivity waits.
        try {
            notifyState("Starting tunnel…")
        } catch (e: Exception) {
            TunnelLogs.event("error", "Foreground start failed: " + e.javaClass.simpleName)
            finishSession("Android could not start the VPN service.")
            return
        }
        worker.execute {
            if (ending) return@execute
            try {
                val profile = Vault.read(this)
                val selected = checkNotNull(profile.current)
                policy = profile.policy
                TunnelLogs.begin(policy.logLevel)
                TunnelLogs.event("info", "Starting connection")
                val proxyMode = policy.serviceMode == "proxy"
                notifyState(if (proxyMode) "Starting local proxy…" else "Starting tunnel…")
                if (!proxyMode) check(prepare(this) == null)
                if (proxyMode) checkProxyPortFree(policy.proxyPort)
                if (policy.shareLan) checkNotNull(lanAddress(this))
                NetMonitor.start(this)
                if (ending) return@execute
                Core.onCoreStopped = { message ->
                    if (token == attempt && !ending) {
                        TunnelLogs.event("error", "Core stopped: $message")
                        finishSession("Core stopped. See the connection logs.")
                    }
                }
                /**
                 * Aether runs as a child process before sing-box starts:
                 * it scans for a gateway (status shows scanning, power
                 * button cancels), then sing-box dials its loopback
                 * SOCKS5. Our own UID is excluded from the VPN in
                 * openTun, so its traffic goes direct.
                 * The selected profile connects exactly as saved.
                 * A chain exists only as saved in the profile (its
                 * direction is chosen there, default alone);
                 * connecting never asks and never wraps a config in
                 * an ephemeral chain.
                 */
                val effective = selected
                val partner =
                    profile.nodes.find { it.id == Chain.partnerIdOf(effective) }
                val plan = Chain.plan(effective, partner)
                /**
                 * Aether (and Psiphon, through the same child process)
                 * normally runs before sing-box starts: it scans for
                 * a gateway (status shows scanning, power button
                 * cancels), then sing-box dials its loopback SOCKS5.
                 * Our own UID is excluded from the VPN in openTun, so
                 * its traffic goes direct and cannot loop into its
                 * own tunnel.
                 *
                 * The one reversed order is an Aether exit after
                 * another hop: sing-box starts first and opens the
                 * loopback chain inbound, then the Aether child
                 * dials its gateway through that first hop with
                 * --upstream. The selector exit port is reserved
                 * before the core starts, so the config already
                 * points at the child that is about to listen.
                 */
                var aetherPort: Int? = null
                var upstreamPort: Int? = null
                fun startChild(bindPort: Int? = null): Int {
                    Tunnel.live.value = Session(Phase.STARTING, id = selected.id)
                    QuickToggle.refresh(this)
                    notifyState(
                        if (plan.child == ChainChild.PSIPHON ||
                            plan.child == ChainChild.PSIPHON_AETHER
                        )
                            "Psiphon is connecting…"
                        else "Aether is scanning for a gateway…"
                    )
                    AetherRuntime.onTunnelStopped = { log ->
                        if (!ending)
                            finishSession(
                                if (log.isEmpty())
                                    "Aether stopped during startup. Check the network and profile settings."
                                else "Aether stopped during startup: $log"
                            )
                    }
                    return when (plan.child) {
                        ChainChild.AETHER -> {
                            val aetherNode =
                                when {
                                    Aether.isAether(effective) -> effective
                                    partner != null && Aether.isAether(partner) ->
                                        partner
                                    else ->
                                        error(
                                            "The other config for this chain was not found. Edit the profile and choose it again."
                                        )
                                }
                            AetherRuntime.startTunnel(
                                this, aetherNode, null,
                                upstreamPort = upstreamPort,
                                bindPort = bindPort,
                            )
                        }
                        ChainChild.PSIPHON -> {
                            val psiphonNode =
                                when {
                                    Psiphon.isPsiphon(effective) -> effective
                                    partner != null &&
                                        Psiphon.isPsiphon(partner) -> partner
                                    else ->
                                        error(
                                            "The other config for this chain was not found. Edit the profile and choose it again."
                                        )
                                }
                            AetherRuntime.startTunnel(
                                this, psiphonNode, null, bindPort = bindPort,
                                /*
                                 * A Psiphon partner hop runs Psiphon
                                 * alone for this chain, whatever chain
                                 * its own profile carries; the selected
                                 * Psiphon profile keeps its saved mode.
                                 */
                                psiphonSettings =
                                    if (psiphonNode.id == effective.id) null
                                    else Chain.psiphonPartnerSettings(psiphonNode),
                            )
                        }
                        ChainChild.PSIPHON_AETHER -> {
                            if (Psiphon.isPsiphon(effective))
                                AetherRuntime.startTunnel(
                                    this, effective, partner,
                                    bindPort = bindPort,
                                )
                            else {
                                // Aether chained with a Psiphon
                                // profile: synthesise the Psiphon
                                // direction; the saved Psiphon
                                // profile itself stays alone.
                                val psiphonNode =
                                    checkNotNull(partner) {
                                        "The other config for this chain was not found. Edit the profile and choose it again."
                                    }
                                val settings =
                                    Psiphon.settingsOf(psiphonNode).copy(
                                        mode =
                                            if (Chain.of(effective).mode ==
                                                "after"
                                            )
                                                "aether-after"
                                            else "psiphon-aether",
                                        partnerId = effective.id,
                                        partnerName = effective.name,
                                    )
                                AetherRuntime.startTunnel(
                                    this, psiphonNode, effective,
                                    bindPort = bindPort,
                                    psiphonSettings = settings,
                                )
                            }
                        }
                        ChainChild.NONE ->
                            error("No chain child to start")
                    }
                }
                if (plan.child != ChainChild.NONE && !plan.upstream) {
                    aetherPort = startChild()
                    if (ending) return@execute
                }
                if (plan.upstream) {
                    upstreamPort = AetherRuntime.freePort()
                    aetherPort = AetherRuntime.freePort()
                }
                Core.startTunnel(
                    this, this, policy, effective, profile.nodes,
                    aetherPort, upstreamPort,
                ) {
                    !ending && !destroyed
                }
                if (plan.upstream) {
                    // Core first (chain inbound open), child second;
                    // ON is only published after both are ready.
                    startChild(bindPort = aetherPort)
                    if (ending) return@execute
                }
                // Do not publish ON simply because native Start returned:
                // wait for both the OS descriptor and the local core port.
                val deadline = SystemClock.elapsedRealtime() + 30_000L
                val port = if (proxyMode) policy.proxyPort else 12334
                var ready = false
                while (!ending && SystemClock.elapsedRealtime() < deadline) {
                    if ((proxyMode || descriptor != null) && runCatching {
                        java.net.Socket().use { socket ->
                            socket.connect(java.net.InetSocketAddress("127.0.0.1", port), 150)
                        }
                        true
                    }.getOrDefault(false)) {
                        ready = true
                        break
                    }
                    Thread.sleep(100)
                }
                if (ending) return@execute
                check(ready) { "Core did not establish its local tunnel in time" }
                Core.selectConnected(effective)
                if (ending) return@execute
                Core.inspectDns(this, policy)
                running = true
                if (policy.shareLan) {
                    /*
                     * App-owned LAN forwarder in front of the mixed
                     * inbound (custom proxy port in Proxy mode).
                     */
                    try {
                        LanShare.start(
                            policy,
                            if (proxyMode) policy.proxyPort else 12334,
                            lanAddress(this),
                        )
                    } catch (e: Exception) {
                        throw IllegalStateException(
                            "LAN sharing port " + policy.lanPort +
                                " could not be opened. Choose another port in Routing."
                        )
                    }
                }
                // Proxy mode has no TUN descriptor by design.
                if (!proxyMode) check(descriptor != null)
                if (ending) return@execute
                val uid = Process.myUid()
                val connected =
                    Session(
                        Phase.ON,
                        SystemClock.elapsedRealtime(),
                        TrafficStats.getUidRxBytes(uid),
                        TrafficStats.getUidTxBytes(uid),
                        selected.id,
                        vpn = !proxyMode,
                        loRx = TrafficStats.getRxBytes("lo"),
                        loTx = TrafficStats.getTxBytes("lo"),
                    )
                synchronized(this) {
                    if (ending || destroyed || token != attempt) return@execute
                    connecting = false
                    Tunnel.live.value = connected
                    QuickToggle.refresh(this)
                }
                GpsSpoofing.requestRefresh()
                TunnelLogs.event("info", "Tunnel ready")
                /*
                 * Once per connection, from the service (not the
                 * Home screen): first try 2s after connecting,
                 * up to 5 tries through the mixed inbound (the
                 * custom port in Proxy mode, 12334 in VPN mode).
                 */
                ExitLocations.startFor(
                    connected,
                    if (proxyMode) policy.proxyPort else 12334,
                )
                notifyState(
                    if (proxyMode) "Local proxy active" else "VPN tunnel active"
                )
            } catch (_: AetherCancelled) {
                // User cancelled while connecting: no error message.
                if (!ending) finishSession()
            } catch (e: Throwable) {
                if (!cancelled) TunnelLogs.event("error", "Startup failed: " + (e.message ?: e.javaClass.simpleName))
                if (cancelled) {
                    if (!ending) finishSession()
                } else
                    finishSession(
                        e.message?.takeIf {
                            it.startsWith("Proxy port") ||
                                it.startsWith("LAN sharing port") ||
                                it.startsWith("Aether") ||
                                it.startsWith("Invalid Aether") ||
                                it.startsWith("Bundled Aether") ||
                                it.startsWith("Disconnect Aether") ||
                                it.startsWith("The other config") ||
                                it.startsWith("Aether after another config")
                        }
                            ?: "Could not start. Check the server, VPN permission, selected apps and DNS."
                    )
            }
        }
    }

    @Synchronized
    private fun finishSession(problem: String? = null) {
        if (ending) return
        ending = true
        ExitLocations.clearLookup()
        Tunnel.live.value = Session(Phase.STOPPING)
        QuickToggle.refresh(this)
        GpsSpoofing.requestRefresh()
        // All native teardown is performed on the same executor as startup.
        worker.execute {
            try {
                runCatching { LanShare.stop() }
                Core.onCoreStopped = null
                runCatching { Core.stopTunnel() }
                AetherRuntime.onTunnelStopped = null
                runCatching { AetherRuntime.stopTunnel() }
                runCatching { descriptor?.close() }
                descriptor = null
                NetMonitor.stop(this)
                TunnelLogs.event(if (problem != null && !cancelled) "error" else "info",
                    if (cancelled) "Connection cancelled" else problem ?: "Disconnected")
            } finally {
                running = false
                connecting = false
                main.post {
                    synchronized(this) {
                        ending = false
                        if (restartRequested && !destroyed) {
                            restartRequested = false
                            beginConnection()
                        } else {
                            @Suppress("DEPRECATION")
                            stopForeground(true)
                            foreground = false
                            Tunnel.live.value = Session(problem = if (cancelled) null else problem)
                            QuickToggle.refresh(this)
                            // onDestroy shuts the worker down; a pending new CONNECT
                            // can still be handled on this service before destruction.
                            if (!destroyed) stopSelfResult(startId)
                        }
                    }
                }
            }
        }
    }

    override fun onRevoke() {
        restartRequested = false
        if (policy.serviceMode != "proxy") {
            if (connecting) AetherRuntime.cancelConnect()
            finishSession("Android revoked VPN access.")
        }
    }

    /**
     * Fail before starting the core when another app already holds
     * the chosen local proxy port, with a message that says so
     * instead of a generic start failure.
     */
    private fun checkProxyPortFree(port: Int) {
        runCatching {
                java.net.ServerSocket(
                        port,
                        1,
                        java.net.InetAddress.getByName("127.0.0.1"),
                    )
                    .close()
            }
            .onFailure {
                error(
                    "Proxy port $port is already in use. Choose another port in Settings."
                )
            }
    }

    override fun onDestroy() {
        GpsSpoofing.detachService(this)
        destroyed = true
        restartRequested = false
        if (connecting || running || ending) {
            cancelStartup()
            finishSession("Android ended the VPN service.")
        }
        worker.shutdown()
        super.onDestroy()
    }

    override fun autoDetectInterfaceControl(fd: Int) {
        if (policy.serviceMode != "proxy" && !protect(fd) && !protectionWarning) {
            protectionWarning = true
            TunnelLogs.event("warn", "Android refused socket protection; app UID is excluded from the VPN.")
        }
    }

    override fun sendNotification(notification: CoreNotification) {}

    override fun cancelNotification(identifier: String, typeID: Int) {}

    private fun includeApp(builder: Builder, name: String): Boolean {
        if (name == packageName) return false
        return try {
            builder.addAllowedApplication(name)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }

    private fun excludeApp(builder: Builder, name: String) {
        runCatching { builder.addDisallowedApplication(name) }
            .onFailure { if (it !is PackageManager.NameNotFoundException) throw it }
    }

    @Synchronized
    override fun openTun(options: TunOptions): Int {
        check(policy.serviceMode != "proxy") { "proxy mode has no TUN" }
        check(!ending && prepare(this) == null) { "android: missing vpn permission" }
        val builder = Builder().setSession("Veloce").setMtu(options.mtu)
        if (Build.VERSION.SDK_INT >= 29) builder.setMetered(false)
        for (address in options.inet4Address) builder.addAddress(address.address, address.prefix)
        for (address in options.inet6Address) builder.addAddress(address.address, address.prefix)
        if (options.autoRoute) {
            if (options.dnsMode != DNSModeDisabled)
                options.dnsServerAddress.forEach { builder.addDnsServer(it) }
            if (Build.VERSION.SDK_INT >= 33) {
                if (options.inet4RouteAddress.isNotEmpty())
                    options.inet4RouteAddress.forEach {
                        builder.addRoute(IpPrefix(java.net.InetAddress.getByName(it.address), it.prefix))
                    }
                else if (options.inet4Address.isNotEmpty()) builder.addRoute("0.0.0.0", 0)
                if (options.inet6RouteAddress.isNotEmpty())
                    options.inet6RouteAddress.forEach {
                        builder.addRoute(IpPrefix(java.net.InetAddress.getByName(it.address), it.prefix))
                    }
                else if (options.inet6Address.isNotEmpty()) builder.addRoute("::", 0)
                options.inet4RouteExcludeAddress.forEach {
                    builder.excludeRoute(IpPrefix(java.net.InetAddress.getByName(it.address), it.prefix))
                }
                options.inet6RouteExcludeAddress.forEach {
                    builder.excludeRoute(IpPrefix(java.net.InetAddress.getByName(it.address), it.prefix))
                }
            } else {
                if (options.inet4Address.isNotEmpty())
                    options.inet4RouteRange.forEach { builder.addRoute(it.address, it.prefix) }
                if (options.inet6Address.isNotEmpty())
                    options.inet6RouteRange.forEach { builder.addRoute(it.address, it.prefix) }
            }
            /**
             * Anti-loop: our own app (and therefore the Aether child
             * process, which shares our UID) never enters the VPN —
             * excluded explicitly below, and simply not allowed in
             * "only" mode — so Aether's gateway traffic goes direct.
             */
            val selected = policy.packages - packageName
            when (policy.mode) {
                "only" -> {
                    check(selected.count { includeApp(builder, it) } > 0) {
                        "No selected apps are installed."
                    }
                }
                "except" -> {
                    excludeApp(builder, packageName)
                    selected.forEach { excludeApp(builder, it) }
                }
                else -> {
                    if (options.includePackage.isNotEmpty()) {
                        check(options.includePackage.count { includeApp(builder, it) } > 0) {
                            "No selected apps are installed."
                        }
                    } else {
                        options.excludePackage.forEach { excludeApp(builder, it) }
                        excludeApp(builder, packageName)
                    }
                }
            }
        }
        val fd = checkNotNull(builder.establish()) { "android: vpn not prepared or revoked" }
        descriptor?.close()
        descriptor = fd
        return fd.fd
    }
}
