package com.maheshsharan.tel2what.update

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

data class AppRelease(
    val versionName: String,
    val downloadUrl: String,
    val sizeBytes: Long,
    val notes: String,
    val expectedSha256: String? = null
)

/** Parses and validates GitHub Releases metadata with strict HTTPS host checks. */
object ReleaseParser {

    private val LINK_REGEX = Regex("\\[([^\\]]+)]\\([^)]+\\)")
    private val HEADING_REGEX = Regex("(?m)^#{1,6}\\s*")
    private val BULLET_REGEX = Regex("(?m)^[-*]\\s+")
    private val BLANK_LINES_REGEX = Regex("\\n{3,}")
    private val SHA256_PREFIX_REGEX = Regex("^sha256:([0-9a-fA-F]{64})$")

    fun parseLatestRelease(json: String): AppRelease? = try {
        val root = JSONObject(json)
        if (root.optBoolean("draft") || root.optBoolean("prerelease")) {
            null
        } else {
            val version = normalizeVersion(root.optString("tag_name"))
            val asset = version?.let { findApkAsset(root.optJSONArray("assets")) }
            if (version != null && asset != null) {
                AppRelease(
                    versionName = version,
                    downloadUrl = asset.url,
                    sizeBytes = asset.size,
                    notes = cleanNotes(root.optString("body")),
                    expectedSha256 = asset.sha256
                )
            } else {
                null
            }
        }
    } catch (_: JSONException) {
        null
    }

    /** True only when [remoteVersion] is strictly higher than [currentVersion] by numeric SemVer. */
    fun isNewerVersion(remoteVersion: String, currentVersion: String): Boolean {
        val remoteParts = parseNumericParts(remoteVersion) ?: return false
        val currentParts = parseNumericParts(currentVersion) ?: return false
        val count = maxOf(remoteParts.size, currentParts.size)
        for (i in 0 until count) {
            val r = remoteParts.getOrElse(i) { 0 }
            val c = currentParts.getOrElse(i) { 0 }
            if (r != c) return r > c
        }
        return false
    }

    fun isAllowedUrl(url: String): Boolean {
        val parsed = url.toHttpUrlOrNull() ?: return false
        if (!parsed.isHttps) return false
        val host = parsed.host.lowercase()
        return host == "api.github.com" || host == "github.com" || host.endsWith(".githubusercontent.com")
    }

    internal fun cleanNotes(raw: String): String = raw
        .replace("\r\n", "\n")
        .replace(HEADING_REGEX, "")
        .replace(LINK_REGEX, "$1")
        .replace(BULLET_REGEX, "• ")
        .replace("**", "")
        .replace("`", "")
        .replace(BLANK_LINES_REGEX, "\n\n")
        .trim()

    private fun normalizeVersion(tag: String): String? {
        val cleaned = tag.trim().removePrefix("v").removePrefix("V")
        if (cleaned.isEmpty() || cleaned.contains('-')) return null
        val base = cleaned.substringBefore('+')
        return base.takeIf { parseNumericParts(it) != null }
    }

    private fun parseNumericParts(version: String): List<Int>? {
        val core = version.trim().removePrefix("v").removePrefix("V").substringBefore('+').substringBefore('-')
        if (core.isEmpty()) return null
        val parts = core.split('.').map { it.toIntOrNull() }
        return if (parts.any { it == null }) null else parts.filterNotNull()
    }

    private data class ParsedAsset(val url: String, val size: Long, val sha256: String?)

    private fun findApkAsset(array: JSONArray?): ParsedAsset? {
        if (array == null) return null
        val candidates = (0 until array.length()).mapNotNull { i -> parseAsset(array.optJSONObject(i)) }
        return candidates.firstOrNull { it.first.contains("Tel2What", ignoreCase = true) }?.second
            ?: candidates.firstOrNull()?.second
    }

    private fun parseAsset(obj: JSONObject?): Pair<String, ParsedAsset>? {
        obj ?: return null
        val name = obj.optString("name")
        val url = obj.optString("browser_download_url")
        val size = obj.optLong("size", 0L)
        if (!name.endsWith(".apk", ignoreCase = true) || size <= 0L || !isAllowedUrl(url)) return null
        val sha = SHA256_PREFIX_REGEX.matchEntire(obj.optString("digest").trim())?.groupValues?.get(1)?.lowercase()
        return name to ParsedAsset(url, size, sha)
    }
}
