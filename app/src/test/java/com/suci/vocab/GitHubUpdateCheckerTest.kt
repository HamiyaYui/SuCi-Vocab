package com.suci.vocab

import com.suci.vocab.data.update.GitHubUpdateChecker
import com.suci.vocab.data.update.UpdateCheckResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GitHubUpdateCheckerTest {

    @Test
    fun comparesSemanticVersionsAccurately() {
        assertTrue(GitHubUpdateChecker.isNewerVersion("1.1.0", "v1.2.0"))
        assertTrue(GitHubUpdateChecker.isNewerVersion("1.1.0", "1.1.1"))
        assertFalse(GitHubUpdateChecker.isNewerVersion("1.1.0", "v1.1.0"))
        assertFalse(GitHubUpdateChecker.isNewerVersion("1.2.0", "1.1.9"))
        assertTrue(GitHubUpdateChecker.isNewerVersion("1.9", "1.10"))
    }

    @Test
    fun parsesReleaseJsonWithApkAsset() {
        val sample = """
            {
              "tag_name": "v1.2.0",
              "name": "素词 v1.2.0",
              "body": "新增更多趣味记忆玩法",
              "html_url": "https://github.com/HamiyaYui/SuCi-Vocab/releases/tag/v1.2.0",
              "assets": [
                {
                  "name": "SuCi-Vocab-v1.2.0-android.apk",
                  "browser_download_url": "https://github.com/HamiyaYui/SuCi-Vocab/releases/download/v1.2.0/SuCi-Vocab-v1.2.0-android.apk"
                }
              ]
            }
        """.trimIndent()

        val result = GitHubUpdateChecker.parseLatestReleaseJson(sample, "1.1.0")
        assertTrue(result is UpdateCheckResult.UpdateAvailable)
        val avail = result as UpdateCheckResult.UpdateAvailable
        assertEquals("1.2.0", avail.latestVersion)
        assertEquals("素词 v1.2.0", avail.title)
        assertTrue(avail.apkDownloadUrl!!.endsWith(".apk"))

        val upToDate = GitHubUpdateChecker.parseLatestReleaseJson(sample, "1.2.0")
        assertTrue(upToDate is UpdateCheckResult.UpToDate)
    }

    @Test
    fun returnsUpToDateAndHandlesInvalidJson() {
        val same = """{"tag_name":"v1.1.0","name":"素词 v1.1.0","assets":[]}"""
        val res1 = GitHubUpdateChecker.parseLatestReleaseJson(same, "1.1.0")
        assertTrue(res1 is UpdateCheckResult.UpToDate)

        val res2 = GitHubUpdateChecker.parseLatestReleaseJson("{not valid json", "1.1.0")
        assertTrue(res2 is UpdateCheckResult.Error)
    }
}
