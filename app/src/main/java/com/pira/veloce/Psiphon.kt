/**
 * Psiphon profiles and proxy chaining. Psiphon itself is the official
 * psiphon-tunnel-core (Psiphon-Labs, GPL-3.0): it ships as
 * libpsiphon.so beside the Aether core (same pinned, SHA-256-verified
 * Aether v2.5.0 archives) and the Aether core drives it as a child
 * process, serving loopback SOCKS5 that sing-box dials — exactly like
 * an Aether profile. The one direction that needs no child process,
 * Psiphon after a sing-box server, uses the Hiddify (x-ray, sing-box) core's
 * own psiphon outbound with the chosen server as its detour, so
 * Psiphon dials its servers through that server.
 *
 * Modes (traffic order, exit last):
 *   alone             -> Psiphon
 *   server-after      -> Psiphon -> chosen sing-box server (any protocol)
 *   psiphon-after     -> chosen sing-box server -> Psiphon
 *   aether-after      -> Psiphon -> Aether (WARP)
 *   psiphon-aether    -> Aether (WARP) -> Psiphon
 */
package com.pira.veloce

import android.content.Context
import java.io.File
import java.util.UUID
import org.json.JSONObject

/** Saved settings of one Psiphon profile. */
data class PsiphonSettings(
    val mode: String = "alone",
    val region: String = "", // "" = Psiphon chooses; else ISO country, e.g. DE
    val transport: String = "auto", // auto | cdn | direct
    val partnerId: String = "", // sing-box server or Aether profile node id
    val partnerName: String = "",
) {
    fun json() =
        JSONObject()
            .put("mode", mode)
            .put("region", region.trim().uppercase())
            .put("transport", transport)
            .put("partnerId", partnerId)
            .put("partnerName", partnerName)

    val needsServer get() = mode in setOf("server-after", "psiphon-after")
    val needsAether get() = mode in setOf("aether-after", "psiphon-aether")

    /**
     * Modes whose final exit is the child process's SOCKS5 port, so a
     * delay probe can measure straight through that port. The two
     * server-chain modes exit through sing-box instead.
     */
    val exitsViaChild get() = mode in setOf("alone", "aether-after", "psiphon-aether")

    companion object {
        fun read(raw: JSONObject?): PsiphonSettings {
            val a = raw?.optJSONObject("psiphon") ?: return PsiphonSettings()
            fun text(key: String, default: String) =
                (a.opt(key) as? String)?.trim() ?: default
            return PsiphonSettings(
                mode = text("mode", "alone"),
                region = text("region", "").uppercase(),
                transport = text("transport", "auto"),
                partnerId = text("partnerId", ""),
                partnerName = text("partnerName", ""),
            )
        }
    }
}

/** Builds Psiphon nodes/outbounds and validates their settings. */
object Psiphon {
    const val VERSION = "2.0.44"
    val MODES =
        listOf("alone", "server-after", "psiphon-after", "aether-after", "psiphon-aether")

    /**
     * Psiphon egress countries offered in the exit-country select box
     * (ISO 3166-1 alpha-2; "" = Automatic, Psiphon chooses). The stored
     * value stays the ISO code; names are localized at display time.
     */
    val EGRESS_COUNTRIES =
        listOf(
            "AT", "AU", "BE", "BG", "BR", "CA", "CH", "CZ", "DE", "DK",
            "EE", "ES", "FI", "FR", "GB", "HR", "HU", "ID", "IE", "IN",
            "IT", "JP", "LT", "LV", "NL", "NO", "PL", "PT", "RO", "RS",
            "SE", "SG", "SK", "UA", "US",
        )

    fun cleanName(name: String) =
        name
            .replace(Regex("[\\u0000-\\u001f\\u202a-\\u202e\\u2066-\\u2069]"), "")
            .trim()
            .take(60)
            .ifBlank { "Psiphon" }

    fun raw(name: String, settings: PsiphonSettings, id: String): JSONObject =
        JSONObject()
            .put("type", "psiphon")
            .put("tag", cleanName(name))
            .put("psiphon_id", id)
            .put("psiphon", settings.json())

    fun node(name: String, settings: PsiphonSettings, id: String): Node {
        val raw = raw(name, settings, id)
        return Node(
            id,
            raw.getString("tag"),
            "psiphon",
            "",
            0,
            JSONObject().put("_out", raw).toString(),
        )
    }

    fun isPsiphon(node: Node) = node.kind == "psiphon"

    fun settingsOf(node: Node): PsiphonSettings =
        PsiphonSettings.read(JSONObject(node.outbound).optJSONObject("_out"))

    fun idOf(raw: JSONObject): String =
        (raw.opt("psiphon_id") as? String)?.trim()?.takeIf { it.isNotEmpty() }
            ?: UUID.randomUUID().toString()

    // Translated-message key, or "" when valid.
    fun error(s: PsiphonSettings): String {
        if (s.mode !in MODES) return "Invalid Psiphon mode"
        val region = s.region.trim().uppercase()
        if (region.isNotEmpty() && !Regex("^[A-Z]{2}$").matches(region))
            return "Invalid Psiphon region"
        if (s.transport !in setOf("auto", "cdn", "direct"))
            return "Invalid Psiphon transport"
        if ((s.needsServer || s.needsAether) && s.partnerId.isBlank())
            return "Choose the other hop for this Psiphon chain"
        return ""
    }

    /**
     * A partner for the server-chain modes: any sing-box server the app
     * supports (VLESS, VMess, Trojan, Shadowsocks, Hysteria2, TUIC,
     * WireGuard/OpenConnect/OpenVPN/IKEv2/SSTP/MASQUE/Tailscale endpoints, …), never another
     * Aether/Psiphon profile or a native full config.
     */
    fun isServerPartner(node: Node): Boolean =
        node.kind !in setOf("aether", "psiphon", "tor", "native", "selector", "urltest", "direct", "block", "dns", "")

    fun binary(c: Context): File =
        File(c.applicationInfo.nativeLibraryDir, "libpsiphon.so")

    /**
     * Translated-message key explaining why Psiphon cannot run, or "".
     * Psiphon-after-server needs no child process (the sing-box core's
     * psiphon outbound), so it also works where no helper binary ships.
     */
    fun unavailableReason(c: Context, settings: PsiphonSettings): String =
        when {
            settings.mode == "psiphon-after" -> ""
            !Aether.cpuSupported() ->
                "Psiphon is not available on this CPU architecture. Other servers still work."
            !Aether.binary(c).isFile || !binary(c).isFile ->
                "Bundled Psiphon core was not found. Reinstall Veloce."
            else -> ""
        }

    /**
     * Child-process arguments for the Aether core driving Psiphon.
     * [bindPort] is the main SOCKS5 port, [psiphonPort] the Psiphon
     * proxy port for the Aether chain modes; the returned port is the
     * one sing-box should dial (the final exit). [partner] supplies the
     * Aether settings for the Aether chain modes.
     */
    fun childArgs(
        c: Context,
        settings: PsiphonSettings,
        partner: Node?,
        bindPort: Int,
        psiphonPort: Int,
        configPath: String,
    ): Pair<List<String>, Int> {
        val nativeDir = c.applicationInfo.nativeLibraryDir
        val common = mutableListOf<String>()
        if (settings.region.isNotBlank()) {
            common += "--psiphon-region"
            common += settings.region.trim().uppercase()
        }
        if (settings.transport != "auto") {
            common += "--psiphon-mode"
            common += settings.transport
        }
        common += "--native-lib-dir"
        common += nativeDir
        return when (settings.mode) {
            "alone", "server-after" ->
                listOf(
                    "--bind", "127.0.0.1:$bindPort",
                    "--config", configPath,
                    "--psiphon-only",
                ) + common to bindPort
            "aether-after", "psiphon-aether" -> {
                val aether = partner?.let { Aether.settingsOf(it) } ?: AetherSettings()
                val args = aether.args(bindPort, configPath).toMutableList()
                args +=
                    if (settings.mode == "aether-after") "--psiphon-reverse"
                    else "--psiphon"
                args += "--psiphon-bind"
                args += "127.0.0.1:$psiphonPort"
                args += common
                args to if (settings.mode == "aether-after") bindPort else psiphonPort
            }
            else -> error("Invalid Psiphon mode")
        }
    }

    /**
     * The sing-box psiphon outbound for Psiphon-after-server: Psiphon
     * dials its servers through the chosen server (detour), so traffic
     * exits through Psiphon even when Psiphon itself is filtered.
     */
    fun outbound(settings: PsiphonSettings, tag: String, partnerId: String): JSONObject {
        val out =
            JSONObject()
                .put("type", "psiphon")
                .put("tag", tag)
                .put("detour", partnerId)
        if (settings.region.isNotBlank())
            out.put("egress_region", settings.region.trim().uppercase())
        return out
    }
}
