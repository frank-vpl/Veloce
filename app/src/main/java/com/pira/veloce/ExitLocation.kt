/**
 * Exit location of the current connection, shown on the Home
 * selected-server card. Queried through the core's mixed inbound
 * (the app's own traffic stays outside the TUN), first from
 * ipwho.is and, if that fails, from freeipapi.com.
 */
package com.pira.veloce

import java.net.InetSocketAddress
import java.net.Proxy
import java.util.concurrent.Callable
import java.util.concurrent.ExecutorCompletionService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

/** Where the current connection exits: IP, city and country. */
data class ExitLocation(
    val ip: String,
    val country: String,
    val countryCode: String, // ISO 3166-1 alpha-2, uppercase
    val city: String,
    val region: String,
) {
    // "City, Country" (parts omitted when unknown).
    val label: String
        get() = listOf(city, country).filter { it.isNotBlank() }.joinToString(", ")

    /**
     * Regional-indicator flag emoji, rendered with the bundled
     * flags font (assets/flags/Emoji.ttf, like the routing region
     * picker) so every country flag shows on every Android version.
     */
    val flag: String
        get() =
            if (countryCode.length == 2 && countryCode.all { it in 'A'..'Z' })
                countryCode
                    .map { Character.toChars(0x1F1E6 + (it - 'A')).concatToString() }
                    .joinToString("")
            else ""
}

/**
 * Identity of one live connection for the exit lookup: the
 * selected profile plus when this connection reached ON. A
 * server/profile/chain/mode change reconnects, so it gets a new
 * [started] (and usually a new [nodeId]); switching tabs, opening
 * the server list and background/foreground keep the same key,
 * so they must never trigger a new lookup.
 */
data class ExitConnectionKey(val nodeId: String, val started: Long)

/**
 * Once-per-connection guard for the exit lookup. [begin] returns
 * true only for the first caller for a connection key, so a UI
 * remount (tab switch, server list, app foreground) can never
 * refetch; a new key (reconnect after a server/profile/chain/
 * mode change) replaces the old one, which also makes any result
 * still in flight for the old key stale. [clear] on disconnect
 * stops further retries for the ended connection.
 */
class ExitLookupTracker {
    private var current: ExitConnectionKey? = null

    @Synchronized
    fun begin(key: ExitConnectionKey): Boolean {
        if (current == key) return false
        current = key
        return true
    }

    @Synchronized fun isCurrent(key: ExitConnectionKey) = current == key

    @Synchronized
    fun clear(key: ExitConnectionKey? = null) {
        if (key == null || current == key) current = null
    }
}

/** Runs the once-per-connection exit-location lookup. */
object ExitLocations {
    /**
     * Connection schedule: first try 2 seconds after connecting (the
     * user's rule), then spaced retries. Tor bootstrap can take
     * well over the old 2-second spacing, so five quick tries all
     * failed before Tor was ready and only the globe icon showed
     * even though the same sites opened in the browser. The gaps
     * below keep trying for about a minute in total; if every try
     * fails, only the globe icon shows.
     */
    const val FIRST_DELAY_MS = 2_000L
    val RETRY_GAPS_MS = listOf(5_000L, 10_000L, 15_000L, 20_000L)

    private val tracker = ExitLookupTracker()

    /**
     * Start the once-per-connection lookup. Called by the tunnel
     * service when the connection reaches ON, never by the UI:
     * the result is published into the session state
     * (Tunnel.live), which outlives every screen, so switching
     * tabs, opening the server list or backgrounding the app
     * neither loses the flag nor refetches it. The lookup runs on
     * its own daemon thread, not the service worker, so a slow
     * lookup can never delay disconnect cleanup. A second call
     * for the same connection is a no-op.
     */
    fun startFor(session: Session, mixedPort: Int) {
        val key = ExitConnectionKey(session.id, session.started)
        if (!tracker.begin(key)) return
        Thread {
            runLookup(
                key = key,
                fetch = { fetch(mixedPort) },
                sleep = { Thread.sleep(it) },
                publish = { found -> publish(key, found) },
            )
        }
            .apply {
                isDaemon = true
                name = "veloce-exit-location"
            }
            .start()
    }

    /**
     * Disconnect or a new connection attempt: stop retries for
     * the ended connection and make its in-flight result stale.
     * The displayed flag itself clears with the session, because
     * every non-ON Session is built without an exit location.
     */
    fun clearLookup() = tracker.clear()

    /**
     * The lookup schedule, separated from the network and the
     * thread so unit tests can drive it with fakes: wait
     * FIRST_DELAY_MS, try up to five times spaced by
     * RETRY_GAPS_MS, stop at the first answer, and never publish
     * (or keep retrying) once [key] is no longer the current
     * connection. Returns true only when a result was published.
     */
    internal fun runLookup(
        key: ExitConnectionKey,
        fetch: () -> ExitLocation?,
        sleep: (Long) -> Unit,
        publish: (ExitLocation) -> Boolean,
        tracker: ExitLookupTracker = this.tracker,
    ): Boolean {
        if (!tracker.isCurrent(key)) return false
        if (!pause(sleep, FIRST_DELAY_MS)) return false
        repeat(RETRY_GAPS_MS.size + 1) { attempt ->
            if (!tracker.isCurrent(key)) return false
            val found = runCatching { fetch() }.getOrNull()
            if (!tracker.isCurrent(key)) return false
            if (found != null) return publish(found)
            if (attempt < RETRY_GAPS_MS.size &&
                !pause(sleep, RETRY_GAPS_MS[attempt]))
                return false
        }
        return false
    }

    private fun pause(sleep: (Long) -> Unit, ms: Long): Boolean =
        runCatching { sleep(ms) }.isSuccess

    /**
     * Publish only into the exact session the lookup was started
     * for: still ON, same selected profile, same connect time.
     * A result that lands after disconnect or a server switch is
     * dropped instead of flashing the previous exit.
     */
    private fun publish(key: ExitConnectionKey, found: ExitLocation): Boolean {
        while (true) {
            val current = Tunnel.live.value
            if (current.phase != Phase.ON ||
                current.id != key.nodeId ||
                current.started != key.started)
                return false
            if (Tunnel.live.compareAndSet(current, current.copy(exit = found)))
                return true
        }
    }

    /**
     * Blocking; call from a background dispatcher. [mixedPort] is
     * the core's local SOCKS/HTTP inbound (12334 in VPN mode, the
     * custom port in Proxy mode), so the answer is the exit the
     * selected server actually gives. The lookup goes through the
     * mixed inbound as an HTTP proxy (the proven path the delay
     * test uses), not SOCKS, with a user agent, because the
     * lookup services reject bare clients.
     *
     * Both providers race in parallel with a 10-second cap each
     * and the first answer wins: sequentially, one hung provider
     * ate 15s and the fallback another 15s, so a single attempt
     * could burn 30s of the five-try schedule over Tor and the
     * flag arrived a minute late or never. freeipapi is asked at
     * its redirect target directly, saving a Tor round trip.
     */
    fun fetch(mixedPort: Int): ExitLocation? {
        val client =
            OkHttpClient.Builder()
                .proxy(
                    Proxy(
                        Proxy.Type.HTTP,
                        InetSocketAddress("127.0.0.1", mixedPort),
                    )
                )
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(10, TimeUnit.SECONDS)
                .writeTimeout(10, TimeUnit.SECONDS)
                .callTimeout(10, TimeUnit.SECONDS)
                .build()
        val calls =
            listOf(
                "https://ipwho.is/" to ::parseIpWho,
                "https://free.freeipapi.com/api/v1/json" to ::parseFreeIpApi,
            ).map { (url, parse) ->
                client.newCall(
                    Request.Builder()
                        .url(url)
                        .header("User-Agent", "Veloce (Android)")
                        .header("Accept", "application/json")
                        .build()
                ) to parse
            }
        val pool = Executors.newFixedThreadPool(calls.size)
        try {
            val done = ExecutorCompletionService<ExitLocation?>(pool)
            for ((call, parse) in calls)
                done.submit(Callable { fetch(call, parse) })
            repeat(calls.size) {
                val found =
                    runCatching {
                            done.poll(12, TimeUnit.SECONDS)?.get()
                        }
                        .getOrNull()
                if (found != null) return found
            }
            return null
        } finally {
            calls.forEach { (call, _) -> call.cancel() }
            pool.shutdownNow()
        }
    }

    private fun fetch(
        call: Call,
        parse: (JSONObject) -> ExitLocation?,
    ): ExitLocation? =
        runCatching {
                call.execute().use {
                    if (!it.isSuccessful) return null
                    parse(JSONObject(it.body?.string().orEmpty()))
                }
            }
            .getOrNull()

    // ipwho.is: {success, ip, country, country_code, city, region}
    fun parseIpWho(j: JSONObject): ExitLocation? {
        if (!j.optBoolean("success", false)) return null
        val code = j.optString("country_code").trim().uppercase()
        if (code.length != 2) return null
        return ExitLocation(
            ip = j.optString("ip"),
            country = j.optString("country"),
            countryCode = code,
            city = j.optString("city"),
            region = j.optString("region"),
        )
    }

    /**
     * freeipapi.com: {ipAddress, countryName, countryCode,
     * cityName, regionName}
     */
    fun parseFreeIpApi(j: JSONObject): ExitLocation? {
        val code = j.optString("countryCode").trim().uppercase()
        if (code.length != 2) return null
        return ExitLocation(
            ip = j.optString("ipAddress"),
            country = j.optString("countryName"),
            countryCode = code,
            city = j.optString("cityName"),
            region = j.optString("regionName"),
        )
    }
}
