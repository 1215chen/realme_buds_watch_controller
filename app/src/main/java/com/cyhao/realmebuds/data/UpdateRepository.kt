package com.cyhao.realmebuds.data

import android.content.Context
import android.content.SharedPreferences
import com.cyhao.realmebuds.AppInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** GitHub 最新正式 Release 的展示数据。 */
data class ReleaseInfo(
    val version: String,
    val tagName: String,
    val publishedDate: String,
    val notes: String,
    val releaseUrl: String,
    val checkedAt: Long,
    val hasUpdate: Boolean,
)

/** 更新检查页面/设置入口共用的状态。 */
data class UpdateUiState(
    val loading: Boolean = false,
    val info: ReleaseInfo? = null,
    val error: Boolean = false,
)

/**
 * GitHub Releases 更新检查。
 *
 * - 只查询 `/releases/latest`（GitHub 返回最新正式版，不含预发布）；
 * - 缓存 24 小时，启动时优先使用缓存，手动进入更新页或点击重试时强制刷新；
 * - 只读取版本元数据，不下载/安装 APK；下载由用户通过商店或浏览器完成。
 */
class UpdateRepository(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun cachedInfo(): ReleaseInfo? {
        val raw = prefs.getString(KEY_CACHE, null) ?: return null
        return runCatching {
            val json = JSONObject(raw)
            val version = json.getString("version")
            val tagName = json.optString("tagName", "v$version")
            ReleaseInfo(
                version = version,
                tagName = tagName,
                publishedDate = json.optString("publishedDate", ""),
                notes = json.optString("notes", ""),
                releaseUrl = json.optString("releaseUrl", GITHUB_RELEASE_URL)
                    .ifBlank { GITHUB_RELEASE_URL },
                checkedAt = json.optLong("checkedAt", 0L),
                hasUpdate = compareVersions(tagName, AppInfo.VERSION) > 0,
            )
        }.getOrNull()
    }

    fun isCacheFresh(info: ReleaseInfo): Boolean {
        val age = System.currentTimeMillis() - info.checkedAt
        return info.checkedAt > 0 && age in 0..CACHE_TTL_MS
    }

    fun save(info: ReleaseInfo) {
        val json = JSONObject().apply {
            put("version", info.version)
            put("tagName", info.tagName)
            put("publishedDate", info.publishedDate)
            put("notes", info.notes)
            put("releaseUrl", info.releaseUrl)
            put("checkedAt", info.checkedAt)
        }
        prefs.edit().putString(KEY_CACHE, json.toString()).apply()
    }

    suspend fun fetchLatest(): Result<ReleaseInfo> = withContext(Dispatchers.IO) {
        runCatching { requestLatest() }
    }

    private fun requestLatest(): ReleaseInfo {
        val connection = (URL(API_URL).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8_000
            readTimeout = 8_000
            instanceFollowRedirects = true
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "BudsWear/${AppInfo.VERSION} (Android)")
            setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw IOException("GitHub API HTTP $code")
            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val json = JSONObject(body)
            if (json.optBoolean("draft") || json.optBoolean("prerelease")) {
                throw IOException("Latest GitHub release is not a stable release")
            }
            val tagName = json.optString("tag_name").trim()
                .takeIf { it.isNotBlank() }
                ?: throw IOException("GitHub release has no tag_name")
            val version = normalizeVersion(tagName)
                ?: throw IOException("Unrecognized release tag $tagName")
            val publishedDate = json.optString("published_at").take(10)
            return ReleaseInfo(
                version = version,
                tagName = tagName,
                publishedDate = publishedDate,
                notes = cleanNotes(json.optString("body", "")),
                releaseUrl = json.optString("html_url", GITHUB_RELEASE_URL)
                    .ifBlank { GITHUB_RELEASE_URL },
                checkedAt = System.currentTimeMillis(),
                hasUpdate = compareVersions(tagName, AppInfo.VERSION) > 0,
            )
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        const val API_URL: String =
            "https://api.github.com/repos/1215chen/realme_buds_watch_controller/releases/latest"
        const val GITHUB_RELEASE_URL: String =
            "https://github.com/1215chen/realme_buds_watch_controller/releases/latest"

        private const val PREFS_NAME = "buds_wear_update"
        private const val KEY_CACHE = "latest_release"
        private const val CACHE_TTL_MS = 24L * 60L * 60L * 1000L

        /** 把 `v1.2.3` / `1.2.3` / `v1.2.3-fix` 规范为 `1.2.3`。 */
        fun normalizeVersion(tag: String): String? {
            val match = Regex("""v?(\d+)\.(\d+)\.(\d+)""").find(tag.trim()) ?: return null
            return "${match.groupValues[1]}.${match.groupValues[2]}.${match.groupValues[3]}"
        }

        /**
         * 返回 a 相对 b 的版本大小：>0 表示 a 更新。
         * 基础版本相同时，带后缀的修复版（如 `1.2.0-fix`）视为比无后缀的正式版更新。
         */
        fun compareVersions(a: String, b: String): Int {
            val left = versionParts(a) ?: return 0
            val right = versionParts(b) ?: return 0
            for (index in 0 until 3) {
                val diff = left.numbers[index] - right.numbers[index]
                if (diff != 0) return diff
            }
            if (left.suffix == right.suffix) return 0
            return when {
                left.suffix.isEmpty() -> -1
                right.suffix.isEmpty() -> 1
                else -> left.suffix.compareTo(right.suffix, ignoreCase = true)
            }
        }

        private data class ParsedVersion(val numbers: List<Int>, val suffix: String)

        private fun versionParts(version: String): ParsedVersion? {
            val match = Regex("""v?(\d+)\.(\d+)\.(\d+)(?:-([0-9A-Za-z.-]+))?""")
                .find(version.trim()) ?: return null
            val numbers = match.groupValues.drop(1).take(3)
                .mapNotNull { it.toIntOrNull() }
                .takeIf { it.size == 3 } ?: return null
            return ParsedVersion(numbers, match.groupValues[4])
        }

        private fun cleanNotes(raw: String): String {
            if (raw.isBlank()) return ""
            return raw
                .replace(Regex("```[\\s\\S]*?```"), " ")
                .replace(Regex("!\\[[^\\]]*\\]\\([^)]*\\)"), " ")
                .replace(Regex("\\[([^\\]]+)\\]\\([^)]*\\)"), "$1")
                .replace(Regex("(?m)^#{1,6}\\s*"), "")
                .replace("**", "")
                .replace("`", "")
                .replace(Regex("\\s+"), " ")
                .trim()
                .take(MAX_NOTES_CHARS)
        }

        private const val MAX_NOTES_CHARS = 120
    }
}
