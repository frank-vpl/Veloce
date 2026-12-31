/**
 * Subscription account info (Hiddify-style): usage, expiry and
 * provider links from `subscription-userinfo`, `profile-title`,
 * `support-url` and `profile-web-page-url` response headers, or
 * the same keys as `#key: value` comment lines in the body.
 */
package com.pira.veloce

import java.util.Base64
import org.json.JSONObject

data class SubscriptionInfo(
    val upload: Long = 0,
    val download: Long = 0,
    val total: Long = 0,
    /** Unix seconds; 0 = no expiry given. */
    val expire: Long = 0,
    val title: String = "",
    val supportUrl: String = "",
    val webPageUrl: String = "",
    val announce: String = "",
) {
    val used: Long get() = upload + download
    val hasUsage: Boolean get() = total > 0
    val fraction: Float
        get() = if (total > 0) (used.toDouble() / total).coerceIn(0.0, 1.0).toFloat() else 0f

    /** Whole days left, or null when no expiry is known. */
    fun daysLeft(nowMillis: Long = System.currentTimeMillis()): Long? {
        if (expire <= 0) return null
        val millis = expire * 1000 - nowMillis
        return if (millis <= 0) 0 else (millis + 86_399_999) / 86_400_000
    }

    val isEmpty: Boolean
        get() = !hasUsage && expire <= 0 && supportUrl.isBlank() &&
            webPageUrl.isBlank() && announce.isBlank()

    fun json(): JSONObject = JSONObject()
        .put("upload", upload).put("download", download)
        .put("total", total).put("expire", expire)
        .put("title", title).put("supportUrl", supportUrl)
        .put("webPageUrl", webPageUrl).put("announce", announce)

    companion object {
        fun read(j: JSONObject?): SubscriptionInfo? {
            if (j == null) return null
            val info = SubscriptionInfo(
                j.optLong("upload"), j.optLong("download"),
                j.optLong("total"), j.optLong("expire"),
                j.optString("title"), j.optString("supportUrl"),
                j.optString("webPageUrl"), j.optString("announce"),
            )
            return info.takeUnless { it.isEmpty && it.title.isBlank() }
        }

        private fun cleanUrl(value: String): String {
            val v = value.trim()
            return if (v.startsWith("https://", true) || v.startsWith("http://", true) ||
                v.startsWith("tg://", true) || v.startsWith("t.me/", true)
            ) v else ""
        }

        private fun decodeTitle(value: String): String {
            val v = value.trim()
            val raw = if (v.startsWith("base64:", true)) {
                runCatching {
                    String(Base64.getMimeDecoder().decode(v.drop(7).trim()), Charsets.UTF_8)
                }.getOrDefault("")
            } else v
            return raw.filterNot(Char::isISOControl).trim().take(80)
        }

        /** Parse headers (case-insensitive keys) plus body comments. */
        fun parse(headers: Map<String, String>, body: String = ""): SubscriptionInfo? {
            val map = headers.mapKeys { it.key.lowercase() }.toMutableMap()
            for (line in body.lineSequence().take(40)) {
                val trimmed = line.trim()
                if (!trimmed.startsWith("#")) continue
                val kv = trimmed.drop(1).trim()
                val key = kv.substringBefore(':').trim().lowercase()
                val value = kv.substringAfter(':', "").trim()
                if (key in setOf(
                        "subscription-userinfo", "profile-title", "support-url",
                        "profile-web-page-url", "announce",
                    ) && value.isNotEmpty() && key !in map
                ) map[key] = value
            }
            var upload = 0L; var download = 0L; var total = 0L; var expire = 0L
            map["subscription-userinfo"]?.split(';')?.forEach { part ->
                val key = part.substringBefore('=').trim().lowercase()
                val value = part.substringAfter('=', "").trim().toLongOrNull() ?: 0L
                when (key) {
                    "upload" -> upload = value.coerceAtLeast(0)
                    "download" -> download = value.coerceAtLeast(0)
                    "total" -> total = value.coerceAtLeast(0)
                    "expire" -> expire = value.coerceAtLeast(0)
                }
            }
            val info = SubscriptionInfo(
                upload, download, total, expire,
                decodeTitle(map["profile-title"].orEmpty()),
                cleanUrl(map["support-url"].orEmpty()),
                cleanUrl(map["profile-web-page-url"].orEmpty()),
                decodeTitle(map["announce"].orEmpty()),
            )
            return info.takeUnless { it.isEmpty && it.title.isBlank() }
        }

        /** "9.42 GB" style, binary units like Hiddify. */
        fun formatBytes(bytes: Long): String {
            if (bytes < 1024) return "$bytes B"
            val units = listOf("KB", "MB", "GB", "TB", "PB")
            var value = bytes.toDouble()
            var unit = "B"
            for (u in units) {
                value /= 1024
                unit = u
                if (value < 1024) break
            }
            return String.format(java.util.Locale.US, "%.2f %s", value, unit)
        }
    }
}
