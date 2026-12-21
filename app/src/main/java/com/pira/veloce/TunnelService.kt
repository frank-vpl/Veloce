// Android VpnService that owns the TUN interface and tunnel lifecycle.
package com.pira.veloce

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.TrafficStats
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.Process
import android.os.SystemClock
import com.pira.veloce.bridge.Bridge
import com.pira.veloce.bridge.Device
import java.io.File
import java.net.NetworkInterface
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject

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

enum class Phase {
    OFF,
    STARTING,
    ON,
    STOPPING,
}

data class Session(
    val phase: Phase = Phase.OFF,
    val started: Long = 0,
    val rx: Long = 0,
    val tx: Long = 0,
    val id: String = "",
    val problem: String? = null,
)

object Tunnel {
    val live = MutableStateFlow(Session())
    const val STOP = "com.pira.veloce.DISCONNECT"

    fun launch(c: Context) {
        if (live.value.phase != Phase.OFF) return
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

class TunnelService : VpnService(), Device {
    private val worker =
        ScheduledThreadPoolExecutor(1).apply {
            setExecuteExistingDelayedTasksAfterShutdownPolicy(false)
        }
    private var descriptor: ParcelFileDescriptor? = null
    private var policy = Policy()
    private var watching = false
    @Volatile private var sharedAddress: String? = null
    @Volatile private var running = false
    @Volatile private var ending = false
    private val cm by lazy { getSystemService(ConnectivityManager::class.java)!! }
    private val callback =
        object : ConnectivityManager.NetworkCallback() {
            private fun changed() {
                if (!ending)
                    runCatching {
                        worker.schedule(
                            {
                                if (running) {
                                    val shared = sharedAddress
                                    if (
                                        shared != null &&
                                            runCatching { lanAddress(this@TunnelService) }
                                                .getOrNull() != shared
                                    )
                                        finishSession(
                                            "LAN address changed. Review the network before reconnecting."
                                        )
                                    else Bridge.networkChanged()
                                }
                            },
                            350,
                            TimeUnit.MILLISECONDS,
                        )
                    }
            }

            override fun onAvailable(network: Network) = changed()

            override fun onLost(network: Network) = changed()

            override fun onLinkPropertiesChanged(network: Network, lp: LinkProperties) = changed()

            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) =
                changed()
        }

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
                    NotificationChannel(id, "VPN connection", NotificationManager.IMPORTANCE_LOW)
                )
                Notification.Builder(this, id)
            } else @Suppress("DEPRECATION") Notification.Builder(this)
        startForeground(
            23,
            builder
                .setSmallIcon(R.drawable.status)
                .setContentTitle("Veloce")
                .setContentText(message)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(open)
                .addAction(
                    Notification.Action.Builder(
                            android.R.drawable.ic_menu_close_clear_cancel,
                            "Disconnect",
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
            finishSession()
            return START_NOT_STICKY
        }
        if (ending || running) return START_NOT_STICKY
        notifyState("Starting tunnel…")
        Tunnel.live.value = Session(Phase.STARTING)
        worker.execute {
            if (running || ending) return@execute
            try {
                check(prepare(this) == null)
                val profile = Vault.read(this)
                val selected = checkNotNull(profile.current)
                policy = profile.policy
                val home = File(noBackupFilesDir, "box").apply { mkdirs() }
                val rules = buildList {
                    if (policy.iran == "auto" || policy.iran == "custom" && policy.geoIp)
                        add("geoip-ir.srs")
                    if (policy.iran == "auto" || policy.iran == "custom" && policy.geoSite)
                        add("geosite-ir.srs")
                }
                for (file in rules) {
                    assets.open(file).use { input ->
                        File(home, file).outputStream().use { output -> input.copyTo(output) }
                    }
                }
                val request =
                    NetworkRequest.Builder()
                        .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                        .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                        .build()
                cm.registerNetworkCallback(request, callback)
                watching = true
                if (ending) return@execute
                val runtimePolicy = policy.json()
                if (policy.shareLan) {
                    sharedAddress = checkNotNull(lanAddress(this))
                    runtimePolicy.put("LANAddress", sharedAddress)
                }
                Bridge.start(this, home.absolutePath, selected.outbound, runtimePolicy.toString())
                running = true
                check(descriptor != null)
                if (ending) return@execute
                val uid = Process.myUid()
                Tunnel.live.value =
                    Session(
                        Phase.ON,
                        SystemClock.elapsedRealtime(),
                        TrafficStats.getUidRxBytes(uid),
                        TrafficStats.getUidTxBytes(uid),
                        selected.id,
                    )
                notifyState("VPN tunnel active")
            } catch (_: Throwable) {
                finishSession(
                    "Could not start. Check the server, VPN permission, selected apps and DNS."
                )
            }
        }
        return START_NOT_STICKY
    }

    @Synchronized
    private fun finishSession(problem: String? = null) {
        if (ending) return
        ending = true
        Tunnel.live.value = Session(Phase.STOPPING)
        worker.execute {
            if (watching) runCatching { cm.unregisterNetworkCallback(callback) }
            runCatching { Bridge.stop() }
            running = false
            runCatching { descriptor?.close() }
            descriptor = null
            @Suppress("DEPRECATION") stopForeground(true)
            stopSelf()
            Tunnel.live.value = Session(problem = problem)
            worker.shutdown()
        }
    }

    override fun onRevoke() {
        finishSession("Android revoked VPN access.")
    }

    override fun onDestroy() {
        finishSession()
        super.onDestroy()
    }

    override fun shield(fd: Int): Boolean = protect(fd)

    @Synchronized
    override fun establish(): Int =
        runCatching {
                check(!ending && descriptor == null && prepare(this) == null)
                val b =
                    Builder()
                        .setSession("Veloce")
                        .setMtu(policy.mtu)
                        .addAddress("172.19.0.1", 30)
                        .addAddress("fdfe:dcba:9876::1", 126)
                        .addDnsServer("172.19.0.2")
                        .addRoute("0.0.0.0", 0)
                        .addRoute("::", 0)
                if (Build.VERSION.SDK_INT >= 29) b.setMetered(false)
                val selected = policy.packages - packageName
                if (policy.mode == "only") {
                    check(selected.isNotEmpty())
                    selected.forEach { b.addAllowedApplication(it) }
                } else {
                    b.addDisallowedApplication(packageName)
                    if (policy.mode == "except") selected.forEach { b.addDisallowedApplication(it) }
                }
                val fd = checkNotNull(b.establish())
                descriptor = fd
                fd.fd
            }
            .getOrDefault(-1)

    @Suppress("DEPRECATION")
    override fun networks(): String =
        runCatching {
                val active = cm.activeNetwork
                val links =
                    cm.allNetworks.mapNotNull { n ->
                        runCatching snapshot@{
                                val caps = cm.getNetworkCapabilities(n) ?: return@snapshot null
                                if (
                                    !caps.hasCapability(
                                        NetworkCapabilities.NET_CAPABILITY_INTERNET
                                    ) ||
                                        !caps.hasCapability(
                                            NetworkCapabilities.NET_CAPABILITY_NOT_VPN
                                        )
                                )
                                    return@snapshot null
                                val lp = cm.getLinkProperties(n) ?: return@snapshot null
                                val name = lp.interfaceName ?: return@snapshot null
                                val iface = NetworkInterface.getByName(name) ?: return@snapshot null
                                val wifi = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                                val transport =
                                    when {
                                        wifi -> "wifi"
                                        caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ->
                                            "cell"
                                        caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ->
                                            "ethernet"
                                        else -> "other"
                                    }
                                val rank =
                                    (if (n == active) 8 else 0) +
                                        (if (
                                            caps.hasCapability(
                                                NetworkCapabilities.NET_CAPABILITY_VALIDATED
                                            )
                                        )
                                            4
                                        else 0) +
                                        (if (wifi) 2 else if (transport == "ethernet") 3 else 0)
                                val j =
                                    JSONObject()
                                        .put("Index", iface.index)
                                        .put("Name", name)
                                        .put("MTU", runCatching { iface.mtu }.getOrDefault(1500))
                                        .put(
                                            "Metered",
                                            !caps.hasCapability(
                                                NetworkCapabilities.NET_CAPABILITY_NOT_METERED
                                            ),
                                        )
                                        .put("Transport", transport)
                                        .put(
                                            "Addresses",
                                            JSONArray(
                                                lp.linkAddresses.map {
                                                    it.address.hostAddress
                                                        .orEmpty()
                                                        .substringBefore('%') +
                                                        "/" +
                                                        it.prefixLength
                                                }
                                            ),
                                        )
                                        .put(
                                            "DNS",
                                            JSONArray(
                                                lp.dnsServers.mapNotNull {
                                                    it.hostAddress?.substringBefore('%')
                                                }
                                            ),
                                        )
                                        .put(
                                            "Gateway",
                                            JSONArray(
                                                lp.routes
                                                    .filter { it.isDefaultRoute }
                                                    .mapNotNull {
                                                        it.gateway
                                                            ?.hostAddress
                                                            ?.substringBefore('%')
                                                    }
                                            ),
                                        )
                                rank to j
                            }
                            .getOrNull()
                    }
                JSONArray(links.sortedByDescending { it.first }.map { it.second }).toString()
            }
            .getOrDefault("[]")
}
