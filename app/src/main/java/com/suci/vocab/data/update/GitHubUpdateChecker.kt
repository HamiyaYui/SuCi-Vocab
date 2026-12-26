package com.suci.vocab.data.update

import com.suci.vocab.AppMetadata
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.net.HttpURLConnection
import java.net.URL

sealed interface UpdateCheckResult {
    data class UpToDate(val currentVersion: String) : UpdateCheckResult
    data class UpdateAvailable(
        val latestVersion: String,
        val title: String,
        val releaseNotes: String,
        val releaseUrl: String,
        val apkDownloadUrl: String?
    ) : UpdateCheckResult
    data class NoReleaseYet(val releasesUrl: String) : UpdateCheckResult
    data class Error(val message: String) : UpdateCheckResult
}

object GitHubUpdateChecker {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    suspend fun checkLatestRelease(
        currentVersion: String = AppMetadata.APP_VERSION
    ): UpdateCheckResult = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(AppMetadata.LATEST_RELEASE_API).openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000
                readTimeout = 6000
                requestMethod = "GET"
                instanceFollowRedirects = true
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "${AppMetadata.GITHUB_REPO}/$currentVersion")
            }
            when (val code = conn.responseCode) {
                HttpURLConnection.HTTP_OK -> {
                    val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    parseLatestReleaseJson(body, currentVersion)
                }
                HttpURLConnection.HTTP_NOT_FOUND -> {
                    UpdateCheckResult.NoReleaseYet(AppMetadata.RELEASES_URL)
                }
                else -> {
                    UpdateCheckResult.Error("检查更新失败（HTTP $code），可点击更新源手动查看。")
                }
            }
        } catch (e: Exception) {
            UpdateCheckResult.Error("无法连接 GitHub：${e.message ?: "请检查网络后重试"}")
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    fun isNewerVersion(current: String, latestTag: String): Boolean {
        val currentParts = parseVersionParts(current)
        val latestParts = parseVersionParts(latestTag)
        val maxLen = maxOf(currentParts.size, latestParts.size)
        for (i in 0 until maxLen) {
            val c = currentParts.getOrElse(i) { 0 }
            val l = latestParts.getOrElse(i) { 0 }
            if (l != c) return l > c
        }
        return false
    }

    fun parseLatestReleaseJson(
        jsonText: String,
        currentVersion: String
    ): UpdateCheckResult {
        return try {
            val obj = json.parseToJsonElement(jsonText) as? JsonObject
                ?: return UpdateCheckResult.Error("更新信息格式异常")

            val tag = obj.stringField("tag_name")
                ?: return UpdateCheckResult.Error("未读取到最新版本号")
            val name = obj.stringField("name") ?: tag
            val notes = obj.stringField("body").orEmpty().trim()
            val htmlUrl = obj.stringField("html_url") ?: AppMetadata.RELEASES_URL

            val apkUrl = (obj["assets"] as? JsonArray)
                ?.mapNotNull { it as? JsonObject }
                ?.firstOrNull { asset ->
                    val fileName = asset.stringField("name")?.lowercase().orEmpty()
                    fileName.endsWith(".apk")
                }
                ?.stringField("browser_download_url")

            if (isNewerVersion(currentVersion, tag)) {
                UpdateCheckResult.UpdateAvailable(
                    latestVersion = tag.removePrefix("v").removePrefix("V"),
                    title = name,
                    releaseNotes = notes.ifBlank { "前往 GitHub Releases 查看更新详情。" },
                    releaseUrl = htmlUrl,
                    apkDownloadUrl = apkUrl
                )
            } else {
                UpdateCheckResult.UpToDate(currentVersion)
            }
        } catch (_: Exception) {
            UpdateCheckResult.Error("解析更新信息失败")
        }
    }

    private fun parseVersionParts(raw: String): List<Int> {
        return raw.trim()
            .removePrefix("v")
            .removePrefix("V")
            .substringBefore('-')
            .split('.')
            .mapNotNull { it.toIntOrNull() }
    }

    private fun JsonObject.stringField(key: String): String? {
        val prim = this[key] as? JsonPrimitive ?: return null
        return prim.content.trim().takeIf { it.isNotEmpty() && it != "null" }
    }
}
