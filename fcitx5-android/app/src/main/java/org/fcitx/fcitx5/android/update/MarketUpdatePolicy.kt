/* SPDX-License-Identifier: LGPL-2.1-or-later */
package org.fcitx.fcitx5.android.update

import java.net.URI
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.longOrNull

data class MarketUpdate(
    val versionCode: Long,
    val versionName: String,
    val downloadUrl: String,
    val apkSha256: String,
    val fileSizeBytes: Long,
    val notes: String,
)

/** Pure contract validation: never accepts an arbitrary server-provided URL or download target. */
object MarketUpdatePolicy {
    const val MAX_RESPONSE_BYTES = 65_536L
    const val MAX_FILE_SIZE_BYTES = 512L * 1024L * 1024L
    const val SUCCESS_INTERVAL_MS = 6 * 60 * 60 * 1000L

    fun parse(body: String, packageName: String, localCode: Long): MarketUpdate? {
        val root = Json.parseToJsonElement(body) as? JsonObject ?: error("invalid_envelope")
        require(root.number("status") == 200L) { "business_error" }
        val data = root["data"] as? JsonObject ?: error("invalid_data")
        require(data.text("package_name") == packageName) { "wrong_package" }
        if ("os_type" in data) require(data.text("os_type") == "android") { "wrong_platform" }
        if ("local_version_code" in data) require(data.number("local_version_code") == localCode) { "wrong_local_version" }
        val hasUpdate = (data["has_update"] as? JsonPrimitive)?.takeUnless { it.isString }?.booleanOrNull
            ?: error("invalid_update_flag")
        if (!hasUpdate) return null
        val code = data.number("version_code") ?: error("missing_version")
        require(code > localCode) { "non_increasing_version" }
        val name = data.text("version_name") ?: error("missing_version_name")
        require(name.isNotBlank() && name.length <= 64 && name.none { it.isISOControl() }) { "invalid_version_name" }
        val url = validateDownloadUrl(data.text("download_url") ?: error("missing_download_url"))
        val sha = data.text("apk_sha256")?.lowercase() ?: error("missing_sha256")
        require(sha.length == 64 && sha.all { it.isDigit() || it in 'a'..'f' }) { "invalid_sha256" }
        val size = data.number("file_size_bytes") ?: error("missing_size")
        require(size in 1..MAX_FILE_SIZE_BYTES) { "invalid_size" }
        val notes = data.text("release_notes").orEmpty().take(2000)
        // force_update is intentionally not parsed: verifying an input method must never be
        // downgraded into a server-driven forced install.
        return MarketUpdate(code, name, url, sha, size, notes)
    }

    fun shouldPrompt(remoteCode: Long, localCode: Long, ignoredCode: Long) =
        remoteCode > localCode && remoteCode > ignoredCode

    fun failureIntervalMs(failures: Int): Long =
        (15 * 60 * 1000L * (1L shl failures.coerceIn(0, 5))).coerceAtMost(SUCCESS_INTERVAL_MS)

    private fun validateDownloadUrl(url: String): String {
        val uri = URI(url)
        require(uri.scheme == "https") { "unsafe_url" }
        val host = uri.host ?: error("unsafe_url")
        require(
            host == "newlinksz.com" || host.endsWith(".newlinksz.com") ||
            host == "newlink-sz.com" || host.endsWith(".newlink-sz.com")
        ) { "unsafe_url" }
        require(uri.path?.endsWith(".apk", ignoreCase = true) == true) { "unsupported_package" }
        require(uri.fragment == null) { "unsafe_url" }
        return url
    }

    private fun JsonObject.text(key: String): String? =
        (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

    private fun JsonObject.number(key: String): Long? = (this[key] as? JsonPrimitive)?.longOrNull
}
