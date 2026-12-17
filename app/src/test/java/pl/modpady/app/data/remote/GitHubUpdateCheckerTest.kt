package pl.modpady.app.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GitHubUpdateCheckerTest {

    @Test
    fun semverComparisonHandlesTagsAndLeadingV() {
        assertTrue(GitHubUpdateChecker.isNewerVersion("v1.5.0", "1.4.0"))
        assertTrue(GitHubUpdateChecker.isNewerVersion("1.4.1", "1.4.0"))
        assertTrue(GitHubUpdateChecker.isNewerVersion("2.0.0", "1.9.9"))
        assertFalse(GitHubUpdateChecker.isNewerVersion("v1.4.0", "1.4.0"))
        assertFalse(GitHubUpdateChecker.isNewerVersion("1.3.9", "1.4.0"))
    }

    @Test
    fun parseReleaseIfNewerExtractsApkAsset() {
        val json = """
            {
              "tag_name": "v1.5.0",
              "name": "mOdpady v1.5.0",
              "body": "Poprawki",
              "html_url": "https://github.com/ancym0n/mOdpady/releases/tag/v1.5.0",
              "draft": false,
              "prerelease": false,
              "assets": [
                {
                  "name": "mOdpady.apk",
                  "size": 7200000,
                  "browser_download_url": "https://github.com/ancym0n/mOdpady/releases/download/v1.5.0/mOdpady.apk"
                }
              ]
            }
        """.trimIndent()

        val info = GitHubUpdateChecker.parseReleaseIfNewer(json, "1.4.0")
        assertNotNull(info)
        assertEquals("1.5.0", info?.versionName)
        assertEquals("mOdpady.apk", info?.apkFileName)
        assertEquals(7200000L, info?.apkSizeBytes)
        assertEquals(
            "https://github.com/ancym0n/mOdpady/releases/download/v1.5.0/mOdpady.apk",
            info?.apkDownloadUrl,
        )
    }

    @Test
    fun parseReleaseIfNewerIgnoresOlderDraftAndPrerelease() {
        val older = """{"tag_name":"v1.3.1","draft":false,"prerelease":false,"assets":[]}"""
        assertNull(GitHubUpdateChecker.parseReleaseIfNewer(older, "1.4.0"))

        val draft = """{"tag_name":"v2.0.0","draft":true,"prerelease":false,"assets":[]}"""
        assertNull(GitHubUpdateChecker.parseReleaseIfNewer(draft, "1.4.0"))

        val pre = """{"tag_name":"v2.0.0-rc1","draft":false,"prerelease":true,"assets":[]}"""
        assertNull(GitHubUpdateChecker.parseReleaseIfNewer(pre, "1.4.0"))
    }
}
