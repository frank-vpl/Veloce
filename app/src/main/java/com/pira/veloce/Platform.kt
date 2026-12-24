/**
 * Platform interface for the Hiddify (x-ray, sing-box) core, adapted
 * from hiddify-app (GPL-3.0): network monitoring, local DNS and
 * the callbacks the core makes into Android.
 */
package com.pira.veloce

import android.content.Context
import android.net.ConnectivityManager
import android.net.DnsResolver
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.os.CancellationSignal
import android.os.Process
import android.system.ErrnoException
import android.system.OsConstants
import com.hiddify.core.AutoRedirectHandlerRef
import com.hiddify.core.AutoRedirectSession
import com.hiddify.core.BridgeOptions
import com.hiddify.core.BridgeSession
import com.hiddify.core.ConnectionOwner
import com.hiddify.core.InterfaceTypeCellular
import com.hiddify.core.InterfaceTypeEthernet
import com.hiddify.core.InterfaceTypeOther
import com.hiddify.core.InterfaceTypeWIFI
import com.hiddify.core.InterfaceUpdateListenerRef
import com.hiddify.core.LocalDNSExchangeResult
import com.hiddify.core.LocalDNSLookupResult
import com.hiddify.core.LocalDNSTransport
import com.hiddify.core.NeighborUpdateListenerRef
import com.hiddify.core.PlatformInterface
import com.hiddify.core.PlatformUser
import com.hiddify.core.ShellSession
import com.hiddify.core.WIFIState
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.UnknownHostException
import java.security.KeyStore
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.suspendCancellableCoroutine
import com.hiddify.core.NetworkInterface as CoreNetworkInterface

/** Tracks the default network for the core. */
object NetMonitor {
    /**
     * Ported from hiddify-app DefaultNetworkListener/DefaultNetworkMonitor:
     * track THE default network (best-matching / requestNetwork), not any
     * internet network, on its own handler thread.
     */
    @Volatile var defaultNetwork: Network? = null
    @Volatile private var listener: InterfaceUpdateListenerRef? = null
    @Volatile private var callback: ConnectivityManager.NetworkCallback? = null
    private val handler by lazy {
        android.os.Handler(android.os.HandlerThread("DefaultNetworkListener").apply { start() }.looper)
    }

    fun start(c: Context) {
        val cm = c.getSystemService(ConnectivityManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= 23) defaultNetwork = cm.activeNetwork
        if (callback != null) return
        val cb =
            object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    defaultNetwork = network
                    push(c, network)
                }

                override fun onCapabilitiesChanged(
                    network: Network,
                    caps: NetworkCapabilities,
                ) {
                    if (defaultNetwork == network) push(c, network)
                }

                override fun onLost(network: Network) {
                    if (defaultNetwork == network) {
                        defaultNetwork = null
                        push(c, null)
                    }
                }
            }
        callback = cb
        val request =
            NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_RESTRICTED)
                .build()
        runCatching {
            when {
                Build.VERSION.SDK_INT >= 31 ->
                    cm.registerBestMatchingNetworkCallback(request, cb, handler)
                Build.VERSION.SDK_INT >= 28 -> cm.requestNetwork(request, cb, handler)
                Build.VERSION.SDK_INT >= 26 -> cm.registerDefaultNetworkCallback(cb, handler)
                else -> cm.registerDefaultNetworkCallback(cb)
            }
        }
    }

    fun setListener(c: Context, value: InterfaceUpdateListenerRef?) {
        val previous = listener
        listener = value
        if (previous !== value) runCatching { previous?.close() }
        push(c, defaultNetwork)
    }

    private fun push(c: Context, network: Network?) {
        val target = listener ?: return
        runCatching {
            if (network == null) {
                target.updateDefaultInterface("", -1, false, false)
                return
            }
            val cm = c.getSystemService(ConnectivityManager::class.java) ?: return
            val name = cm.getLinkProperties(network)?.interfaceName ?: return
            repeat(10) {
                val index = NetworkInterface.getByName(name)?.index
                if (index != null) {
                    target.updateDefaultInterface(name, index, false, false)
                    return
                }
                Thread.sleep(100)
            }
        }
    }
}

/** Resolves DNS through Android for the core. */
object LocalResolver : LocalDNSTransport {
    override fun raw(): Boolean = Build.VERSION.SDK_INT >= 29

    override suspend fun exchange(message: ByteArray): LocalDNSExchangeResult {
        check(Build.VERSION.SDK_INT >= 29) { "raw DNS exchange needs Android 10" }
        val network = NetMonitor.defaultNetwork ?: error("no default network")
        return query(
            onAnswer = { answer: ByteArray, rcode -> LocalDNSExchangeResult(answer, rcode, 0) },
            onErrno = { errno -> LocalDNSExchangeResult(ByteArray(0), 0, errno) },
        ) { signal, callback ->
            DnsResolver.getInstance()
                .rawQuery(
                    network,
                    message,
                    DnsResolver.FLAG_NO_RETRY,
                    Dispatchers.IO.asExecutor(),
                    signal,
                    callback,
                )
        }
    }

    override suspend fun lookup(network: String, domain: String): LocalDNSLookupResult {
        val net = NetMonitor.defaultNetwork ?: error("no default network")
        if (Build.VERSION.SDK_INT < 29) {
            val answer =
                try {
                    net.getAllByName(domain)
                } catch (_: UnknownHostException) {
                    return LocalDNSLookupResult(emptyList(), 3, 0)
                }
            return LocalDNSLookupResult(answer.mapNotNull { it.hostAddress }, 0, 0)
        }
        val type =
            when {
                network.endsWith("4") -> DnsResolver.TYPE_A
                network.endsWith("6") -> DnsResolver.TYPE_AAAA
                else -> null
            }
        return query(
            onAnswer = { answer: Collection<InetAddress>, rcode ->
                LocalDNSLookupResult(answer.mapNotNull { it.hostAddress }, rcode, 0)
            },
            onErrno = { errno -> LocalDNSLookupResult(emptyList(), 0, errno) },
        ) { signal, callback ->
            if (type != null)
                DnsResolver.getInstance()
                    .query(
                        net,
                        domain,
                        type,
                        DnsResolver.FLAG_NO_RETRY,
                        Dispatchers.IO.asExecutor(),
                        signal,
                        callback,
                    )
            else
                DnsResolver.getInstance()
                    .query(
                        net,
                        domain,
                        DnsResolver.FLAG_NO_RETRY,
                        Dispatchers.IO.asExecutor(),
                        signal,
                        callback,
                    )
        }
    }

    private suspend fun <T : Any, R> query(
        onAnswer: (T, Int) -> R,
        onErrno: (Int) -> R,
        start: (CancellationSignal, DnsResolver.Callback<T>) -> Unit,
    ): R = suspendCancellableCoroutine { continuation ->
        val signal = CancellationSignal()
        continuation.invokeOnCancellation { signal.cancel() }
        start(signal, callback(continuation, onAnswer, onErrno))
    }

    private fun <T : Any, R> callback(
        continuation: CancellableContinuation<R>,
        onAnswer: (T, Int) -> R,
        onErrno: (Int) -> R,
    ) =
        object : DnsResolver.Callback<T> {
            override fun onAnswer(answer: T, rcode: Int) {
                continuation.resume(onAnswer(answer, rcode))
            }

            override fun onError(error: DnsResolver.DnsException) {
                val cause = error.cause
                if (cause is ErrnoException) continuation.resume(onErrno(cause.errno))
                else continuation.resumeWithException(error)
            }
        }
}

/** Callbacks the core needs from Android (see TunnelService). */
interface CorePlatform : PlatformInterface {
    val appContext: Context

    override fun usePlatformAutoDetectInterfaceControl(): Boolean = true

    override fun findConnectionOwner(
        ipProtocol: Int,
        sourceAddress: String,
        sourcePort: Int,
        destinationAddress: String,
        destinationPort: Int,
    ): ConnectionOwner {
        val cm = appContext.getSystemService(ConnectivityManager::class.java)
        val uid =
            if (Build.VERSION.SDK_INT >= 29 && cm != null)
                cm.getConnectionOwnerUid(
                    ipProtocol,
                    InetSocketAddress(sourceAddress, sourcePort),
                    InetSocketAddress(destinationAddress, destinationPort),
                )
            else Process.INVALID_UID
        val packages =
            if (uid != Process.INVALID_UID)
                appContext.packageManager.getPackagesForUid(uid)?.toList().orEmpty()
            else emptyList()
        return ConnectionOwner(uid, packages.firstOrNull() ?: "", "", emptyList(), packages)
    }

    override fun startDefaultInterfaceMonitor(listener: InterfaceUpdateListenerRef?) {
        NetMonitor.start(appContext)
        NetMonitor.setListener(appContext, listener)
    }

    override fun closeDefaultInterfaceMonitor(listener: InterfaceUpdateListenerRef?) {
        NetMonitor.setListener(appContext, null)
        listener?.close()
    }

    override fun getInterfaces(): List<CoreNetworkInterface> {
        val cm = appContext.getSystemService(ConnectivityManager::class.java) ?: return emptyList()
        val ifaces = NetworkInterface.getNetworkInterfaces().toList()
        return cm.allNetworks.mapNotNull { network ->
            val lp = cm.getLinkProperties(network) ?: return@mapNotNull null
            val caps = cm.getNetworkCapabilities(network) ?: return@mapNotNull null
            val name = lp.interfaceName ?: return@mapNotNull null
            val iface = ifaces.find { it.name == name } ?: return@mapNotNull null
            val type =
                when {
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> InterfaceTypeWIFI
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ->
                        InterfaceTypeCellular
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ->
                        InterfaceTypeEthernet
                    else -> InterfaceTypeOther
                }
            var flags = 0
            if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET))
                flags = flags or OsConstants.IFF_UP or OsConstants.IFF_RUNNING
            if (iface.isLoopback) flags = flags or OsConstants.IFF_LOOPBACK
            if (iface.isPointToPoint) flags = flags or OsConstants.IFF_POINTOPOINT
            if (iface.supportsMulticast()) flags = flags or OsConstants.IFF_MULTICAST
            CoreNetworkInterface(
                index = iface.index,
                mtu = runCatching { iface.mtu }.getOrDefault(0),
                name = name,
                addresses =
                    iface.interfaceAddresses.map {
                        val host =
                            if (it.address is Inet6Address)
                                Inet6Address.getByAddress(it.address.address).hostAddress
                            else it.address.hostAddress
                        "$host/${it.networkPrefixLength}"
                    },
                flags = flags,
                type = type,
                dnsServer = lp.dnsServers.mapNotNull { it.hostAddress },
                dnsSearchDomain = emptyList(),
                gateway = emptyList(),
                metered = !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED),
            )
        }
    }

    override fun underNetworkExtension(): Boolean = false

    override fun underAppStore(): Boolean = false

    override fun includeAllNetworks(): Boolean = false

    override fun clearDNSCache() {}

    override fun readWIFIState(): WIFIState = WIFIState("", "")

    override fun localDNSTransport(): LocalDNSTransport = LocalResolver

    @OptIn(ExperimentalEncodingApi::class)
    override fun systemCertificates(): List<String> =
        runCatching {
                val store = KeyStore.getInstance("AndroidCAStore")
                store.load(null, null)
                store.aliases().toList().mapNotNull { alias ->
                    store.getCertificate(alias)?.let {
                        "-----BEGIN CERTIFICATE-----\n" +
                            Base64.encode(it.encoded) +
                            "\n-----END CERTIFICATE-----"
                    }
                }
            }
            .getOrDefault(emptyList())

    override fun startNeighborMonitor(listener: NeighborUpdateListenerRef?) {
        listener?.close()
    }

    override fun closeNeighborMonitor(listener: NeighborUpdateListenerRef?) {
        listener?.close()
    }

    override fun registerMyInterface(name: String) {}

    override fun usePlatformShell(): Boolean = false

    override fun checkPlatformShell() {
        error("platform shell not supported")
    }

    override fun openShellSession(
        user: PlatformUser,
        command: String,
        environ: List<String>,
        term: String,
        rows: Int,
        cols: Int,
    ): ShellSession? = error("platform shell not supported")

    override fun lookupUser(username: String): PlatformUser =
        error("platform shell not supported")

    override fun lookupSFTPServer(): String = error("not supported")

    override fun readSystemSSHHostKey(): String = error("not supported")

    override fun tailscaleHostname(): String =
        android.provider.Settings.Global.getString(
            appContext.contentResolver,
            android.provider.Settings.Global.DEVICE_NAME,
        )?.takeIf { it.isNotBlank() } ?: "${Build.MANUFACTURER} ${Build.MODEL}"

    override fun usePlatformBridge(): Boolean = false

    override fun createBridge(options: BridgeOptions): BridgeSession? =
        error("platform bridge not supported")

    override fun usePlatformAutoRedirect(): Boolean = false

    override fun createAutoRedirect(
        options: ByteArray,
        handler: AutoRedirectHandlerRef?,
    ): AutoRedirectSession? {
        handler?.close()
        error("platform auto redirect not supported")
    }
}
