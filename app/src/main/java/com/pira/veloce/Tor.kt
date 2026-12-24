// Tor profiles and chaining. The sing-box `tor` outbound starts a
// Tor executable: the bundled sing-box (Hiddify) core carries the
// with_embedded_tor tag but is built without CGO, so its embedded
// Tor is not linked and it falls back to exec-ing `tor` from PATH
// (which Android does not have — v1.0.30 Tor failed to start with
// exactly that). Veloce therefore bundles the official Tor binary
// (Guardian Project tor-android, libtor.so in jniLibs, extracted at
// install like libaether.so) and Core points the outbound's
// executable_path at it; the core starts Tor and dials its SOCKS.
// The same AAR's geoip/geoip6 country databases ship in assets
// (scripts/tor.sh) and Core copies them to filesDir/tor/ and sets
// GeoIPFile/GeoIPv6File: Tor cannot resolve ExitNodes {CC} to
// relays without its GeoIP data, so a manual exit country failed
// while automatic selection worked.
//
// Modes (traffic order, exit last):
//   alone        -> Tor
//   server-after -> Tor -> chosen sing-box server (any protocol)
//   tor-after    -> chosen sing-box server -> Tor
//   tor-aether   -> Aether (WARP) -> Tor
// Aether-after-Tor is not offered: the Aether child process cannot
// dial its gateway through Tor in this build.
package com.pira.veloce

import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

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

    // A Tor profile carries its settings under _out.tor. A raw
    // sing-box tor outbound imported from a config has no settings
    // object and stays a plain outbound (manual pencil edit).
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
            // A bridge line is "[transport] address:port [fingerprint]
            // [options]"; reject control characters and lines with no
            // address:port so a paste mistake fails here, not in Tor.
            if (bridge.any { it.code < 32 } ||
                !Regex("""\S+:\d{1,5}(\s|$)""").containsMatchIn(bridge)
            )
                return "Invalid Tor bridge line"
        }
        return ""
    }

    // Point a tor outbound's torrc at the bundled GeoIP country
    // databases in [geoIpDir] (filesDir/tor, copied from assets by
    // Core), so ExitNodes {CC} can match relays by country. An
    // imported outbound that already sets its own paths keeps them.
    fun withGeoIp(out: JSONObject, geoIpDir: String): JSONObject {
        val torrc = out.optJSONObject("torrc") ?: JSONObject()
        if (torrc.optString("GeoIPFile").isBlank())
            torrc.put("GeoIPFile", "$geoIpDir/geoip")
        if (torrc.optString("GeoIPv6File").isBlank())
            torrc.put("GeoIPv6File", "$geoIpDir/geoip6")
        out.put("torrc", torrc)
        return out
    }

    // The sing-box tor outbound. [detourId] is the outbound Tor
    // itself dials through (server/Aether before Tor), or null.
    // Bridges go through extra_args so several bridge lines keep
    // their order; the exit country is a torrc option. [geoIpDir]
    // is where Core copied the bundled geoip/geoip6 databases;
    // Core.withTorBinary also applies it to imported tor outbounds
    // at start time, so this is for building/validating a profile.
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
