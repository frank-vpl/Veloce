/**
 * Tor profiles and chaining. The sing-box `tor` outbound starts a
 * Tor executable: the bundled Hiddify (x-ray, sing-box) core carries the
 * with_embedded_tor tag but is built without CGO, so its embedded
 * Tor is not linked and it falls back to exec-ing `tor` from PATH
 * (which Android does not have — v1.0.30 Tor failed to start with
 * exactly that). Veloce therefore bundles the official Tor binary
 * (Guardian Project tor-android, libtor.so in jniLibs, extracted at
 * install like libaether.so) and Core points the outbound's
 * executable_path at it; the core starts Tor and dials its SOCKS.
 * The same AAR's geoip/geoip6 country databases ship in assets
 * (scripts/tor.sh) and Core copies them to filesDir/tor/ and sets
 * GeoIPFile/GeoIPv6File: Tor cannot resolve ExitNodes {CC} to
 * relays without its GeoIP data, so a manual exit country failed
 * while automatic selection worked.
 *
 * Modes (traffic order, exit last):
 *   alone        -> Tor
 *   server-after -> Tor -> chosen sing-box server (any protocol)
 *   tor-after    -> chosen sing-box server -> Tor
 *   tor-aether   -> Aether (WARP) -> Tor
 * Aether-after-Tor is not offered: the Aether child process cannot
 * dial its gateway through Tor in this build.
 */
package com.pira.veloce

import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

/** Saved settings of one Tor profile. */
data class TorSettings(
    val mode: String = "alone",
    val exitCountry: String = "", // "" = Tor chooses; else ISO country
    val bridges: String = "", // bridge lines, one per line (optional)
    val partnerId: String = "",
    val partnerName: String = "",
) {
    fun json() =
        JSONObject()
            .put("mode", mode)
            .put("exitCountry", exitCountry.trim().uppercase())
            .put("bridges", bridges)
            .put("partnerId", partnerId)
            .put("partnerName", partnerName)

    val needsServer get() = mode in setOf("server-after", "tor-after")
    val needsAether get() = mode == "tor-aether"

    companion object {
        fun read(raw: JSONObject?): TorSettings {
            val a = raw?.optJSONObject("tor") ?: return TorSettings()
            fun text(key: String, default: String) =
                (a.opt(key) as? String)?.trim() ?: default
            return TorSettings(
                mode = text("mode", "alone"),
                exitCountry = text("exitCountry", "").uppercase(),
                bridges = (a.opt("bridges") as? String).orEmpty(),
                partnerId = text("partnerId", ""),
                partnerName = text("partnerName", ""),
            )
        }
    }
}

/** Builds Tor nodes/outbounds and validates their settings. */
object Tor {
    const val VERSION = "0.4.9.18"
    val MODES = listOf("alone", "server-after", "tor-after", "tor-aether")

    fun cleanName(name: String) =
        name
            .replace(Regex("[\\u0000-\\u001f\\u202a-\\u202e\\u2066-\\u2069]"), "")
            .trim()
            .take(60)
            .ifBlank { "Tor" }

    fun raw(name: String, settings: TorSettings, id: String): JSONObject =
        JSONObject()
            .put("type", "tor")
            .put("tag", cleanName(name))
            .put("tor_id", id)
            .put("tor", settings.json())

    fun node(name: String, settings: TorSettings, id: String): Node {
        val raw = raw(name, settings, id)
        return Node(
            id,
            raw.getString("tag"),
            "tor",
            "",
            0,
            JSONObject().put("_out", raw).toString(),
        )
    }

    /**
     * A Tor profile carries its settings under _out.tor. A raw
     * sing-box tor outbound imported from a config has no settings
     * object and stays a plain outbound (manual pencil edit).
     */
    fun isTor(node: Node): Boolean =
        node.kind == "tor" &&
            runCatching {
                JSONObject(node.outbound)
                    .optJSONObject("_out")
                    ?.optJSONObject("tor") != null
            }
                .getOrDefault(false)

    fun settingsOf(node: Node): TorSettings =
        TorSettings.read(JSONObject(node.outbound).optJSONObject("_out"))

    fun idOf(raw: JSONObject): String =
        (raw.opt("tor_id") as? String)?.trim()?.takeIf { it.isNotEmpty() }
            ?: UUID.randomUUID().toString()

    // Translated-message key, or "" when valid.
    fun error(s: TorSettings): String {
        if (s.mode !in MODES) return "Invalid Tor mode"
        val country = s.exitCountry.trim().uppercase()
        if (country.isNotEmpty() && !Regex("^[A-Z]{2}$").matches(country))
            return "Invalid Tor exit country"
        if ((s.needsServer || s.needsAether) && s.partnerId.isBlank())
            return "Choose the other hop for this Tor chain"
        for (line in s.bridges.lines()) {
            val bridge = line.trim()
            if (bridge.isEmpty()) continue
            /*
             * A bridge line is "[transport] address:port [fingerprint]
             * [options]"; reject control characters and lines with no
             * address:port so a paste mistake fails here, not in Tor.
             */
            if (bridge.any { it.code < 32 } ||
                !Regex("""\S+:\d{1,5}(\s|$)""").containsMatchIn(bridge)
            )
                return "Invalid Tor bridge line"
        }
        return ""
    }

    /**
     * Point a tor outbound's torrc at the bundled GeoIP country
     * databases in [geoIpDir] (filesDir/tor, copied from assets by
     * Core), so ExitNodes {CC} can match relays by country. An
     * imported outbound that already sets its own paths keeps them.
     */
    fun withGeoIp(out: JSONObject, geoIpDir: String): JSONObject {
        val torrc = out.optJSONObject("torrc") ?: JSONObject()
        if (torrc.optString("GeoIPFile").isBlank())
            torrc.put("GeoIPFile", "$geoIpDir/geoip")
        if (torrc.optString("GeoIPv6File").isBlank())
            torrc.put("GeoIPv6File", "$geoIpDir/geoip6")
        out.put("torrc", torrc)
        return out
    }

    /**
     * The sing-box tor outbound. [detourId] is the outbound Tor
     * itself dials through (server/Aether before Tor), or null.
     * Bridges go through extra_args so several bridge lines keep
     * their order; the exit country is a torrc option. [geoIpDir]
     * is where Core copied the bundled geoip/geoip6 databases;
     * Core.withTorBinary also applies it to imported tor outbounds
     * at start time, so this is for building/validating a profile.
     */
    fun outbound(
        settings: TorSettings,
        tag: String,
        detourId: String?,
        geoIpDir: String? = null,
    ): JSONObject {
        val out =
            JSONObject()
                .put("type", "tor")
                .put("tag", tag)
                .put("data_directory", "tor/$tag")
        if (!detourId.isNullOrBlank()) out.put("detour", detourId)
        val bridges =
            settings.bridges.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (bridges.isNotEmpty()) {
            val args = JSONArray().put("--UseBridges").put("1")
            for (bridge in bridges) args.put("--Bridge").put(bridge)
            out.put("extra_args", args)
        }
        val country = settings.exitCountry.trim().uppercase()
        if (country.isNotEmpty())
            out.put(
                "torrc",
                JSONObject()
                    .put("ExitNodes", "{$country}")
                    .put("StrictNodes", "1"),
            )
        if (!geoIpDir.isNullOrBlank()) withGeoIp(out, geoIpDir)
        return out
    }
}

/**
 * Automatic bridge fetch for the Tor profile form.
 *
 * What is legitimately fetchable without a captcha:
 *  - obfs4 / WebTunnel / vanilla: the bridges.torproject.org
 *    options result (the same page the options form submits to,
 *    with the chosen transport and the IPv6 checkbox). BridgeDB
 *    sometimes answers with a captcha instead of bridge lines;
 *    Veloce never solves or bypasses it. In that case it falls
 *    back to Tor's public circumvention "defaults" (the list Tor
 *    Browser's Connection Assist uses, no captcha) and says so,
 *    or, when even that has nothing for the request (e.g. IPv6
 *    obfs4), reports the captcha so the user can open the options
 *    page in a browser, solve it there, and paste the lines.
 *  - Snowflake / meek-azure: Tor's public built-in bridges from
 *    the circumvention "builtin" list; they need no request and
 *    the IPv6 checkbox does not apply to them.
 * The fetch goes directly to bridges.torproject.org, not through
 * Tor, exactly like opening the options page in a browser.
 */
object TorBridges {
    val TYPES =
        listOf(
            "obfs4" to "obfs4",
            "webtunnel" to "WebTunnel",
            "snowflake" to "Snowflake",
            "meek-azure" to "meek-azure",
            "vanilla" to "Vanilla (no transport)",
        )
    const val OPTIONS_PAGE = "https://bridges.torproject.org/options"

    class CaptchaException : Exception("captcha")

    /**
     * [builtIn] true when the lines are Tor's public built-in /
     * default bridges rather than a fresh options-page answer;
     * [captcha] true when the options page asked for a captcha
     * and the defaults were used instead.
     */
    data class Result(
        val lines: List<String>,
        val builtIn: Boolean,
        val captcha: Boolean = false,
    )

    fun optionsUrl(type: String, ipv6: Boolean): String {
        require(type in setOf("obfs4", "webtunnel", "vanilla")) {
            "Invalid Tor bridge type"
        }
        return "https://bridges.torproject.org/bridges/en?transport=" +
            type + if (ipv6) "&ipv6=yes" else ""
    }

    private fun validLine(line: String, type: String): Boolean {
        if (line.isBlank() || line.any { it.code < 32 }) return false
        if (!Regex("""\S+:\d{1,5}(\s|$)""").containsMatchIn(line))
            return false
        val first = line.substringBefore(' ')
        return when (type) {
            "vanilla" ->
                Regex("""^(\d{1,3}(\.\d{1,3}){3}|\[[0-9A-Fa-f:]+\]):\d{1,5}$""")
                    .matches(first)
            "meek-azure" -> first == "meek_lite"
            else -> first == type
        }
    }

    private fun clean(lines: List<String>, type: String): List<String> =
        lines.map { it.trim() }.filter { validLine(it, type) }.distinct()

    /**
     * Bridge lines from the options result page: they sit in
     * <div id="bridgelines"> separated by <br/>. A captcha page
     * has no such lines, which the caller treats as "captcha".
     */
    fun parseOptionsPage(html: String, type: String): List<String> {
        val block =
            Regex(
                    """id="bridgelines"[^>]*>(.*?)</div>""",
                    setOf(RegexOption.DOT_MATCHES_ALL),
                )
                .find(html)
                ?.groupValues
                ?.get(1)
                ?: return emptyList()
        val text =
            block
                .replace(Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE), "\n")
                .replace(Regex("<[^>]+>"), "")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
        return clean(text.lines(), type)
    }

    fun hasCaptcha(html: String): Boolean =
        html.contains("captcha", ignoreCase = true)

    // Public built-in bridges (Snowflake, meek-azure, obfs4).
    fun parseBuiltin(json: String, type: String): List<String> {
        val arr = JSONObject(json).optJSONArray(type) ?: return emptyList()
        return clean(
            (0 until arr.length()).mapNotNull { arr.optString(it) },
            type,
        )
    }

    // Tor's public circumvention defaults for a transport.
    fun parseDefaults(
        json: String,
        type: String,
        ipv6: Boolean,
    ): List<String> {
        val settings =
            JSONObject(json).optJSONArray("settings") ?: return emptyList()
        val lines = mutableListOf<String>()
        for (i in 0 until settings.length()) {
            val bridges =
                settings.optJSONObject(i)?.optJSONObject("bridges")
                    ?: continue
            if (bridges.optString("type") != type) continue
            val arr = bridges.optJSONArray("bridge_strings") ?: continue
            for (j in 0 until arr.length()) lines += arr.optString(j)
        }
        val cleaned = clean(lines, type)
        if (!ipv6) return cleaned
        return cleaned.filter {
            it.split(Regex("\\s+")).getOrNull(1)?.startsWith("[") == true
        }
    }

    private fun get(url: String): String {
        val connection =
            URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 15_000
        connection.readTimeout = 20_000
        connection.setRequestProperty("User-Agent", "Veloce")
        connection.setRequestProperty("Accept", "text/html, application/json")
        try {
            check(connection.responseCode == 200) {
                "bridges.torproject.org returned HTTP " +
                    connection.responseCode
            }
            return connection.inputStream
                .bufferedReader()
                .use { it.readText().take(512_000) }
        } finally {
            connection.disconnect()
        }
    }

    fun fetch(type: String, ipv6: Boolean): Result {
        require(TYPES.any { it.first == type }) {
            "Invalid Tor bridge type"
        }
        if (type == "snowflake" || type == "meek-azure") {
            val lines =
                parseBuiltin(
                    get(
                        "https://bridges.torproject.org/moat/" +
                            "circumvention/builtin"
                    ),
                    type,
                )
            check(lines.isNotEmpty()) { "No built-in bridges returned" }
            return Result(lines, builtIn = true)
        }
        val html = get(optionsUrl(type, ipv6))
        val lines = parseOptionsPage(html, type)
        if (lines.isNotEmpty()) return Result(lines, builtIn = false)
        /**
         * Captcha (or an empty answer): never bypass it. Tor's
         * public defaults are the legitimate no-captcha fallback.
         */
        val captcha = hasCaptcha(html)
        if (type != "vanilla") {
            val defaults =
                runCatching {
                    parseDefaults(
                        get(
                            "https://bridges.torproject.org/moat/" +
                                "circumvention/defaults"
                        ),
                        type,
                        ipv6,
                    )
                }
                    .getOrDefault(emptyList())
            if (defaults.isNotEmpty())
                return Result(defaults, builtIn = true, captcha = captcha)
        }
        throw CaptchaException()
    }
}
