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
)

/** Starts/stops the tunnel service and publishes Session state. */
object Tunnel {
    val live = MutableStateFlow(Session())
    const val STOP = "com.pira.veloce.DISCONNECT"

    fun launch(c: Context) {
        if (live.value.phase != Phase.OFF) return
        ExitLocations.clearLookup()
        live.value = Session(Phase.STARTING)
        val i = Intent(c, TunnelService::class.java).setAction("com.pira.veloce.CONNECT")
        runCatching {
                if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i) else c.startService(i)
            }
            .onFailure {
                live.value = Session(problem = "Android could not start the VPN service.")
            }
    }

    fun stop(c: Context) {
        if (live.value.phase == Phase.OFF) return
        ExitLocations.clearLookup()
        c.startService(Intent(c, TunnelService::class.java).setAction(STOP))
    }

    // Switch servers without user disconnect: stop, wait for OFF, reconnect.
    fun reconnect(c: Context) {
        if (live.value.phase == Phase.OFF) {
            launch(c)
            return
        }
        stop(c)
        Thread {
                repeat(100) {
                    if (live.value.phase == Phase.OFF) {
                        launch(c)
                        return@Thread
                    }
                    Thread.sleep(100)
                }
            }
            .start()
    }
}

/** Foreground service owning the connection (file header). */
class TunnelService : VpnService(), CorePlatform {
    override val appContext: Context get() = this
    private val worker =
        ScheduledThreadPoolExecutor(1).apply {
            setExecuteExistingDelayedTasksAfterShutdownPolicy(false)
        }
    private var descriptor: ParcelFileDescriptor? = null
    private var policy = Policy()
    @Volatile private var running = false
    @Volatile private var ending = false
    @Volatile private var cancelled = false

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
        startForeground(
            23,
            builder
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
                .build(),
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == Tunnel.STOP || intent == null) {
            /*
             * Cancelling a connection still in flight (for example
             * Aether's gateway scan) is not an error: flag it and kill
             * the Aether child at once so the connect task unwinds
             * instead of waiting out the scan. The cleanup below is
             * queued behind that task on the single worker thread.
             */
            if (Tunnel.live.value.phase == Phase.STARTING) {
                cancelled = true
                AetherRuntime.cancelConnect()
            }
            finishSession()
            return START_NOT_STICKY
        }
        if (ending || running) return START_NOT_STICKY
        ExitLocations.clearLookup()
        AetherRuntime.resetConnectCancel()
        runCatching { policy = Vault.read(this).policy }
        notifyState(
            if (policy.serviceMode == "proxy") "Starting local proxy…"
            else "Starting tunnel…"
        )
        Tunnel.live.value = Session(Phase.STARTING)
        worker.execute {
            if (running || ending) return@execute
            try {
                val profile = Vault.read(this)
                val selected = checkNotNull(profile.current)
                policy = profile.policy
                val proxyMode = policy.serviceMode == "proxy"
                if (!proxyMode) check(prepare(this) == null)
                if (proxyMode) checkProxyPortFree(policy.proxyPort)
                if (policy.shareLan) checkNotNull(lanAddress(this))
                NetMonitor.start(this)
                if (ending) return@execute
                Core.onCoreStopped = { message ->
                    if (running) finishSession("Core stopped: $message")
                }
                /**
                 * Aether runs as a child process before sing-box starts:
                 * it scans for a gateway (status shows scanning, power
                 * button cancels), then sing-box dials its loopback
                 * SOCKS5. Our own UID is excluded from the VPN in
                 * openTun, so its traffic goes direct.
                 * The selected profile connects exactly as saved.
                 * A Psiphon chain exists only as a saved Psiphon
                 * profile (its direction is chosen in that profile);
                 * connecting a server or Aether profile never asks
                 * and never wraps it in an ephemeral chain.
                 */
                val effective = selected
                val partner =
                    when {
                        Psiphon.isPsiphon(effective) ->
                            profile.nodes.find {
                                it.id == Psiphon.settingsOf(effective).partnerId
                            }
                        Tor.isTor(effective) ->
                            profile.nodes.find {
                                it.id == Tor.settingsOf(effective).partnerId
                            }
                        else -> null
                    }
                /**
                 * Aether (and Psiphon, through the same child process)
                 * runs before sing-box starts: it scans for a gateway
                 * (status shows scanning, power button cancels), then
                 * sing-box dials its loopback SOCKS5. Our own UID is
                 * excluded from the VPN in openTun, so its traffic
                 * goes direct and cannot loop into its own tunnel.
                 */
                var aetherPort: Int? = null
                val needsChild =
                    Aether.isAether(effective) ||
                        (Psiphon.isPsiphon(effective) &&
                            Psiphon.settingsOf(effective).mode != "psiphon-after") ||
                        (Tor.isTor(effective) &&
                            Tor.settingsOf(effective).needsAether)
                if (needsChild) {
                    Tunnel.live.value = Session(Phase.STARTING, id = selected.id)
                    notifyState(
                        if (Psiphon.isPsiphon(effective))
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
                    aetherPort =
                        if (Tor.isTor(effective))
                            AetherRuntime.startTunnel(
                                this,
                                checkNotNull(partner) {
                                    "The other hop for this Tor chain was not found. Edit the profile and choose it again."
                                },
                                null,
                            )
                        else AetherRuntime.startTunnel(this, effective, partner)
                    if (ending) return@execute
                }
                Core.startTunnel(this, this, policy, effective, profile.nodes, aetherPort)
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
                    )
                Tunnel.live.value = connected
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
                                it.startsWith("Disconnect Aether")
                        }
                            ?: "Could not start. Check the server, VPN permission, selected apps and DNS."
                    )
            }
        }
        return START_NOT_STICKY
    }

    @Synchronized
    private fun finishSession(problem: String? = null) {
        if (ending) return
        ending = true
        ExitLocations.clearLookup()
        Tunnel.live.value = Session(Phase.STOPPING)
        worker.execute {
            runCatching { LanShare.stop() }
            runCatching { Core.stopTunnel() }
            /*
             * Kill Aether on disconnect and server switch alike; a
             * cancelled connect reports no problem.
             */
            AetherRuntime.onTunnelStopped = null
            runCatching { AetherRuntime.stopTunnel() }
            running = false
            runCatching { descriptor?.close() }
            descriptor = null
            @Suppress("DEPRECATION") stopForeground(true)
            stopSelf()
            Tunnel.live.value = Session(problem = if (cancelled) null else problem)
            worker.shutdown()
        }
    }

    override fun onRevoke() {
        if (policy.serviceMode != "proxy")
            finishSession("Android revoked VPN access.")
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
        finishSession()
        super.onDestroy()
    }

    override fun autoDetectInterfaceControl(fd: Int) {
        protect(fd)
    }

    override fun sendNotification(notification: CoreNotification) {}

    override fun cancelNotification(identifier: String, typeID: Int) {}

    private fun includeApp(builder: Builder, name: String) {
        if (name == packageName) return
        runCatching { builder.addAllowedApplication(name) }
            .onFailure { if (it !is PackageManager.NameNotFoundException) throw it }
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
                else builder.addRoute("0.0.0.0", 0)
                if (options.inet6RouteAddress.isNotEmpty())
                    options.inet6RouteAddress.forEach {
                        builder.addRoute(IpPrefix(java.net.InetAddress.getByName(it.address), it.prefix))
                    }
                else builder.addRoute("::", 0)
                options.inet4RouteExcludeAddress.forEach {
                    builder.excludeRoute(IpPrefix(java.net.InetAddress.getByName(it.address), it.prefix))
                }
                options.inet6RouteExcludeAddress.forEach {
                    builder.excludeRoute(IpPrefix(java.net.InetAddress.getByName(it.address), it.prefix))
                }
            } else {
                options.inet4RouteRange.forEach { builder.addRoute(it.address, it.prefix) }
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
                    check(selected.isNotEmpty())
                    selected.forEach { includeApp(builder, it) }
                }
                "except" -> {
                    excludeApp(builder, packageName)
                    selected.forEach { excludeApp(builder, it) }
                }
                else -> {
                    if (options.includePackage.isNotEmpty())
                        options.includePackage.forEach { includeApp(builder, it) }
                    else {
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
